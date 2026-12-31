package example.approval;

import static example.approval.Policy.*;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

@Service
@ConditionalOnProperty(name = "example.approvals.enabled", havingValue = "true")
class ApprovalService {
    private final JdbcTemplate db;
    private final JsonMapper json = JsonMapper.builder().build();
    private final ApprovalQueries queries;

    ApprovalService(JdbcTemplate db) {
        this.db = db;
        queries = new ApprovalQueries(db);
    }

    Actor actor(String user, String org, String trace) {
        var role =
                db.queryForList("SELECT role FROM approval_member WHERE org_id=? AND actor=?", String.class, org, user);
        return new Actor(org, user, Role.valueOf(role.stream().findFirst().orElseThrow(Policy::missing)), trace);
    }

    private void lock(Actor a) {
        var roles = db.queryForList(
                "SELECT role FROM approval_member WHERE org_id=? AND actor=? FOR SHARE", String.class, a.org(), a.id());
        if (!roles.contains(a.role().name())) throw missing();
    }

    @Transactional
    public Map<String, Object> create(Actor a, String key, Draft d) {
        lock(a);
        a.require(Role.REQUESTER);
        String payload = json.writeValueAsString(d);
        var ids = db.queryForList(
                """
 INSERT INTO approval_request(org_id,created_by,request_key,original,title,amount_minor,currency,category,evidence)
 VALUES(?,?,?,?::jsonb,?,?,?,?,?) ON CONFLICT DO NOTHING RETURNING id
 """,
                UUID.class,
                a.org(),
                a.id(),
                key,
                payload,
                d.title(),
                d.amountMinor(),
                d.currency(),
                d.category(),
                d.evidence());
        if (ids.isEmpty()) {
            var id = db
                    .queryForList(
                            """
 SELECT id FROM approval_request WHERE org_id=? AND created_by=? AND request_key=? AND original=?::jsonb
 """,
                            UUID.class,
                            a.org(),
                            a.id(),
                            key,
                            payload)
                    .stream()
                    .findFirst()
                    .orElseThrow(() -> failure(409, "IDEMPOTENCY_CONFLICT"));
            var original = new LinkedHashMap<String, Object>();
            original.put("id", id);
            original.put("status", "DRAFT");
            original.put("version", 1);
            return original;
        }
        UUID id = ids.get(0);
        recordEvent(a, id, null, "DRAFT", "CREATE", null);
        return Map.of("id", id, "status", "DRAFT", "version", 1);
    }

    private void recordEvent(Actor a, UUID id, String before, String after, String action, String comment) {
        db.update(
                """
 INSERT INTO approval_audit(org_id,request_id,actor,action,from_state,to_state,comment,correlation)
 VALUES(?,?,?,?,?,?,?,?)
 """,
                a.org(),
                id,
                a.id(),
                action,
                before,
                after,
                comment,
                a.trace());
        enqueue(a, id, action);
    }

    private void enqueue(Actor a, UUID id, String event) {
        db.update("INSERT INTO approval_outbox(org_id,subject,event) VALUES(?,?,?)", a.org(), id, event);
    }

    Map<String, Object> get(Actor a, UUID id) {
        return queries.one(a, id);
    }

    Map<String, Object> list(Actor a, Map<String, String> query) {
        return queries.page(a, query, null, false);
    }

    Map<String, Object> audit(Actor a, UUID id, Map<String, String> query) {
        a.require(Role.ADMIN, Role.AUDITOR);
        if (id != null) get(a, id);
        return queries.page(a, query, id, true);
    }

    @Transactional
    public Map<String, Object> update(Actor a, UUID id, long expected, Draft draft, Change change) {
        lock(a);
        var current = get(a, id);
        State state = State.valueOf(current.get("status").toString());
        if (change != null) validateRole(a, change);
        else a.require(Role.REQUESTER);
        if (((Number) current.get("version")).longValue() != expected) throw failure(412, "REVISION_MISMATCH");
        if (change != null) validate(a, state, change);
        else if (state != State.DRAFT) throw conflict(a, state);
        String target = change == null ? state.name() : change.to().name();
        var next = draft == null
                ? new Draft(
                        (String) current.get("title"),
                        ((Number) current.get("amountMinor")).longValue(),
                        (String) current.get("currency"),
                        (String) current.get("category"),
                        (String) current.get("evidence"))
                : draft;
        int count = db.update(
                """
 UPDATE approval_request r SET version=version+1,status=?,title=?,amount_minor=?,currency=?,category=?,evidence=?,
 submitted_at=CASE WHEN ?='SUBMITTED' THEN now() ELSE submitted_at END,
 decided_at=CASE WHEN ? IN ('APPROVED','REJECTED') THEN now() ELSE decided_at END,
 decided_by=CASE WHEN ? IN ('APPROVED','REJECTED') THEN ? ELSE decided_by END,
 paid_at=CASE WHEN ?='PAID' THEN now() ELSE paid_at END
 WHERE id=? AND org_id=? AND version=? AND status=? AND EXISTS(
 SELECT FROM approval_member m WHERE m.org_id=r.org_id AND m.actor=? AND m.role=?
 AND (m.role<>'REQUESTER' OR r.created_by=m.actor))
 """,
                target,
                next.title(),
                next.amountMinor(),
                next.currency(),
                next.category(),
                next.evidence(),
                target,
                target,
                target,
                a.id(),
                target,
                id,
                a.org(),
                expected,
                state.name(),
                a.id(),
                a.role().name());
        if (count == 0) throw failure(412, "REVISION_MISMATCH");
        recordEvent(
                a,
                id,
                state.name(),
                target,
                change == null ? "EDIT" : target,
                change == null ? null : change.comment());
        return get(a, id);
    }

    @Transactional
    public Map<String, Object> report(Actor a, String key, Period period) {
        lock(a);
        a.require(Role.ADMIN, Role.AUDITOR);
        var ids = db.queryForList(
                """
 INSERT INTO settlement_report(org_id,actor,request_key,starts,ends) VALUES(?,?,?,?,?) ON CONFLICT DO NOTHING RETURNING id
 """,
                UUID.class,
                a.org(),
                a.id(),
                key,
                period.from(),
                period.to());
        if (!ids.isEmpty()) enqueue(a, ids.get(0), "SETTLE");
        var id = db
                .queryForList(
                        """
 SELECT id FROM settlement_report WHERE org_id=? AND actor=? AND request_key=? AND starts=? AND ends=?
 """,
                        UUID.class,
                        a.org(),
                        a.id(),
                        key,
                        period.from(),
                        period.to())
                .stream()
                .findFirst()
                .orElseThrow(() -> failure(409, "IDEMPOTENCY_CONFLICT"));
        return Map.of("id", id);
    }

    Map<String, Object> status(Actor a, UUID id) {
        a.require(Role.ADMIN, Role.AUDITOR);
        return db.queryForList("SELECT id,status FROM settlement_report WHERE org_id=? AND id=?", a.org(), id).stream()
                .findFirst()
                .orElseThrow(Policy::missing);
    }

    void ready(Actor a, UUID id) {
        if (!"done".equals(status(a, id).get("status"))) throw failure(409, "REPORT_PENDING");
    }

    @Transactional(readOnly = true)
    public void csv(Actor a, UUID id, OutputStream out) throws IOException {
        ready(actor(a.id(), a.org(), a.trace()), id);
        var writer = new BufferedWriter(new OutputStreamWriter(out, StandardCharsets.UTF_8));
        writer.write("request_id,currency,amount_minor\r\n");
        db.query(
                connection -> {
                    var statement = connection.prepareStatement(
                            """
 SELECT COALESCE(request_id::text,'TOTAL') AS item,currency,sum(amount_minor)
 FROM settlement_line WHERE report_id=? GROUP BY GROUPING SETS ((currency,request_id),(currency)) ORDER BY currency,request_id
 """);
                    statement.setObject(1, id);
                    statement.setFetchSize(100);
                    return statement;
                },
                (RowCallbackHandler) rs -> {
                    try {
                        writer.write(rs.getString(1) + "," + rs.getString(2) + "," + rs.getString(3) + "\r\n");
                    } catch (IOException e) {
                        throw new UncheckedIOException(e);
                    }
                });
        writer.flush();
    }

    @Transactional
    public void replay(Actor a, long id) {
        lock(a);
        a.require(Role.ADMIN);
        db.update(
                "UPDATE settlement_report SET status='pending' WHERE org_id=? AND id IN (SELECT subject FROM approval_outbox WHERE org_id=? AND id=? AND status='dead' AND event='SETTLE')",
                a.org(),
                a.org(),
                id);
        if (db.update(
                        "UPDATE approval_outbox SET status='pending',attempts=0,next_attempt_at=now(),finished_at=null WHERE org_id=? AND id=? AND status='dead'",
                        a.org(),
                        id)
                == 0) throw missing();
    }

    @Transactional
    public Map<String, Object> members(Actor a, String cursor, int limit) {
        lock(a);
        a.require(Role.ADMIN);
        if (limit < 1 || limit > 100 || !cursor.matches("[A-Za-z0-9._-]{0,128}")) throw invalid();
        var rows = db.queryForList(
                "SELECT actor,role FROM approval_member WHERE org_id=? AND actor>? ORDER BY actor LIMIT ?",
                a.org(),
                cursor,
                limit + 1);
        var page = new LinkedHashMap<String, Object>();
        page.put("items", rows);
        page.put("nextCursor", null);
        if (rows.size() > limit) {
            rows.remove(limit);
            page.put("nextCursor", rows.get(limit - 1).get("actor"));
        }
        return page;
    }

    @Transactional
    public void member(Actor a, String account, Role role) {
        lock(a);
        a.require(Role.ADMIN);
        if (account.equals(a.id()) || !account.matches("[A-Za-z0-9._-]{1,128}")) throw invalid();
        if (role == null) {
            if (db.update("DELETE FROM approval_member WHERE org_id=? AND actor=?", a.org(), account) == 0)
                throw missing();
        } else {
            db.update(
                    "INSERT INTO approval_member(org_id,actor,role) VALUES(?,?,?) ON CONFLICT(org_id,actor) DO UPDATE SET role=EXCLUDED.role",
                    a.org(),
                    account,
                    role.name());
        }
    }
}
