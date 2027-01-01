package example.storage.jpa;

import example.domain.Note;
import example.domain.TenantNoteStore;
import jakarta.persistence.EntityManager;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Component;

@Component
record JpaTenantNotes(EntityManager em) implements TenantNoteStore {
    private static final String ACTIVE =
            "SELECT id, topic, version FROM example_tenant_note WHERE tenant_id=?1 AND deleted=FALSE";

    @Override
    public void insert(Writer writer, Note note) {
        em.createNativeQuery(
                        "INSERT INTO example_tenant_note (tenant_id,id,topic,created_by,updated_by) VALUES (?1,?2,?3,?4,?4)")
                .setParameter(1, writer.getTenant())
                .setParameter(2, note.id())
                .setParameter(3, note.topic())
                .setParameter(4, writer.getActor())
                .executeUpdate();
    }

    @Override
    public Optional<Row> find(Query query, long id) {
        List<?> rows = em.createNativeQuery(ACTIVE + " AND id=?2", Row.class)
                .setParameter(1, query.getTenant())
                .setParameter(2, id)
                .getResultList();
        return rows.stream().map(Row.class::cast).findFirst();
    }

    @Override
    public List<Row> list(Query query, long afterId, int limit) {
        List<?> rows = em.createNativeQuery(ACTIVE + " AND id>?2 ORDER BY id", Row.class)
                .setParameter(1, query.getTenant())
                .setParameter(2, afterId)
                .setMaxResults(limit)
                .getResultList();
        return rows.stream().map(Row.class::cast).toList();
    }

    @Override
    public int change(Writer writer, Note note, long version, Change change) {
        return em.createNativeQuery(
                        """
            UPDATE example_tenant_note SET topic=CASE WHEN ?1 THEN ?2 ELSE topic END,
              deleted=?3,version=version+1,updated_by=?4,updated_at=CURRENT_TIMESTAMP
            WHERE tenant_id=?5 AND id=?6 AND version=?7 AND deleted=?8
            """)
                .setParameter(1, change == Change.EDIT)
                .setParameter(2, note.topic())
                .setParameter(3, change == Change.DELETE)
                .setParameter(4, writer.getActor())
                .setParameter(5, writer.getTenant())
                .setParameter(6, note.id())
                .setParameter(7, version)
                .setParameter(8, change == Change.RESTORE)
                .executeUpdate();
    }
}
