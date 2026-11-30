package by.bsuir.kinopotok.contracts.model;

import java.util.List;
import java.util.UUID;

public record UserView(
        UUID id,
        String email,
        String displayName,
        String status,
        List<String> roles,
        String language,
        String preferredQuality
) {
}
