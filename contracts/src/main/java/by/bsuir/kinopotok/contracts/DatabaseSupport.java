package by.bsuir.kinopotok.contracts;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;

public final class DatabaseSupport {
    private DatabaseSupport() {
    }

    public static Connection open(String databaseName) throws SQLException {
        String url = "jdbc:h2:mem:" + databaseName + ";DB_CLOSE_DELAY=-1;MODE=PostgreSQL";
        return DriverManager.getConnection(url, "sa", "");
    }
}
