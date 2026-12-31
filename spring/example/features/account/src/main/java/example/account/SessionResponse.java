package example.account;

public record SessionResponse(String token, int expiresIn) {
    @Override
    public String toString() {
        return "SessionResponse[redacted]";
    }
}
