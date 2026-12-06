package by.bsuir.kinopotok.contracts.model;

import java.util.List;
import java.util.UUID;

public record ContentUpsert(UUID id, String title, String type, String description,
                            int year, int durationMin, String ageRating, String status,
                            List<UUID> categoryIds) {
}
