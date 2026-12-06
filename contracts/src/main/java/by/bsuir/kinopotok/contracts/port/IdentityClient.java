package by.bsuir.kinopotok.contracts.port;

import by.bsuir.kinopotok.contracts.model.UserView;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public interface IdentityClient {
    UserView getUser(UUID userId);
    UserView createUser(UUID id, String email, String displayName, LocalDate birthDate, List<String> roles, UUID requestId);
    List<UserView> listNotificationRecipients(String role);
    List<UserView> listUsers(String search, String status, String role, int limit, int offset);
    UserView assignRole(UUID userId, String role, boolean enabled, UUID requestId);
    UserView changeStatus(UUID userId, String status, UUID requestId);
    UserView updateEmployeeProfile(UUID userId, String position, String department, UUID requestId);
}
