package by.bsuir.kinopotok.contracts.model;

import java.util.List;
import java.util.UUID;

public record PrincipalView(UUID id, String email, String displayName,
                            List<String> roles, String sessionId) {
}
