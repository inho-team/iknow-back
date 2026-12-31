package example;

import java.sql.SQLException;
import javax.sql.DataSource;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

@Component
record DatabaseReadiness(ObjectProvider<DataSource> dataSource) implements ReadinessProbe {
    @Override
    public boolean ready() {
        var source = dataSource.getIfAvailable();
        return source == null || canConnect(source);
    }

    private static boolean canConnect(DataSource source) {
        try (var connection = source.getConnection()) {
            return connection.isValid(1);
        } catch (SQLException unavailable) {
            return false;
        }
    }
}
