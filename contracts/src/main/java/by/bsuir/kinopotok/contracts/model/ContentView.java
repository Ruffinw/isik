package by.bsuir.kinopotok.contracts.model;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

public record ContentView(
        UUID id,
        String title,
        String type,
        String description,
        int year,
        int durationMin,
        String ageRating,
        String status,
        double avgRating,
        int popularity,
        LocalDateTime publishedAt,
        List<CategoryView> categories,
        LocalDateTime updatedAt
) {
}
