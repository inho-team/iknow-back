package example;

import example.domain.ServiceHealth;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
class HealthController {
    private final HealthService service;

    HealthController(HealthService service) {
        this.service = service;
    }

    @GetMapping("/health")
    public ResponseEntity<ServiceHealth> health() {
        return ResponseEntity.ok(service.health());
    }

    @GetMapping("/ready")
    public ResponseEntity<ServiceHealth> readiness() {
        boolean ready = service.ready();
        return ResponseEntity.status(ready ? HttpStatus.OK : HttpStatus.SERVICE_UNAVAILABLE)
                .cacheControl(CacheControl.noStore())
                .body(ready ? ServiceHealth.ok() : ServiceHealth.unavailable());
    }
}
