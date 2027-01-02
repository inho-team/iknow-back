package example.domain;

import java.util.List;
import java.util.Optional;
import run.iknow.back.tenant.TenantScope;
import run.iknow.back.tenant.TenantScope.Access;

public interface TenantNoteStore {
    record Row(long id, String topic, long version) {}

    final class Query {
        private final TenantScope scope;

        public Query(TenantScope scope) {
            scope.require(Access.READ);
            this.scope = scope;
        }

        public String getTenant() {
            return scope.require(Access.READ);
        }
    }

    final class Writer {
        private final TenantScope scope;

        public Writer(TenantScope scope) {
            scope.require(Access.WRITE);
            this.scope = scope;
        }

        public String getTenant() {
            return scope.require(Access.WRITE);
        }

        public String getActor() {
            return scope.actor();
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
