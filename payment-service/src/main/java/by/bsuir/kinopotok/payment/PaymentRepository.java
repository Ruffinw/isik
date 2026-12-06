package by.bsuir.kinopotok.payment;

import by.bsuir.kinopotok.contracts.DatabaseSupport;
import by.bsuir.kinopotok.contracts.model.DomainEvent;
import by.bsuir.kinopotok.contracts.model.PaymentView;
import by.bsuir.kinopotok.runtime.TransactionalEventStore;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;

@Repository
class PaymentRepository {
    private static final String DATABASE = "payment";
    private final TransactionalEventStore events;

    PaymentRepository(TransactionalEventStore events) {
        this.events = events;
        try (Connection connection = DatabaseSupport.open(DATABASE); Statement statement = connection.createStatement()) {
            statement.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS payments(
                      id UUID PRIMARY KEY,request_id UUID UNIQUE NOT NULL,user_id UUID NOT NULL,
                      subscription_id UUID NOT NULL,amount NUMERIC(12,2) NOT NULL,currency CHAR(3) NOT NULL,
                      status VARCHAR(20) NOT NULL,method VARCHAR(20) NOT NULL,paid_at TIMESTAMP)
                    """);
        } catch (SQLException exception) {
            throw failure(exception);
        }
    }

    Optional<PaymentView> byId(UUID id) { return query("SELECT * FROM payments WHERE id=?", id); }
    Optional<PaymentView> byRequest(UUID requestId) { return query("SELECT * FROM payments WHERE request_id=?", requestId); }

    List<PaymentView> byUser(UUID userId, int limit) {
        List<PaymentView> result = new ArrayList<>();
        try (Connection connection = DatabaseSupport.open(DATABASE);
             PreparedStatement statement = connection.prepareStatement(
                     "SELECT * FROM payments WHERE user_id=? ORDER BY paid_at DESC LIMIT ?")) {
            statement.setObject(1, userId);
            statement.setInt(2, Math.max(1, Math.min(limit, 100)));
            try (ResultSet rows = statement.executeQuery()) {
                while (rows.next()) result.add(map(rows));
            }
            return result;
        } catch (SQLException exception) {
            throw failure(exception);
        }
    }

    PaymentView charge(UUID requestId, UUID userId, UUID subscriptionId, BigDecimal amount,
                       String currency, String method, Function<PaymentView, DomainEvent> eventFactory) {
        Optional<PaymentView> repeated = byRequest(requestId);
        if (repeated.isPresent()) return repeated.get();
        UUID id = UUID.randomUUID();
        LocalDateTime paidAt = LocalDateTime.now();
        PaymentView payment = new PaymentView(id, userId, subscriptionId, amount, currency, "COMPLETED", method, paidAt);
        try (Connection connection = DatabaseSupport.open(DATABASE)) {
            connection.setAutoCommit(false);
            try (PreparedStatement statement = connection.prepareStatement(
                    "INSERT INTO payments VALUES (?,?,?,?,?,?,'COMPLETED',?,?)")) {
                statement.setObject(1, id);
                statement.setObject(2, requestId);
                statement.setObject(3, userId);
                statement.setObject(4, subscriptionId);
                statement.setBigDecimal(5, amount);
                statement.setString(6, currency);
                statement.setString(7, method);
                statement.setObject(8, paidAt);
                statement.executeUpdate();
            }
            events.append(connection, eventFactory.apply(payment));
            connection.commit();
            return payment;
        } catch (SQLException exception) {
            return byRequest(requestId).orElseThrow(() -> failure(exception));
        }
    }

    private Optional<PaymentView> query(String sql, UUID id) {
        try (Connection connection = DatabaseSupport.open(DATABASE);
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setObject(1, id);
            try (ResultSet row = statement.executeQuery()) {
                return row.next() ? Optional.of(map(row)) : Optional.empty();
            }
        } catch (SQLException exception) {
            throw failure(exception);
        }
    }

    private PaymentView map(ResultSet row) throws SQLException {
        Timestamp paidAt = row.getTimestamp("paid_at");
        return new PaymentView(row.getObject("id", UUID.class), row.getObject("user_id", UUID.class),
                row.getObject("subscription_id", UUID.class), row.getBigDecimal("amount"), row.getString("currency"),
                row.getString("status"), row.getString("method"), paidAt == null ? null : paidAt.toLocalDateTime());
    }

    private IllegalStateException failure(SQLException exception) {
        return new IllegalStateException("Ошибка Payment", exception);
    }
}
