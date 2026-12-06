package by.bsuir.kinopotok.subscription;

import by.bsuir.kinopotok.contracts.BusinessRuleException;
import by.bsuir.kinopotok.contracts.DatabaseSupport;
import by.bsuir.kinopotok.contracts.model.DomainEvent;
import by.bsuir.kinopotok.contracts.model.PlanView;
import by.bsuir.kinopotok.contracts.model.SubscriptionView;
import by.bsuir.kinopotok.runtime.TransactionalEventStore;
import org.springframework.stereotype.Repository;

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
class SubscriptionRepository {
    private static final String DATABASE = "subscription";
    private final TransactionalEventStore events;

    SubscriptionRepository(TransactionalEventStore events) {
        this.events = events;
        try (Connection connection = DatabaseSupport.open(DATABASE); Statement statement = connection.createStatement()) {
            statement.executeUpdate("CREATE TABLE IF NOT EXISTS plans(code VARCHAR(32) PRIMARY KEY,price NUMERIC(10,2) NOT NULL,currency CHAR(3) NOT NULL,period_days INTEGER NOT NULL,max_quality VARCHAR(16) NOT NULL,active BOOLEAN NOT NULL)");
            statement.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS subscriptions(
                      id UUID PRIMARY KEY,user_id UUID NOT NULL,active_user_id UUID UNIQUE,plan_code VARCHAR(32) NOT NULL,
                      price NUMERIC(10,2) NOT NULL,currency CHAR(3) NOT NULL,period_days INTEGER NOT NULL,
                      max_quality VARCHAR(16) NOT NULL,status VARCHAR(32) NOT NULL,starts_at TIMESTAMP NOT NULL,
                      ends_at TIMESTAMP NOT NULL,auto_renew BOOLEAN NOT NULL,payment_id UUID)
                    """);
            statement.executeUpdate("CREATE TABLE IF NOT EXISTS user_locks(user_id UUID PRIMARY KEY)");
            statement.executeUpdate("CREATE TABLE IF NOT EXISTS subscription_operations(request_id UUID PRIMARY KEY,operation VARCHAR(20) NOT NULL,subscription_id UUID NOT NULL)");
            try (ResultSet count = statement.executeQuery("SELECT COUNT(*) FROM plans")) {
                count.next();
                if (count.getLong(1) == 0) {
                    statement.executeUpdate("INSERT INTO plans VALUES ('BASIC',14.90,'BYN',30,'HD',TRUE),('PREMIUM',29.90,'BYN',30,'UHD',TRUE)");
                }
            }
        } catch (SQLException exception) {
            throw failure(exception);
        }
    }

    List<PlanView> plans() {
        List<PlanView> result = new ArrayList<>();
        try (Connection connection = DatabaseSupport.open(DATABASE);
             PreparedStatement statement = connection.prepareStatement("SELECT * FROM plans WHERE active=TRUE ORDER BY price");
             ResultSet rows = statement.executeQuery()) {
            while (rows.next()) result.add(new PlanView(rows.getString("code"), rows.getBigDecimal("price"),
                    rows.getString("currency"), rows.getInt("period_days"), rows.getString("max_quality"), rows.getBoolean("active")));
            return result;
        } catch (SQLException exception) {
            throw failure(exception);
        }
    }

    Optional<PlanView> plan(String code) { return plans().stream().filter(plan -> plan.code().equalsIgnoreCase(code)).findFirst(); }
    Optional<SubscriptionView> current(UUID userId) { return query("SELECT * FROM subscriptions WHERE user_id=? ORDER BY ends_at DESC LIMIT 1", userId); }
    Optional<SubscriptionView> byId(UUID id) { return query("SELECT * FROM subscriptions WHERE id=?", id); }

    Optional<UUID> operation(UUID requestId) {
        try (Connection connection = DatabaseSupport.open(DATABASE)) {
            return operation(connection, requestId);
        } catch (SQLException exception) {
            throw failure(exception);
        }
    }

    SubscriptionView reserve(UUID requestId, UUID userId, PlanView plan, boolean autoRenew) {
        Optional<UUID> repeated = operation(requestId);
        if (repeated.isPresent()) return byId(repeated.get()).orElseThrow();
        try (Connection connection = DatabaseSupport.open(DATABASE)) {
            connection.setAutoCommit(false);
            lockUser(connection, userId);
            Optional<UUID> completedWhileWaiting = operation(connection, requestId);
            if (completedWhileWaiting.isPresent()) {
                SubscriptionView repeatedValue = byId(connection, completedWhileWaiting.get(), false).orElseThrow();
                connection.rollback();
                return repeatedValue;
            }
            try (PreparedStatement cleanup = connection.prepareStatement("""
                    UPDATE subscriptions
                    SET active_user_id=NULL,status=CASE WHEN status IN ('ACTIVE','CANCEL_AT_PERIOD_END') THEN 'EXPIRED' ELSE status END
                    WHERE active_user_id=? AND ends_at<=CURRENT_TIMESTAMP
                    """)) {
                cleanup.setObject(1, userId);
                cleanup.executeUpdate();
            }
            try (PreparedStatement query = connection.prepareStatement("""
                    SELECT 1 FROM subscriptions
                    WHERE active_user_id=? AND status IN ('PENDING','ACTIVE','CANCEL_AT_PERIOD_END')
                      AND ends_at>CURRENT_TIMESTAMP
                    """)) {
                query.setObject(1, userId);
                try (ResultSet row = query.executeQuery()) {
                    if (row.next()) throw new BusinessRuleException("У пользователя уже есть действующая или оформляемая подписка");
                }
            }
            UUID id = UUID.randomUUID();
            LocalDateTime now = LocalDateTime.now();
            try (PreparedStatement statement = connection.prepareStatement("""
                    INSERT INTO subscriptions VALUES (?,?,?,?,?,?,?,?, 'PENDING',?,?,?,NULL)
                    """)) {
                statement.setObject(1, id);
                statement.setObject(2, userId);
                statement.setObject(3, userId);
                statement.setString(4, plan.code());
                statement.setBigDecimal(5, plan.price());
                statement.setString(6, plan.currency());
                statement.setInt(7, plan.periodDays());
                statement.setString(8, plan.maxQuality());
                statement.setObject(9, now);
                statement.setObject(10, now.plusDays(plan.periodDays()));
                statement.setBoolean(11, autoRenew);
                statement.executeUpdate();
            }
            recordOperation(connection, requestId, "START", id);
            connection.commit();
            return byId(id).orElseThrow();
        } catch (SQLException exception) {
            Optional<UUID> concurrent = operation(requestId);
            if (concurrent.isPresent()) return byId(concurrent.get()).orElseThrow();
            throw failure(exception);
        }
    }

    SubscriptionView activate(UUID id, UUID paymentId, Function<SubscriptionView, DomainEvent> eventFactory) {
        try (Connection connection = DatabaseSupport.open(DATABASE)) {
            connection.setAutoCommit(false);
            SubscriptionView current = byId(connection, id, true).orElseThrow();
            if (!"PENDING".equals(current.status())) {
                connection.rollback();
                return current;
            }
            try (PreparedStatement statement = connection.prepareStatement(
                    "UPDATE subscriptions SET status='ACTIVE',payment_id=? WHERE id=?")) {
                statement.setObject(1, paymentId);
                statement.setObject(2, id);
                statement.executeUpdate();
            }
            SubscriptionView active = byId(connection, id, false).orElseThrow();
            events.append(connection, eventFactory.apply(active));
            connection.commit();
            return active;
        } catch (SQLException exception) {
            throw failure(exception);
        }
    }

    SubscriptionView renew(UUID requestId, UUID userId, UUID paymentId,
                           Function<SubscriptionView, DomainEvent> eventFactory) {
        Optional<UUID> repeated = operation(requestId);
        if (repeated.isPresent()) return byId(repeated.get()).orElseThrow();
        try (Connection connection = DatabaseSupport.open(DATABASE)) {
            connection.setAutoCommit(false);
            lockUser(connection, userId);
            SubscriptionView current = current(connection, userId, true)
                    .filter(value -> List.of("ACTIVE", "CANCEL_AT_PERIOD_END").contains(value.status())
                            && value.endsAt().isAfter(LocalDateTime.now()))
                    .orElseThrow(() -> new BusinessRuleException("Нет подписки для продления"));
            try (PreparedStatement statement = connection.prepareStatement("""
                    UPDATE subscriptions SET ends_at=?,status='ACTIVE',auto_renew=TRUE,payment_id=? WHERE id=?
                    """)) {
                statement.setObject(1, current.endsAt().plusDays(current.periodDays()));
                statement.setObject(2, paymentId);
                statement.setObject(3, current.id());
                statement.executeUpdate();
            }
            recordOperation(connection, requestId, "RENEW", current.id());
            SubscriptionView renewed = byId(connection, current.id(), false).orElseThrow();
            events.append(connection, eventFactory.apply(renewed));
            connection.commit();
            return renewed;
        } catch (SQLException exception) {
            Optional<UUID> concurrent = operation(requestId);
            if (concurrent.isPresent()) return byId(concurrent.get()).orElseThrow();
            throw failure(exception);
        }
    }

    SubscriptionView cancel(UUID requestId, UUID userId, Function<SubscriptionView, DomainEvent> eventFactory) {
        Optional<UUID> repeated = operation(requestId);
        if (repeated.isPresent()) return byId(repeated.get()).orElseThrow();
        try (Connection connection = DatabaseSupport.open(DATABASE)) {
            connection.setAutoCommit(false);
            lockUser(connection, userId);
            SubscriptionView current = current(connection, userId, true)
                    .filter(value -> List.of("ACTIVE", "CANCEL_AT_PERIOD_END").contains(value.status())
                            && value.endsAt().isAfter(LocalDateTime.now()))
                    .orElseThrow(() -> new BusinessRuleException("Нет активной подписки"));
            try (PreparedStatement statement = connection.prepareStatement(
                    "UPDATE subscriptions SET status='CANCEL_AT_PERIOD_END',auto_renew=FALSE WHERE id=?")) {
                statement.setObject(1, current.id());
                statement.executeUpdate();
            }
            recordOperation(connection, requestId, "CANCEL", current.id());
            SubscriptionView cancelled = byId(connection, current.id(), false).orElseThrow();
            events.append(connection, eventFactory.apply(cancelled));
            connection.commit();
            return cancelled;
        } catch (SQLException exception) {
            Optional<UUID> concurrent = operation(requestId);
            if (concurrent.isPresent()) return byId(concurrent.get()).orElseThrow();
            throw failure(exception);
        }
    }

    private void lockUser(Connection connection, UUID userId) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("MERGE INTO user_locks KEY(user_id) VALUES (?)")) {
            statement.setObject(1, userId);
            statement.executeUpdate();
        }
        try (PreparedStatement statement = connection.prepareStatement("SELECT user_id FROM user_locks WHERE user_id=? FOR UPDATE")) {
            statement.setObject(1, userId);
            try (ResultSet ignored = statement.executeQuery()) { ignored.next(); }
        }
    }

    private void recordOperation(Connection connection, UUID requestId, String operation, UUID subscriptionId) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("INSERT INTO subscription_operations VALUES (?,?,?)")) {
            statement.setObject(1, requestId);
            statement.setString(2, operation);
            statement.setObject(3, subscriptionId);
            statement.executeUpdate();
        }
    }

    private Optional<UUID> operation(Connection connection, UUID requestId) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT subscription_id FROM subscription_operations WHERE request_id=?")) {
            statement.setObject(1, requestId);
            try (ResultSet row = statement.executeQuery()) {
                return row.next() ? Optional.of(row.getObject(1, UUID.class)) : Optional.empty();
            }
        }
    }

    private Optional<SubscriptionView> current(Connection connection, UUID userId, boolean forUpdate) throws SQLException {
        return query(connection, "SELECT * FROM subscriptions WHERE user_id=? ORDER BY ends_at DESC LIMIT 1"
                + (forUpdate ? " FOR UPDATE" : ""), userId);
    }

    private Optional<SubscriptionView> byId(Connection connection, UUID id, boolean forUpdate) throws SQLException {
        return query(connection, "SELECT * FROM subscriptions WHERE id=?" + (forUpdate ? " FOR UPDATE" : ""), id);
    }

    private Optional<SubscriptionView> query(String sql, UUID id) {
        try (Connection connection = DatabaseSupport.open(DATABASE)) {
            return query(connection, sql, id);
        } catch (SQLException exception) {
            throw failure(exception);
        }
    }

    private Optional<SubscriptionView> query(Connection connection, String sql, UUID id) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setObject(1, id);
            try (ResultSet row = statement.executeQuery()) {
                return row.next() ? Optional.of(map(row)) : Optional.empty();
            }
        }
    }

    private SubscriptionView map(ResultSet row) throws SQLException {
        Timestamp startsAt = row.getTimestamp("starts_at");
        Timestamp endsAt = row.getTimestamp("ends_at");
        return new SubscriptionView(row.getObject("id", UUID.class), row.getString("plan_code"),
                row.getBigDecimal("price"), row.getString("currency"), row.getInt("period_days"),
                row.getString("max_quality"), row.getString("status"), startsAt.toLocalDateTime(),
                endsAt.toLocalDateTime(), row.getBoolean("auto_renew"), row.getObject("payment_id", UUID.class));
    }

    private IllegalStateException failure(SQLException exception) {
        return new IllegalStateException("Ошибка Subscription", exception);
    }
}
