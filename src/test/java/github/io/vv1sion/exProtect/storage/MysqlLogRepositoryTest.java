package github.io.vv1sion.exProtect.storage;

import github.io.vv1sion.exProtect.config.MysqlSettings;
import java.net.URI;
import java.nio.file.Path;
import java.sql.SQLException;
import java.util.Map;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

@EnabledIfEnvironmentVariable(named = MysqlLogRepositoryTest.ENVIRONMENT, matches = "mysql://.+")
class MysqlLogRepositoryTest extends LogRepositoryContract {

    static final String ENVIRONMENT = "EXPROTECT_TEST_MYSQL";

    @Override
    Database open(Path folder) throws SQLException {
        var uri = URI.create(System.getenv(ENVIRONMENT));
        var credentials = uri.getUserInfo().split(":", 2);
        var settings = new MysqlSettings(uri.getHost(), uri.getPort(), uri.getPath().substring(1),
            credentials[0], credentials.length > 1 ? credentials[1] : "", 2,
            Map.of("useSSL", "false", "allowPublicKeyRetrieval", "true"));
        return new MysqlDatabase(settings);
    }

    @Override
    void cleanUp(Database database) throws SQLException {
        database.write(connection -> {
            try (var statement = connection.createStatement()) {
                statement.execute("DROP TABLE IF EXISTS ep_log, ep_actor, ep_world, ep_data, ep_import");
            }
            return null;
        });
    }
}
