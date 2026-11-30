package by.bsuir.kinopotok.contracts.model;

import java.time.LocalDateTime;
import java.util.UUID;

public record ViewingView(
        UUID id,
        ContentView content,
        int progressSec,
        boolean completed,
        String device,
        LocalDateTime startedAt
) {
}
