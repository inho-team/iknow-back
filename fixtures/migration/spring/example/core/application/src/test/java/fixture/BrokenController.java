package fixture;

import javax.sql.DataSource;
import org.springframework.web.bind.annotation.RestController;

@RestController
public record BrokenController(DataSource database) {}
