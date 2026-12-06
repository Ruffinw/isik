package by.bsuir.kinopotok.contracts.model;

import java.util.UUID;

public record ContentStatView(UUID contentId, long viewsCount, double avgRating, int ratingsCount) {
}
