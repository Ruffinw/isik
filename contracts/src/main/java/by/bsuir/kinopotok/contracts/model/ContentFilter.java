package by.bsuir.kinopotok.contracts.model;

public record ContentFilter(String categorySlug, Double minRating, Integer yearFrom, Integer yearTo) {
    public static ContentFilter empty() {
        return new ContentFilter(null, null, null, null);
    }
}
