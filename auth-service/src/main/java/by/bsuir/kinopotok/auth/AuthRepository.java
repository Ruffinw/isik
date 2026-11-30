package by.bsuir.kinopotok.auth;

import by.bsuir.kinopotok.contracts.DatabaseSupport;
import org.springframework.security.crypto.password.PasswordEncoder;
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
class AuthRepository {
    private final PasswordEncoder passwordEncoder;

    AuthRepository(PasswordEncoder passwordEncoder) {
        this.passwordEncoder = passwordEncoder;
        try (Connection connection = DatabaseSupport.open("auth"); Statement statement = connection.createStatement()) {
            statement.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS auth_users (
                        id UUID PRIMARY KEY,
                        email VARCHAR(255) UNIQUE NOT NULL,
                        display_name VARCHAR(120) NOT NULL,
                        password_hash VARCHAR(100) NOT NULL,
                        status VARCHAR(20) NOT NULL
                    )
                    """);
            statement.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS auth_user_roles (
                        user_id UUID NOT NULL,
                        role_code VARCHAR(30) NOT NULL,
                        PRIMARY KEY(user_id, role_code),
                        FOREIGN KEY(user_id) REFERENCES auth_users(id)
                    )
                    """);
            seed(connection, UUID.fromString("00000000-0000-0000-0000-000000000001"),
                    "viewer@kinopotok.by", "Виктор Зритель", "viewer123", List.of("CLIENT"));
            seed(connection, UUID.fromString("00000000-0000-0000-0000-000000000002"),
                    "admin@kinopotok.by", "Анна Администратор", "admin123", List.of("ADMIN"));
        } catch (SQLException exception) {
            throw new IllegalStateException("Не удалось инициализировать базу Auth", exception);
        }
    }

    private void seed(Connection connection, UUID id, String email, String name, String password, List<String> roles)
            throws SQLException {
        if (findByEmail(email).isPresent()) return;
        insert(connection, id, email, name, passwordEncoder.encode(password), roles);
    }

    Optional<AuthUser> findByEmail(String email) {
        try (Connection connection = DatabaseSupport.open("auth");
             PreparedStatement statement = connection.prepareStatement("SELECT * FROM auth_users WHERE email = ?")) {
            statement.setString(1, email.toLowerCase());
            try (ResultSet row = statement.executeQuery()) {
                return row.next() ? Optional.of(map(connection, row)) : Optional.empty();
            }
        } catch (SQLException exception) {
            throw new IllegalStateException("Ошибка чтения Auth", exception);
        }
    }

    Optional<AuthUser> findById(UUID id) {
        try (Connection connection = DatabaseSupport.open("auth");
             PreparedStatement statement = connection.prepareStatement("SELECT * FROM auth_users WHERE id = ?")) {
            statement.setObject(1, id);
            try (ResultSet row = statement.executeQuery()) {
                return row.next() ? Optional.of(map(connection, row)) : Optional.empty();
            }
        } catch (SQLException exception) {
            throw new IllegalStateException("Ошибка чтения Auth", exception);
        }
    }

    AuthUser create(String email, String displayName, String passwordHash) {
        UUID id = UUID.randomUUID();
        try (Connection connection = DatabaseSupport.open("auth")) {
            insert(connection, id, email.toLowerCase(), displayName, passwordHash, List.of("CLIENT"));
            return findById(id).orElseThrow();
        } catch (SQLException exception) {
            throw new IllegalStateException("Ошибка регистрации Auth", exception);
        }
    }

    private void insert(Connection connection, UUID id, String email, String name,
                        String passwordHash, List<String> roles) throws SQLException {
        try (PreparedStatement user = connection.prepareStatement("""
                INSERT INTO auth_users(id, email, display_name, password_hash, status)
                VALUES (?, ?, ?, ?, 'ACTIVE')
                """)) {
            user.setObject(1, id);
            user.setString(2, email.toLowerCase());
            user.setString(3, name);
            user.setString(4, passwordHash);
            user.executeUpdate();
        }
        for (String role : roles) {
            try (PreparedStatement roleStatement = connection.prepareStatement("""
                    INSERT INTO auth_user_roles(user_id, role_code) VALUES (?, ?)
                    """)) {
                roleStatement.setObject(1, id);
                roleStatement.setString(2, role);
                roleStatement.executeUpdate();
            }
        }
    }

    private AuthUser map(Connection connection, ResultSet row) throws SQLException {
        UUID id = row.getObject("id", UUID.class);
        List<String> roles = new ArrayList<>();
        try (PreparedStatement statement = connection.prepareStatement("""
                SELECT role_code FROM auth_user_roles WHERE user_id = ? ORDER BY role_code
                """)) {
            statement.setObject(1, id);
            try (ResultSet roleRows = statement.executeQuery()) {
                while (roleRows.next()) roles.add(roleRows.getString("role_code"));
            }
        }
        return new AuthUser(id, row.getString("email"), row.getString("display_name"),
                row.getString("password_hash"), row.getString("status"), roles);
    }

    record AuthUser(UUID id, String email, String displayName, String passwordHash,
                    String status, List<String> roles) {
    }
}
