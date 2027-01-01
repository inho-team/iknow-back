package example.domain;

import java.util.List;
import java.util.Optional;
import run.iknow.back.tenant.TenantScope;
import run.iknow.back.tenant.TenantScope.Access;

public interface TenantNoteStore {
    record Row(long id, String topic, long version) {}

    final class Query {
        private final String tenant;

        public Query(TenantScope scope) {
            tenant = scope.require(Access.READ);
        }

        public String getTenant() {
            return tenant;
        }
    }

    final class Writer {
        private final String tenant;
        private final String actor;

        public Writer(TenantScope scope) {
            tenant = scope.require(Access.WRITE);
            actor = scope.actor();
        }

        public String getTenant() {
            return tenant;
        }

        public String getActor() {
            return actor;
        }
    }

    enum Change {
        EDIT,
        DELETE,
        RESTORE
    }

    void insert(Writer writer, Note note);

    Optional<Row> find(Query query, long id);

    List<Row> list(Query query, long afterId, int limit);

    int change(Writer writer, Note note, long version, Change change);
}
