package run.iknow.back.idempotency;

/** A trusted caller scope, stable operation name and caller-supplied retry key. */
public record IdempotencyKey(String scope, String operation, String key) {
    public IdempotencyKey {
        if (scope.isBlank()
                || scope.length() > 128
                || !scope.equals(scope.strip())
                || scope.chars().anyMatch(Character::isISOControl)
                || !operation.matches("[A-Za-z0-9_.:-]{1,128}")
                || !key.matches("[A-Za-z0-9_-]{1,128}")) {
            throw new IllegalArgumentException("Invalid scope, operation or idempotency key");
        }
    }

    @Override
    public String toString() {
        return "IdempotencyKey[redacted]";
    }
}
