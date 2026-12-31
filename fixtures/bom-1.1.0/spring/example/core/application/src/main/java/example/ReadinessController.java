package example;

import example.domain.ServiceHealth;
import java.sql.SQLException;
import javax.sql.DataSource;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
class ReadinessController {
    private final ObjectProvider<DataSource> dataSource;

    ReadinessController(ObjectProvider<DataSource> dataSource) {
        this.dataSource = dataSource;
    }

    @GetMapping("/ready")
    public ResponseEntity<ServiceHealth> readiness() {
        var source = dataSource.getIfAvailable();
        boolean ready = source == null || canConnect(source);
        return ResponseEntity.status(ready ? HttpStatus.OK : HttpStatus.SERVICE_UNAVAILABLE)
                .cacheControl(CacheControl.noStore())
                .body(ready ? ServiceHealth.ok() : ServiceHealth.unavailable());
    }

    private static boolean canConnect(DataSource source) {
        try (var connection = source.getConnection()) {
            return connection.isValid(1);
        } catch (SQLException unavailable) {
            return false;
        }
    }
}
