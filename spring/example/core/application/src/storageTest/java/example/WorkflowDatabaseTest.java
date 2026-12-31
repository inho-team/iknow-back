package example;

import java.sql.DriverManager;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

abstract class WorkflowDatabaseTest {
    abstract void verify(String url, String user, String password) throws Exception;

    @Test
    void embedded() throws Exception {
        verify("jdbc:h2:mem:" + UUID.randomUUID(), "sa", "");
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "IKNOW_TEST_PG_URL", matches = "jdbc:postgresql:.*")
    void postgres() throws Exception {
        var url = System.getenv("IKNOW_TEST_PG_URL");
        var user = System.getenv("IKNOW_TEST_PG_USER");
        var password = System.getenv("IKNOW_TEST_PG_PASSWORD");
        var schema = "test_" + UUID.randomUUID().toString().replace("-", "");
        try (var connection = DriverManager.getConnection(url, user, password);
                var statement = connection.createStatement()) {
            statement.execute("CREATE SCHEMA " + schema);
            try {
                verify(url + "?currentSchema=" + schema, user, password);
            } finally {
                statement.execute("DROP SCHEMA " + schema + " CASCADE");
            }
        }
    }
}
