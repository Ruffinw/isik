package by.bsuir.kinopotok.identity;

import by.bsuir.kinopotok.contracts.NotFoundException;
import by.bsuir.kinopotok.contracts.model.UserView;
import org.springframework.stereotype.Service;

import java.util.UUID;

@Service
public class IdentityService {
    public static final UUID DEMO_USER_ID = IdentityRepository.DEMO_USER_ID;

    private final IdentityRepository repository;

    public IdentityService(IdentityRepository repository) {
        this.repository = repository;
    }

    public UserView getCurrentUser() {
        return getUser(DEMO_USER_ID);
    }

    public UserView getUser(UUID userId) {
        return repository.findById(userId)
                .orElseThrow(() -> new NotFoundException("Пользователь не найден: " + userId));
    }

    public UserView createUser(UUID userId, String email, String displayName, java.util.List<String> roles) {
        return repository.create(userId, email, displayName, roles);
    }
}
