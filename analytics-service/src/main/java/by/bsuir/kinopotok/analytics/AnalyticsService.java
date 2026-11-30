package by.bsuir.kinopotok.analytics;

import by.bsuir.kinopotok.contracts.model.AnalyticsDashboardView;
import org.springframework.stereotype.Service;

import java.time.LocalDate;

@Service
public class AnalyticsService {
    private final AnalyticsRepository repository;

    public AnalyticsService(AnalyticsRepository repository) {
        this.repository = repository;
    }

    public AnalyticsDashboardView getDashboard(LocalDate from, LocalDate to) {
        LocalDate actualTo = to == null ? LocalDate.now() : to;
        LocalDate actualFrom = from == null ? actualTo.minusDays(30) : from;
        if (actualFrom.isAfter(actualTo)) {
            throw new IllegalArgumentException("Дата начала периода должна быть не позже даты окончания");
        }
        return repository.getDashboard(actualFrom, actualTo);
    }
}
