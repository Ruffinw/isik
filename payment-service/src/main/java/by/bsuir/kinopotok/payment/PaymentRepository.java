package by.bsuir.kinopotok.payment;

import by.bsuir.kinopotok.contracts.DatabaseSupport;
import by.bsuir.kinopotok.contracts.model.PaymentView;
import org.springframework.stereotype.Repository;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Optional;
import java.util.UUID;

@Repository
class PaymentRepository {
    PaymentRepository() {
        try (Connection connection = DatabaseSupport.open("payment");
             Statement statement = connection.createStatement()) {
            statement.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS payments (
                        id UUID PRIMARY KEY,
                        user_id UUID NOT NULL,
                        subscription_id UUID NOT NULL,
                        amount NUMERIC(10,2) NOT NULL,
                        currency CHAR(3) NOT NULL,
                        status VARCHAR(20) NOT NULL,
                        method VARCHAR(20) NOT NULL,
                        paid_at TIMESTAMP
                    )
                    """);
            statement.executeUpdate("""
                    MERGE INTO payments KEY(id) VALUES
                    ('66666666-6666-6666-6666-666666666661',
                     '00000000-0000-0000-0000-000000000001',
                     '33333333-3333-3333-3333-333333333331', 29.90, 'BYN',
                     'COMPLETED', 'CARD', '2026-10-01 12:00:00')
                    """);
        } catch (SQLException exception) {
            throw new IllegalStateException("Не удалось инициализировать базу Payment", exception);
        }
    }

    Optional<PaymentView> findById(UUID id) {
        try (Connection connection = DatabaseSupport.open("payment");
             PreparedStatement statement = connection.prepareStatement("SELECT * FROM payments WHERE id = ?")) {
            statement.setObject(1, id);
            try (ResultSet row = statement.executeQuery()) {
                if (!row.next()) {
                    return Optional.empty();
                }
                return Optional.of(new PaymentView(
                        row.getObject("id", UUID.class), row.getObject("subscription_id", UUID.class),
                        row.getBigDecimal("amount"), row.getString("currency"), row.getString("status"),
                        row.getString("method"),
                        row.getTimestamp("paid_at") == null ? null : row.getTimestamp("paid_at").toLocalDateTime()
                ));
            }
        } catch (SQLException exception) {
            throw new IllegalStateException("Ошибка чтения Payment", exception);
        }
    }
}
