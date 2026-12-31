package example.approval;

import java.util.*;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;

final class Policy {
    private Policy() {}

    enum Role {
        REQUESTER,
        APPROVER,
        ADMIN,
        AUDITOR
    }

    enum State {
        DRAFT,
        SUBMITTED,
        CANCELLED,
        APPROVED,
        REJECTED,
        PAID
    }

    record Actor(String org, String id, Role role, String trace) {
        void require(Role... allowed) {
            if (!List.of(allowed).contains(role)) throw failure(403, "FORBIDDEN");
        }
    }

    record Draft(String title, long amountMinor, String currency, String category, String evidence) {
        Draft {
            if (title == null
                    || title.isBlank()
                    || title.length() > 160
                    || amountMinor < 1
                    || amountMinor > 9007199254740991L) throw invalid();
            if (currency == null
                    || !currency.matches("[A-Z]{3}")
                    || category == null
                    || category.isBlank()
                    || category.length() > 64) throw invalid();
            if (evidence == null) evidence = "";
            if (evidence.length() > 2000) throw invalid();
        }
    }

    record Change(State to, String comment) {}

    record Period(java.time.LocalDate from, java.time.LocalDate to) {
        Period {
            if (from == null || to == null || to.isBefore(from) || to.isAfter(from.plusDays(366))) throw invalid();
        }
    }

    static String key(HttpHeaders h) {
        String value = h.getFirst("Idempotency-Key");
        if (value == null
                || !value.matches("[A-Za-z0-9._-]{1,128}")
                || h.getOrEmpty("Idempotency-Key").size() != 1) throw invalid();
        return value;
    }

    static long version(HttpHeaders h) {
        String value = h.getFirst(HttpHeaders.IF_MATCH);
        if (value == null) throw failure(428, "IF_MATCH_REQUIRED");
        if (!value.matches("\"[1-9][0-9]{0,17}\"")
                || h.getOrEmpty(HttpHeaders.IF_MATCH).size() != 1) throw invalid();
        return Long.parseLong(value.substring(1, value.length() - 1));
    }

    static List<State> allowed(Role role, State state) {
        return switch (role) {
            case REQUESTER -> state == State.DRAFT ? List.of(State.SUBMITTED, State.CANCELLED) : List.of();
            case APPROVER -> state == State.SUBMITTED ? List.of(State.APPROVED, State.REJECTED) : List.of();
            case ADMIN -> state == State.APPROVED ? List.of(State.PAID) : List.of();
            case AUDITOR -> List.of();
        };
    }

    static void validateRole(Actor a, Change change) {
        if (change.to() == null) throw invalid();
        switch (change.to()) {
            case SUBMITTED, CANCELLED -> a.require(Role.REQUESTER);
            case APPROVED, REJECTED -> {
                a.require(Role.APPROVER);
                if (change.comment() == null || change.comment().isBlank()) throw invalid();
            }
            case PAID -> a.require(Role.ADMIN);
            default -> throw invalid();
        }
        if (change.comment() != null && change.comment().length() > 1000) throw invalid();
    }

    static void validate(Actor a, State state, Change change) {
        if (!allowed(a.role(), state).contains(change.to())) throw conflict(a, state);
    }

    static Failure conflict(Actor a, State state) {
        return new Failure(409, "INVALID_TRANSITION", allowed(a.role(), state));
    }

    static Failure failure(int status, String code) {
        return new Failure(status, code, List.of());
    }

    static Failure invalid() {
        return failure(400, "VALIDATION_FAILED");
    }

    static Failure missing() {
        return failure(404, "NOT_FOUND");
    }

    static final class Failure extends RuntimeException {
        private static final long serialVersionUID = 1L;
        final int status;
        final List<State> allowed;

        Failure(int status, String code, List<State> allowed) {
            super(code);
            this.status = status;
            this.allowed = allowed;
        }
    }
}
