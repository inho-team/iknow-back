package example.domain;

public record ServiceHealth(String status) {
    public static ServiceHealth ok() {
        return new ServiceHealth("ok");
    }

    public static ServiceHealth unavailable() {
        return new ServiceHealth("unavailable");
    }
}
