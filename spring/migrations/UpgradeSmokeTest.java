package example;

import org.junit.jupiter.api.Test;

class UpgradeSmokeTest extends WorkflowTest {
    @Test void migrated() throws Exception {
        verify(System.getenv("IKNOW_TEST_PG_URL") + "?currentSchema=" + System.getenv("UPGRADE_SCHEMA"),
                System.getenv("IKNOW_TEST_PG_USER"), System.getenv("IKNOW_TEST_PG_PASSWORD"));
    }
}
