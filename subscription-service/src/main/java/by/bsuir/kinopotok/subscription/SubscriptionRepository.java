package by.bsuir.kinopotok.subscription;

import by.bsuir.kinopotok.contracts.DatabaseSupport;
import by.bsuir.kinopotok.contracts.model.SubscriptionView;
import org.springframework.stereotype.Repository;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Optional;
import java.util.UUID;

@Repository
class SubscriptionRepository {
    SubscriptionRepository() {
        try (Connection connection = DatabaseSupport.open("subscription");
             Statement statement = connection.createStatement()) {
            statement.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS plans (
                        code VARCHAR(32) PRIMARY KEY,
                        price NUMERIC(10,2) NOT NULL,
                        period_days INTEGER NOT NULL,
                        max_quality VARCHAR(16) NOT NULL,
                        active BOOLEAN NOT NULL
                    )
                    """);
            statement.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS subscriptions (
                        id UUID PRIMARY KEY,
                        user_id UUID NOT NULL,
                        plan_code VARCHAR(32) NOT NULL,
                        price NUMERIC(10,2) NOT NULL,
                        period_days INTEGER NOT NULL,
                        max_quality VARCHAR(16) NOT NULL,
                        status VARCHAR(20) NOT NULL,
                        starts_at TIMESTAMP NOT NULL,
                        ends_at TIMESTAMP NOT NULL,
                        auto_renew BOOLEAN NOT NULL
                    )
                    """);
            statement.executeUpdate("""
                    MERGE INTO plans KEY(code) VALUES
                    ('BASIC', 14.90, 30, 'HD', TRUE),
                    ('PREMIUM', 29.90, 30, 'UHD', TRUE)
                    """);
            statement.executeUpdate("""
                    MERGE INTO subscriptions KEY(id) VALUES
                    ('33333333-3333-3333-3333-333333333331',
                     '00000000-0000-0000-0000-000000000001', 'PREMIUM', 29.90, 30, 'UHD',
                     'ACTIVE', '2026-10-01 12:00:00', '2099-12-31 23:59:59', TRUE)
                    """);
        } catch (SQLException exception) {
            throw new IllegalStateException("Не удалось инициализировать базу Subscription", exception);
        }
    }

    Optional<SubscriptionView> findCurrent(UUID userId) {
        try (Connection connection = DatabaseSupport.open("subscription");
             PreparedStatement statement = connection.prepareStatement("""
                     SELECT * FROM subscriptions WHERE user_id = ?
                     ORDER BY ends_at DESC LIMIT 1
                     """)) {
            statement.setObject(1, userId);
            try (ResultSet row = statement.executeQuery()) {
                if (!row.next()) {
                    return Optional.empty();
                }
                return Optional.of(new SubscriptionView(
                        row.getObject("id", UUID.class), row.getString("plan_code"), row.getBigDecimal("price"),
                        row.getInt("period_days"), row.getString("max_quality"), row.getString("status"),
                        row.getTimestamp("starts_at").toLocalDateTime(),
                        row.getTimestamp("ends_at").toLocalDateTime(), row.getBoolean("auto_renew")
                ));
            }
        } catch (SQLException exception) {
            throw new IllegalStateException("Ошибка чтения Subscription", exception);
        }
    }

    Optional<Plan> findPlan(String code) {
        try (Connection connection = DatabaseSupport.open("subscription");
             PreparedStatement statement = connection.prepareStatement("SELECT * FROM plans WHERE code = ? AND active = TRUE")) {
            statement.setString(1, code);
            try (ResultSet row = statement.executeQuery()) {
                return row.next() ? Optional.of(new Plan(row.getString("code"), row.getBigDecimal("price"),
                        row.getInt("period_days"), row.getString("max_quality"))) : Optional.empty();
            }
        } catch (SQLException exception) {
            throw new IllegalStateException("Ошибка чтения тарифа Subscription", exception);
        }
    }

    SubscriptionView create(UUID userId, Plan plan, boolean autoRenew) {
        UUID id = UUID.randomUUID();
        LocalDateTime startsAt = LocalDateTime.now();
        LocalDateTime endsAt = startsAt.plusDays(plan.periodDays());
        try (Connection connection = DatabaseSupport.open("subscription");
             PreparedStatement statement = connection.prepareStatement("""
                     INSERT INTO subscriptions(id, user_id, plan_code, price, period_days, max_quality,
                                               status, starts_at, ends_at, auto_renew)
                     VALUES (?, ?, ?, ?, ?, ?, 'ACTIVE', ?, ?, ?)
                     """)) {
            statement.setObject(1, id);
            statement.setObject(2, userId);
            statement.setString(3, plan.code());
            statement.setBigDecimal(4, plan.price());
            statement.setInt(5, plan.periodDays());
            statement.setString(6, plan.maxQuality());
            statement.setObject(7, startsAt);
            statement.setObject(8, endsAt);
            statement.setBoolean(9, autoRenew);
            statement.executeUpdate();
            return findCurrent(userId).orElseThrow();
        } catch (SQLException exception) {
            throw new IllegalStateException("Ошибка создания Subscription", exception);
        }
    }

    SubscriptionView cancel(UUID userId, UUID subscriptionId) {
        try (Connection connection = DatabaseSupport.open("subscription");
             PreparedStatement statement = connection.prepareStatement("""
                     UPDATE subscriptions SET status = 'CANCELLED', auto_renew = FALSE, ends_at = CURRENT_TIMESTAMP
                     WHERE id = ? AND user_id = ? AND status = 'ACTIVE'
                     """)) {
            statement.setObject(1, subscriptionId);
            statement.setObject(2, userId);
            if (statement.executeUpdate() == 0) {
                throw new IllegalStateException("Активная подписка для отмены не найдена");
            }
            return findCurrent(userId).orElseThrow();
        } catch (SQLException exception) {
            throw new IllegalStateException("Ошибка отмены Subscription", exception);
        }
    }

    record Plan(String code, BigDecimal price, int periodDays, String maxQuality) {
    }
}
