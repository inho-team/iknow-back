package example;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.MountableFile;

class MigrationContainerTest {
    @Test
    void bootOnUpgradedSchema() throws Exception {
        boolean docker = DockerClientFactory.instance().isDockerAvailable();
        if (!docker) System.out.println("SKIP PostgreSQL migration smoke: Docker is unavailable");
        assumeTrue(docker, "Docker is unavailable");
        var root = Path.of(System.getProperty("smoke.root"));
        try (var db = new PostgreSQLContainer("postgres:18").withDatabaseName("smoke_test")) {
            db.start();
            var resources = "example/core/application/src/storage/resources";
            for (String dir : new String[] {"migrations", resources}) {
                db.copyFileToContainer(MountableFile.forHostPath(root.resolve(dir)), "/tmp/spring/" + dir);
            }
            var result = db.execInContainer(
                    "sh",
                    "-ec",
                    """
                    export PGUSER="$POSTGRES_USER" PGDATABASE="$POSTGRES_DB" PGPASSWORD="$POSTGRES_PASSWORD"
                    cd /tmp/spring
                    psql -X -v ON_ERROR_STOP=1 -f example/core/application/src/storage/resources/schema.sql
                    sh migrations/migrate.sh
                    """);
            assertEquals(0, result.getExitCode(), result.getStderr());
            new WorkflowTest() {
                @Override
                String initialization() {
                    return "never";
                }
            }.verify(db.getJdbcUrl(), db.getUsername(), db.getPassword());
        }
    }
}
