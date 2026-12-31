package example.shared;

import org.springframework.http.HttpStatus;

public sealed interface DomainError extends java.io.Serializable {
    int status();

    String code();

    default String detail() {
        return HttpStatus.valueOf(status()).getReasonPhrase();
    }

    enum NotFound implements DomainError {
        REGISTRATION_CLOSED,
        MEMBER_NOT_FOUND,
        NOTE_NOT_FOUND,
        JOB_NOT_FOUND,
        REPORT_NOT_FOUND;

        @Override
        public int status() {
            return 404;
        }

        @Override
        public String code() {
            return name();
        }
    }

    enum Conflict implements DomainError {
        USERNAME_TAKEN,
        ADMIN_ROLE_CONFLICT,
        IDEMPOTENCY_CONFLICT;

        @Override
        public int status() {
            return 409;
        }

        @Override
        public String code() {
            return name();
        }
    }

    enum Invalid implements DomainError {
        VALIDATION_FAILED,
        INVALID_IDEMPOTENCY_KEY,
        INVALID_IF_MATCH;

        @Override
        public int status() {
            return 400;
        }

        @Override
        public String code() {
            return name();
        }
    }

    enum Access implements DomainError {
        UNAUTHORIZED,
        FORBIDDEN;

        @Override
        public int status() {
            return this == UNAUTHORIZED ? 401 : 403;
        }

        @Override
        public String code() {
            return name();
        }
    }

    enum Precondition implements DomainError {
        IF_MATCH_REQUIRED,
        REVISION_MISMATCH;

        @Override
        public int status() {
            return this == IF_MATCH_REQUIRED ? 428 : 412;
        }

        @Override
        public String code() {
            return name();
        }
    }

    record RateLimited(long seconds) implements DomainError {
        public RateLimited {
            if (seconds < 1) throw new IllegalArgumentException("Expected a positive retry delay");
        }

        @Override
        public int status() {
            return 429;
        }

        @Override
        public String code() {
            return "RATE_LIMITED";
        }
    }
}
