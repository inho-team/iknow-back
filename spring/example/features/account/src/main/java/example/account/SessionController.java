package example.account;

import example.shared.DomainError;
import example.shared.WorkflowFailure;
import example.shared.WorkflowLimits;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
@ConditionalOnProperty(name = "example.workflows.enabled", havingValue = "true")
class SessionController {
    private final WorkflowLimits limits;
    private final Sessions sessions;
    private final boolean registration;

    SessionController(
            WorkflowLimits limits,
            Sessions sessions,
            @Value("${example.workflows.registration:false}") boolean registration) {
        this.limits = limits;
        this.sessions = sessions;
        this.registration = registration;
    }

    record Credentials(@Nullable String username, @Nullable String password) {
        @Override
        public String toString() {
            return "Credentials[redacted]";
        }
    }

    @PostMapping("/accounts")
    ResponseEntity<Void> register(jakarta.servlet.http.HttpServletRequest request, @RequestBody Credentials input) {
        if (!registration) throw new WorkflowFailure(DomainError.NotFound.REGISTRATION_CLOSED);
        limits.take("signup", limits.address(request), 5, 3600);
        if (!sessions.register(new Username(input.username()), new Password(input.password()))) {
            throw new WorkflowFailure(DomainError.Conflict.USERNAME_TAKEN);
        }
        return ResponseEntity.status(201).build();
    }

    @PostMapping("/session")
    ResponseEntity<SessionResponse> login(
            jakarta.servlet.http.HttpServletRequest request, @RequestBody Credentials input) {
        limits.take("login", limits.address(request), 30, 60);
        Username username;
        Password password;
        try {
            username = new Username(input.username());
            password = new Password(input.password());
        } catch (WorkflowFailure invalidCredentials) {
            throw WorkflowFailure.unauthorized();
        }
        var token = sessions.login(username, password).orElseThrow(WorkflowFailure::unauthorized);
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(new SessionResponse(token, Sessions.LIFETIME_SECONDS));
    }

    @DeleteMapping("/session")
    ResponseEntity<Void> logout(@RequestHeader HttpHeaders headers) {
        sessions.logout(headers);
        return ResponseEntity.noContent().build();
    }
}
