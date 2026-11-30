package by.bsuir.kinopotok.identity;

import by.bsuir.kinopotok.contracts.DatabaseSupport;
import by.bsuir.kinopotok.contracts.model.UserView;
import org.springframework.stereotype.Repository;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
class IdentityRepository {
    static final UUID DEMO_USER_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");

    IdentityRepository() {
        try (Connection connection = DatabaseSupport.open("identity");
             Statement statement = connection.createStatement()) {
            statement.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS users (
                        id UUID PRIMARY KEY,
                        email VARCHAR(255) UNIQUE NOT NULL,
                        display_name VARCHAR(120) NOT NULL,
                        status VARCHAR(20) NOT NULL
                    )
                    """);
            statement.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS roles (
                        id SMALLINT PRIMARY KEY,
                        code VARCHAR(30) UNIQUE NOT NULL,
                        name VARCHAR(80) NOT NULL
                    )
                    """);
            statement.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS user_roles (
                        user_id UUID NOT NULL,
                        role_id SMALLINT NOT NULL,
                        PRIMARY KEY (user_id, role_id),
                        FOREIGN KEY (user_id) REFERENCES users(id),
                        FOREIGN KEY (role_id) REFERENCES roles(id)
                    )
                    """);
            statement.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS clients (
                        user_id UUID PRIMARY KEY,
                        language VARCHAR(8) NOT NULL,
                        preferred_quality VARCHAR(16) NOT NULL,
                        FOREIGN KEY (user_id) REFERENCES users(id)
                    )
                    """);
            statement.executeUpdate("MERGE INTO roles KEY(id) VALUES (1, 'CLIENT', 'Клиент')");
            statement.executeUpdate("MERGE INTO roles KEY(id) VALUES (2, 'EMPLOYEE', 'Сотрудник')");
            statement.executeUpdate("MERGE INTO roles KEY(id) VALUES (3, 'ADMIN', 'Администратор')");
            statement.executeUpdate("""
                    MERGE INTO users KEY(id) VALUES
                    ('00000000-0000-0000-0000-000000000001', 'viewer@kinopotok.by', 'Виктор Зритель', 'ACTIVE'),
                    ('00000000-0000-0000-0000-000000000002', 'admin@kinopotok.by', 'Анна Администратор', 'ACTIVE')
                    """);
            statement.executeUpdate("""
                    MERGE INTO clients KEY(user_id) VALUES
                    ('00000000-0000-0000-0000-000000000001', 'ru', 'UHD'),
                    ('00000000-0000-0000-0000-000000000002', 'ru', 'UHD')
                    """);
            statement.executeUpdate("""
                    MERGE INTO user_roles KEY(user_id, role_id) VALUES
                    ('00000000-0000-0000-0000-000000000001', 1),
                    ('00000000-0000-0000-0000-000000000002', 3)
                    """);
        } catch (SQLException exception) {
            throw new IllegalStateException("Не удалось инициализировать базу Identity", exception);
        }
    }

    Optional<UserView> findById(UUID userId) {
        String sql = """
                SELECT u.id, u.email, u.display_name, u.status, c.language, c.preferred_quality
                FROM users u LEFT JOIN clients c ON c.user_id = u.id WHERE u.id = ?
                """;
        try (Connection connection = DatabaseSupport.open("identity");
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setObject(1, userId);
            try (ResultSet resultSet = statement.executeQuery()) {
                if (!resultSet.next()) {
                    return Optional.empty();
                }
                List<String> roles = new ArrayList<>();
                try (PreparedStatement roleStatement = connection.prepareStatement("""
                        SELECT r.code FROM roles r
                        JOIN user_roles ur ON ur.role_id = r.id
                        WHERE ur.user_id = ? ORDER BY r.id
                        """)) {
                    roleStatement.setObject(1, userId);
                    try (ResultSet roleSet = roleStatement.executeQuery()) {
                        while (roleSet.next()) {
                            roles.add(roleSet.getString("code"));
                        }
                    }
                }
                return Optional.of(new UserView(
                        resultSet.getObject("id", UUID.class), resultSet.getString("email"),
                        resultSet.getString("display_name"), resultSet.getString("status"), roles,
                        resultSet.getString("language"), resultSet.getString("preferred_quality")
                ));
            }
        } catch (SQLException exception) {
            throw new IllegalStateException("Ошибка чтения Identity", exception);
        }
    }

    UserView create(UUID id, String email, String displayName, List<String> roleCodes) {
        try (Connection connection = DatabaseSupport.open("identity")) {
            connection.setAutoCommit(false);
            try (PreparedStatement user = connection.prepareStatement("""
                    INSERT INTO users(id, email, display_name, status) VALUES (?, ?, ?, 'ACTIVE')
                    """)) {
                user.setObject(1, id);
                user.setString(2, email);
                user.setString(3, displayName);
                user.executeUpdate();
            }
            try (PreparedStatement client = connection.prepareStatement("""
                    INSERT INTO clients(user_id, language, preferred_quality) VALUES (?, 'ru', 'HD')
                    """)) {
                client.setObject(1, id);
                client.executeUpdate();
            }
            for (String role : roleCodes) {
                try (PreparedStatement roleStatement = connection.prepareStatement("""
                        INSERT INTO user_roles(user_id, role_id)
                        SELECT ?, id FROM roles WHERE code = ?
                        """)) {
                    roleStatement.setObject(1, id);
                    roleStatement.setString(2, role);
                    roleStatement.executeUpdate();
                }
            }
            connection.commit();
            return findById(id).orElseThrow();
        } catch (SQLException exception) {
            throw new IllegalStateException("Ошибка создания Identity", exception);
        }
    }
}
