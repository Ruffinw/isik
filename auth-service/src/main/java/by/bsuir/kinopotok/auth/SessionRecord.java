package by.bsuir.kinopotok.auth;

import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

public record SessionRecord(
        String sessionId,
        UUID userId,
        String email,
        String displayName,
        List<String> roles,
        Instant expiresAt
) {
    public String encode() {
        return String.join("|", sessionId, userId.toString(), email,
                displayName.replace("|", " "), String.join(",", roles), expiresAt.toString());
    }

    public static SessionRecord decode(String value) {
        String[] parts = value.split("\\|", -1);
        return new SessionRecord(parts[0], UUID.fromString(parts[1]), parts[2], parts[3],
                parts[4].isBlank() ? List.of() : Arrays.asList(parts[4].split(",")), Instant.parse(parts[5]));
    }
}
