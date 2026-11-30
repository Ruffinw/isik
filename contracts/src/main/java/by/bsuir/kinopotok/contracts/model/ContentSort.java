package by.bsuir.kinopotok.contracts.model;

public record ContentSort(String field, String direction) {
    public static ContentSort defaults() {
        return new ContentSort("POPULARITY", "DESC");
    }
}
