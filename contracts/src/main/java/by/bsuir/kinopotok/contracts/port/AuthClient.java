package by.bsuir.kinopotok.contracts.port;

import by.bsuir.kinopotok.contracts.model.AuthResultView;
import by.bsuir.kinopotok.contracts.model.PrincipalView;

import java.time.LocalDate;
import java.util.UUID;

public interface AuthClient {
    AuthResultView register(String email, String displayName, LocalDate birthDate, String password, UUID requestId);
    AuthResultView login(String email, String password);
    PrincipalView validate(String token);
    void logout(String sessionId);
}
