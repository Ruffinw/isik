package by.bsuir.kinopotok.contracts.port;

import by.bsuir.kinopotok.contracts.model.AnalyticsDashboardView;
import java.time.LocalDate;

public interface AnalyticsClient { AnalyticsDashboardView getDashboard(LocalDate from, LocalDate to); }
