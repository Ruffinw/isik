package by.bsuir.kinopotok.identity;

import by.bsuir.kinopotok.contracts.DatabaseSupport;
import by.bsuir.kinopotok.contracts.model.UserView;
import org.springframework.stereotype.Repository;

import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
class IdentityRepository {
    private static final String DATABASE = "identity";

    IdentityRepository() {
        try (Connection connection = DatabaseSupport.open(DATABASE); Statement statement = connection.createStatement()) {
            statement.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS users(
                      id UUID PRIMARY KEY,email VARCHAR(255) UNIQUE NOT NULL,display_name VARCHAR(120) NOT NULL,
                      birth_date DATE,status VARCHAR(20) NOT NULL,language VARCHAR(8) NOT NULL,
                      preferred_quality VARCHAR(16) NOT NULL,employee_position VARCHAR(120),employee_department VARCHAR(120))
                    """);
            statement.executeUpdate("ALTER TABLE users ADD COLUMN IF NOT EXISTS employee_position VARCHAR(120)");
            statement.executeUpdate("ALTER TABLE users ADD COLUMN IF NOT EXISTS employee_department VARCHAR(120)");
            statement.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS user_roles(
                      user_id UUID NOT NULL,role_code VARCHAR(30) NOT NULL,
                      PRIMARY KEY(user_id,role_code),FOREIGN KEY(user_id) REFERENCES users(id))
                    """);
            statement.executeUpdate("CREATE TABLE IF NOT EXISTS identity_operations(request_id UUID PRIMARY KEY,user_id UUID NOT NULL)");
        } catch (SQLException exception) {
            throw failure(exception);
        }
    }

    Optional<UserView> findById(UUID id) {
        try (Connection connection = DatabaseSupport.open(DATABASE)) {
            return findById(connection, id);
        } catch (SQLException exception) {
            throw failure(exception);
        }
    }

    UserView create(UUID id, String email, String name, LocalDate birthDate, List<String> roles, UUID requestId) {
        Optional<UUID> repeated = operation(requestId);
        if (repeated.isPresent()) return findById(repeated.get()).orElseThrow();
        Optional<UserView> existing = findById(id);
        if (existing.isPresent()) return existing.get();
        try (Connection connection = DatabaseSupport.open(DATABASE)) {
            connection.setAutoCommit(false);
            try (PreparedStatement statement = connection.prepareStatement("""
                    INSERT INTO users(id,email,display_name,birth_date,status,language,preferred_quality)
                    VALUES (?,?,?,?,'ACTIVE','ru','HD')
                    """)) {
                statement.setObject(1, id);
                statement.setString(2, email.toLowerCase());
                statement.setString(3, name);
                statement.setObject(4, birthDate);
                statement.executeUpdate();
            }
            for (String role : roles) setRole(connection, id, role, true);
            recordOperation(connection, requestId, id);
            connection.commit();
            return findById(id).orElseThrow();
        } catch (SQLException exception) {
            Optional<UUID> concurrent = operation(requestId);
            if (concurrent.isPresent()) return findById(concurrent.get()).orElseThrow();
            throw failure(exception);
        }
    }

    List<UserView> findActiveByRole(String role) { return list(null, "ACTIVE", role, 10_000, 0); }

    List<UserView> list(String search, String status, String role, int limit, int offset) {
        List<UserView> result = new ArrayList<>();
        StringBuilder sql = new StringBuilder("SELECT DISTINCT u.* FROM users u");
        if (role != null && !role.isBlank()) sql.append(" JOIN user_roles f ON f.user_id=u.id");
        sql.append(" WHERE 1=1");
        List<Object> parameters = new ArrayList<>();
        if (search != null && !search.isBlank()) {
            sql.append(" AND (LOWER(u.email) LIKE ? OR LOWER(u.display_name) LIKE ?)");
            String pattern = "%" + search.toLowerCase() + "%";
            parameters.add(pattern);
            parameters.add(pattern);
        }
        if (status != null && !status.isBlank()) { sql.append(" AND u.status=?"); parameters.add(status.toUpperCase()); }
        if (role != null && !role.isBlank()) { sql.append(" AND f.role_code=?"); parameters.add(role.toUpperCase()); }
        sql.append(" ORDER BY u.email LIMIT ? OFFSET ?");
        parameters.add(Math.max(1, Math.min(limit, 100)));
        parameters.add(Math.max(0, offset));
        try (Connection connection = DatabaseSupport.open(DATABASE);
             PreparedStatement statement = connection.prepareStatement(sql.toString())) {
            for (int index = 0; index < parameters.size(); index++) statement.setObject(index + 1, parameters.get(index));
            try (ResultSet rows = statement.executeQuery()) {
                while (rows.next()) result.add(map(connection, rows));
            }
            return result;
        } catch (SQLException exception) {
            throw failure(exception);
        }
    }

    UserView assignRole(UUID id, String role, boolean enabled, UUID requestId) {
        Optional<UUID> repeated = operation(requestId);
        if (repeated.isPresent()) return findById(repeated.get()).orElseThrow();
        try (Connection connection = DatabaseSupport.open(DATABASE)) {
            connection.setAutoCommit(false);
            if (findById(connection, id).isEmpty()) throw new IllegalStateException("Пользователь не найден");
            setRole(connection, id, role, enabled);
            if (enabled && "EMPLOYEE".equals(role)) {
                try (PreparedStatement statement = connection.prepareStatement("""
                        UPDATE users SET employee_position=COALESCE(employee_position,'Контент-менеджер'),
                          employee_department=COALESCE(employee_department,'Каталог') WHERE id=?
                        """)) {
                    statement.setObject(1, id);
                    statement.executeUpdate();
                }
            }
            recordOperation(connection, requestId, id);
            connection.commit();
            return findById(id).orElseThrow();
        } catch (SQLException exception) {
            throw failure(exception);
        }
    }

    UserView changeStatus(UUID id, String status, UUID requestId) {
        Optional<UUID> repeated = operation(requestId);
        if (repeated.isPresent()) return findById(repeated.get()).orElseThrow();
        try (Connection connection = DatabaseSupport.open(DATABASE)) {
            connection.setAutoCommit(false);
            try (PreparedStatement statement = connection.prepareStatement("UPDATE users SET status=? WHERE id=?")) {
                statement.setString(1, status);
                statement.setObject(2, id);
                if (statement.executeUpdate() == 0) throw new IllegalStateException("Пользователь не найден");
            }
            recordOperation(connection, requestId, id);
            connection.commit();
            return findById(id).orElseThrow();
        } catch (SQLException exception) {
            throw failure(exception);
        }
    }

    UserView updateEmployeeProfile(UUID id, String position, String department, UUID requestId) {
        Optional<UUID> repeated = operation(requestId);
        if (repeated.isPresent()) return findById(repeated.get()).orElseThrow();
        try (Connection connection = DatabaseSupport.open(DATABASE)) {
            connection.setAutoCommit(false);
            try (PreparedStatement statement = connection.prepareStatement(
                    "UPDATE users SET employee_position=?,employee_department=? WHERE id=?")) {
                statement.setString(1, position);
                statement.setString(2, department);
                statement.setObject(3, id);
                if (statement.executeUpdate() == 0) throw new IllegalStateException("Пользователь не найден");
            }
            setRole(connection, id, "EMPLOYEE", true);
            recordOperation(connection, requestId, id);
            connection.commit();
            return findById(id).orElseThrow();
        } catch (SQLException exception) {
            throw failure(exception);
        }
    }

    private Optional<UserView> findById(Connection connection, UUID id) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("SELECT * FROM users WHERE id=?")) {
            statement.setObject(1, id);
            try (ResultSet row = statement.executeQuery()) {
                return row.next() ? Optional.of(map(connection, row)) : Optional.empty();
            }
        }
    }

    private Optional<UUID> operation(UUID requestId) {
        try (Connection connection = DatabaseSupport.open(DATABASE);
             PreparedStatement statement = connection.prepareStatement(
                     "SELECT user_id FROM identity_operations WHERE request_id=?")) {
            statement.setObject(1, requestId);
            try (ResultSet row = statement.executeQuery()) {
                return row.next() ? Optional.of(row.getObject(1, UUID.class)) : Optional.empty();
            }
        } catch (SQLException exception) {
            throw failure(exception);
        }
    }

    private void recordOperation(Connection connection, UUID requestId, UUID id) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "INSERT INTO identity_operations(request_id,user_id) VALUES (?,?)")) {
            statement.setObject(1, requestId);
            statement.setObject(2, id);
            statement.executeUpdate();
        }
    }

    private void setRole(Connection connection, UUID id, String role, boolean enabled) throws SQLException {
        if (!List.of("CLIENT", "EMPLOYEE", "ADMIN").contains(role)) throw new IllegalArgumentException("Неизвестная роль: " + role);
        if (enabled) {
            try (PreparedStatement statement = connection.prepareStatement(
                    "MERGE INTO user_roles KEY(user_id,role_code) VALUES (?,?)")) {
                statement.setObject(1, id);
                statement.setString(2, role);
                statement.executeUpdate();
            }
        } else {
            try (PreparedStatement statement = connection.prepareStatement(
                    "DELETE FROM user_roles WHERE user_id=? AND role_code=?")) {
                statement.setObject(1, id);
                statement.setString(2, role);
                statement.executeUpdate();
            }
        }
    }

    private UserView map(Connection connection, ResultSet row) throws SQLException {
        UUID id = row.getObject("id", UUID.class);
        List<String> roles = new ArrayList<>();
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT role_code FROM user_roles WHERE user_id=? ORDER BY role_code")) {
            statement.setObject(1, id);
            try (ResultSet roleRows = statement.executeQuery()) {
                while (roleRows.next()) roles.add(roleRows.getString(1));
            }
        }
        Date birthDate = row.getDate("birth_date");
        return new UserView(id, row.getString("email"), row.getString("display_name"),
                birthDate == null ? null : birthDate.toLocalDate(), row.getString("status"), roles,
                row.getString("language"), row.getString("preferred_quality"),
                row.getString("employee_position"), row.getString("employee_department"));
    }

    private IllegalStateException failure(SQLException exception) {
        return new IllegalStateException("Ошибка Identity", exception);
    }
}
