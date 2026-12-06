package by.bsuir.kinopotok.contracts;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.nio.file.Files;
import java.nio.file.Path;

public final class DatabaseSupport {
    private DatabaseSupport() {
    }

    public static Connection open(String databaseName) throws SQLException {
        String dataDirectory = System.getenv("KINOPOTOK_DATA_DIR");
        String url;
        if (dataDirectory == null || dataDirectory.isBlank()) {
            url = "jdbc:h2:mem:" + databaseName + ";DB_CLOSE_DELAY=-1;MODE=PostgreSQL";
        } else {
            try {
                Path directory = Path.of(dataDirectory);
                Files.createDirectories(directory);
                url = "jdbc:h2:file:" + directory.resolve(databaseName).toAbsolutePath()
                        + ";MODE=PostgreSQL;AUTO_SERVER=TRUE";
            } catch (java.io.IOException exception) {
                throw new SQLException("Не удалось подготовить каталог данных", exception);
            }
        }
        return DriverManager.getConnection(url, "sa", "");
    }
}
