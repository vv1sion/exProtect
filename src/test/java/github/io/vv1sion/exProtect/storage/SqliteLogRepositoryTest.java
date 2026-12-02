package github.io.vv1sion.exProtect.storage;

import java.nio.file.Path;
import java.sql.SQLException;

class SqliteLogRepositoryTest extends LogRepositoryContract {

    @Override
    Database open(Path folder) throws SQLException {
        return new SqliteDatabase(folder.resolve("data.db").toFile());
    }
}
