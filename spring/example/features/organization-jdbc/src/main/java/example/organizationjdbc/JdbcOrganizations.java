package example.organizationjdbc;

import example.organization.OrganizationName;
import example.organization.OrganizationRepository;
import example.organization.OrganizationResponse;
import example.shared.AccountId;
import example.shared.OrganizationId;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

@Component
@ConditionalOnProperty(name = "example.workflows.enabled", havingValue = "true")
record JdbcOrganizations(JdbcTemplate db, TransactionTemplate tx) implements OrganizationRepository {
    @Override
    public boolean create(OrganizationId id, OrganizationName name, AccountId user) {
        return db.update(
                        "INSERT INTO workflow_org(id,name,admin_id) SELECT ?,?,id FROM workflow_account WHERE id=?",
                        id.value(),
                        name.value(),
                        user.value())
                == 1;
    }

    @Override
    public List<OrganizationResponse> list(AccountId user) {
        return db.query(
                """
                SELECT id,name,'admin' AS role FROM workflow_org WHERE admin_id=?
                UNION ALL
                SELECT o.id,o.name,m.access_level FROM workflow_member m
                JOIN workflow_org o ON o.id=m.org_id
                WHERE m.account_id=? AND o.admin_id<>?
                ORDER BY id
                """,
                (rs, n) -> new OrganizationResponse(rs.getString(1), rs.getString(2), rs.getString(3)),
                user.value(),
                user.value(),
                user.value());
    }

    @Override
    public Change change(OrganizationId org, AccountId user, String name, @Nullable String role) {
        return tx.execute(status -> {
            if (db.queryForList(
                            "SELECT id FROM workflow_org WHERE id=? AND admin_id=? FOR UPDATE",
                            String.class,
                            org.value(),
                            user.value())
                    .isEmpty()) return Change.FORBIDDEN;
            var account =
                    db.queryForList("SELECT id FROM workflow_account WHERE username=?", String.class, name).stream()
                            .findFirst()
                            .orElse(null);
            if (account == null) return Change.UNKNOWN_ACCOUNT;
            if (user.value().equals(account)) return Change.SELF;
            db.update("DELETE FROM workflow_member WHERE org_id=? AND account_id=?", org.value(), account);
            if (role != null)
                db.update(
                        "INSERT INTO workflow_member(org_id,account_id,access_level) VALUES (?,?,?)",
                        org.value(),
                        account,
                        role);
            return Change.UPDATED;
        });
    }

    @Override
    public boolean allowed(AccountId user, OrganizationId org, boolean write) {
        return !db.queryForList(
                        """
                SELECT o.id FROM workflow_org o LEFT JOIN workflow_member m ON m.org_id=o.id AND m.account_id=?
                WHERE o.id=? AND (o.admin_id=? OR m.access_level='editor' OR (m.access_level='viewer' AND ?))
                """,
                        String.class,
                        user.value(),
                        org.value(),
                        user.value(),
                        !write)
                .isEmpty();
    }
}
