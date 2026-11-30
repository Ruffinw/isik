package by.bsuir.kinopotok.payment;

import by.bsuir.kinopotok.contracts.NotFoundException;
import by.bsuir.kinopotok.contracts.model.PaymentView;
import org.springframework.stereotype.Service;

import java.util.UUID;

@Service
public class PaymentService {
    private final PaymentRepository repository;

    public PaymentService(PaymentRepository repository) {
        this.repository = repository;
    }

    public PaymentView getPayment(UUID id) {
        return repository.findById(id)
                .orElseThrow(() -> new NotFoundException("Платёж не найден: " + id));
    }
}
