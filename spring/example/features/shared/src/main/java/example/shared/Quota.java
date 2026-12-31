package example.shared;

public interface Quota {
    void take(String scope, String actor, int max, int seconds);

    void login(String username, boolean matched);
}
