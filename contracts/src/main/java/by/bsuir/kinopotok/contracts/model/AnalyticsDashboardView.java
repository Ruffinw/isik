package by.bsuir.kinopotok.contracts.model;

import java.math.BigDecimal;
import java.util.List;

public record AnalyticsDashboardView(
        long viewsCount,
        int uniqueViewers,
        int newSubs,
        int cancelledSubs,
        BigDecimal revenue,
        double conversionRate,
        List<ContentStatView> topContent
) {
}
