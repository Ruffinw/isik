package by.bsuir.kinopotok.identity;

import by.bsuir.kinopotok.contracts.NotFoundException;
import by.bsuir.kinopotok.contracts.model.UserView;
import org.springframework.stereotype.Service;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@Service
public class IdentityService {
    private final IdentityRepository repository;
    public IdentityService(IdentityRepository repository) { this.repository = repository; }
    public UserView getUser(UUID id) { return repository.findById(id).orElseThrow(() -> new NotFoundException("Пользователь не найден: " + id)); }
    public UserView createUser(UUID id, String email, String name, LocalDate birthDate, List<String> roles, UUID requestId) {
        return repository.create(id, email, name, birthDate, roles, requestId);
    }
    public List<UserView> recipients(String role) { return repository.findActiveByRole(role); }
    public List<UserView> list(String search, String status, String role, int limit, int offset) {
        return repository.list(search, status, role, limit, offset);
    }
    public UserView assignRole(UUID id, String role, boolean enabled, UUID requestId) { getUser(id); return repository.assignRole(id, role, enabled, requestId); }
    public UserView changeStatus(UUID id, String status, UUID requestId) {
        if (!List.of("ACTIVE", "BLOCKED").contains(status)) throw new IllegalArgumentException("Недопустимый статус");
        return repository.changeStatus(id, status, requestId);
    }
    public UserView updateEmployeeProfile(UUID id, String position, String department, UUID requestId) {
        if (position == null || position.isBlank() || department == null || department.isBlank()) {
            throw new IllegalArgumentException("Должность и подразделение обязательны");
        }
        return repository.updateEmployeeProfile(id, position, department, requestId);
    }
}
