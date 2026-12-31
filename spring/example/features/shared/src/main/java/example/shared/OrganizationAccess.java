package example.shared;

public interface OrganizationAccess {
    boolean allowed(AccountId user, OrganizationId org, boolean write);
}
