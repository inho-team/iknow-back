package example.shared;

public sealed interface Owner {
    String storageKey();

    record Personal(AccountId id) implements Owner {
        @Override
        public String storageKey() {
            return id.value();
        }
    }

    record Organization(OrganizationId id) implements Owner {
        @Override
        public String storageKey() {
            return "org:" + id.value();
        }
    }
}
