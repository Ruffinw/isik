package by.bsuir.kinopotok.contracts.model;

public record WatchAccessView(boolean allowed, String reason,
                              ContentView content, EntitlementView entitlement) {
}
