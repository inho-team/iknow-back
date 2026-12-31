package example.approval;

import static example.approval.Policy.*;

import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;

record ApprovalQueries(JdbcTemplate db) {
    private static final String REQUESTS =
            """
 SELECT id,title,category,currency,amount_minor AS "amountMinor",status,version,evidence,
 created_by AS "createdBy", created_at AS "createdAt" FROM approval_request WHERE org_id=?
 """;
    private static final String AUDIT =
            """
 SELECT id,request_id AS "requestId",actor,action,comment,from_state AS "from",to_state AS "to",
 occurred_at AS "occurredAt",correlation FROM approval_audit WHERE org_id=?
 """;

    private static String owner(Actor a, List<Object> args) {
        if (a.role() != Role.REQUESTER) return "";
        args.add(a.id());
        return " AND created_by=?";
    }

    Map<String, Object> one(Actor a, UUID id) {
        var args = new ArrayList<Object>();
        args.add(a.org());
        args.add(id);
        var rows = db.queryForList(REQUESTS + " AND id=?" + owner(a, args), args.toArray());
        var item = rows.stream().findFirst().orElseThrow(Policy::missing);
        item.put("role", a.role().name());
        item.put(
                "allowedTransitions",
                allowed(a.role(), State.valueOf(item.get("status").toString())));
        return item;
    }

    private static String filters(Map<String, String> q, List<Object> args) {
        var sql = new StringBuilder();
        for (var key : List.of("status", "category", "createdBy", "minAmount", "maxAmount", "from", "to")) {
            String value = q.get(key);
            if (value == null || value.isBlank()) continue;
            switch (key) {
                case "minAmount", "maxAmount" -> {
                    sql.append(key.equals("minAmount") ? " AND amount_minor>=?" : " AND amount_minor<=?");
                    args.add(Long.parseLong(value));
                }
                case "from", "to" -> {
                    boolean end = key.equals("to");
                    sql.append(end ? " AND created_at<?" : " AND created_at>=?");
                    args.add(LocalDate.parse(value)
                            .plusDays(end ? 1 : 0)
                            .atStartOfDay()
                            .atOffset(ZoneOffset.UTC));
                }
                default -> {
                    sql.append(" AND ")
                            .append(key.equals("createdBy") ? "created_by" : key)
                            .append("=?");
                    args.add(value);
                }
            }
        }
        return sql.toString();
    }

    private static String cursor(String value, String column, boolean desc, boolean audit, List<Object> args) {
        if (value == null) return "";
        if (value.length() > 256) throw invalid();
        var pieces = new String(Base64.getUrlDecoder().decode(value), StandardCharsets.UTF_8).split(";", -1);
        if (pieces.length != 3 || !pieces[0].equals(column + desc)) throw invalid();
        if (column.equals("amount_minor")) args.add(Long.parseLong(pieces[1]));
        else args.add(OffsetDateTime.parse(pieces[1]));
        if (audit) args.add(Long.parseLong(pieces[2]));
        else args.add(UUID.fromString(pieces[2]));
        return " AND (" + column + ",id)" + (desc ? "<" : ">") + "(?,?)";
    }

    Map<String, Object> page(Actor a, Map<String, String> q, UUID id, boolean audit) {
        try {
            return execute(a, q, id, audit);
        } catch (IllegalArgumentException | DateTimeException ex) {
            throw invalid();
        }
    }

    private Map<String, Object> execute(Actor a, Map<String, String> q, UUID id, boolean audit) {
        int limit = Integer.parseInt(q.getOrDefault("limit", "20"));
        if (limit < 1 || limit > 100) throw invalid();
        String sort = audit ? "-occurredAt" : q.getOrDefault("sort", "-createdAt");
        if (!audit && !Set.of("createdAt", "-createdAt", "amount", "-amount").contains(sort)) throw invalid();
        boolean desc = sort.startsWith("-");
        String column = audit ? "occurred_at" : sort.endsWith("amount") ? "amount_minor" : "created_at";
        String direction = desc ? " DESC" : " ASC";
        var args = new ArrayList<Object>();
        args.add(a.org());
        String sql = audit ? AUDIT : REQUESTS + owner(a, args) + filters(q, args);
        if (id != null) {
            sql += " AND request_id=?";
            args.add(id);
        }
        sql += cursor(q.get("cursor"), column, desc, audit, args);
        sql += " ORDER BY " + column + direction + ",id" + direction + " LIMIT ?";
        args.add(limit + 1);
        var rows = db.queryForList(sql, args.toArray());
        var result = new LinkedHashMap<String, Object>();
        result.put("items", rows);
        result.put("role", a.role().name());
        result.put("nextCursor", null);
        if (rows.size() > limit) {
            rows.remove(limit);
            var last = rows.get(limit - 1);
            Object key = last.get(audit ? "occurredAt" : column.equals("amount_minor") ? "amountMinor" : "createdAt");
            if (key instanceof java.sql.Timestamp time) key = time.toInstant();
            String token = column + desc + ";" + key + ";" + last.get("id");
            result.put(
                    "nextCursor",
                    Base64.getUrlEncoder().withoutPadding().encodeToString(token.getBytes(StandardCharsets.UTF_8)));
        }
        return result;
    }
}
