package by.bsuir.kinopotok.gateway;

import by.bsuir.kinopotok.contracts.model.AnalyticsDashboardView;
import by.bsuir.kinopotok.contracts.model.CatalogSummaryView;
import by.bsuir.kinopotok.contracts.model.CategoryView;
import by.bsuir.kinopotok.contracts.model.ContentFilter;
import by.bsuir.kinopotok.contracts.model.ContentSort;
import by.bsuir.kinopotok.contracts.model.ContentView;
import by.bsuir.kinopotok.contracts.model.NotificationSummaryView;
import by.bsuir.kinopotok.contracts.model.NotificationView;
import by.bsuir.kinopotok.contracts.model.PaymentView;
import by.bsuir.kinopotok.contracts.model.PlanView;
import by.bsuir.kinopotok.contracts.model.RecommendationItemView;
import by.bsuir.kinopotok.contracts.model.SubscriptionView;
import by.bsuir.kinopotok.contracts.model.UserView;
import by.bsuir.kinopotok.contracts.model.ViewingView;
import by.bsuir.kinopotok.contracts.model.WatchAccessView;
import by.bsuir.kinopotok.contracts.port.AnalyticsClient;
import by.bsuir.kinopotok.contracts.port.CatalogClient;
import by.bsuir.kinopotok.contracts.port.IdentityClient;
import by.bsuir.kinopotok.contracts.port.NotificationClient;
import by.bsuir.kinopotok.contracts.port.PaymentClient;
import by.bsuir.kinopotok.contracts.port.PlaybackClient;
import by.bsuir.kinopotok.contracts.port.RecommendationClient;
import by.bsuir.kinopotok.contracts.port.SubscriptionClient;
import by.bsuir.kinopotok.security.AuthenticationFacade;
import org.springframework.graphql.data.method.annotation.Argument;
import org.springframework.graphql.data.method.annotation.QueryMapping;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@Controller
public class QueryController {
    private final IdentityClient identity;
    private final CatalogClient catalog;
    private final SubscriptionClient subscriptions;
    private final PlaybackClient playback;
    private final RecommendationClient recommendations;
    private final NotificationClient notifications;
    private final PaymentClient payments;
    private final AnalyticsClient analytics;
    private final AuthenticationFacade authentication;

    public QueryController(IdentityClient identity, CatalogClient catalog, SubscriptionClient subscriptions,
                           PlaybackClient playback, RecommendationClient recommendations,
                           NotificationClient notifications, PaymentClient payments, AnalyticsClient analytics,
                           AuthenticationFacade authentication) {
        this.identity = identity;
        this.catalog = catalog;
        this.subscriptions = subscriptions;
        this.playback = playback;
        this.recommendations = recommendations;
        this.notifications = notifications;
        this.payments = payments;
        this.analytics = analytics;
        this.authentication = authentication;
    }

    @QueryMapping @PreAuthorize("isAuthenticated()") public UserView me() { return identity.getUser(authentication.currentUserId()); }
    @QueryMapping @PreAuthorize("isAuthenticated()") public ContentView content(@Argument UUID id) { return catalog.getContent(id); }
    @QueryMapping @PreAuthorize("isAuthenticated()") public List<CategoryView> categories() { return catalog.listCategories(); }
    @QueryMapping @PreAuthorize("isAuthenticated()") public List<PlanView> plans() { return subscriptions.listPlans(); }
    @QueryMapping @PreAuthorize("isAuthenticated()") public SubscriptionView mySubscription() { return subscriptions.getCurrent(authentication.currentUserId()); }
    @QueryMapping @PreAuthorize("hasRole('ADMIN')") public SubscriptionView adminSubscription(@Argument UUID userId) { return subscriptions.getCurrent(userId); }
    @QueryMapping @PreAuthorize("isAuthenticated()") public PaymentView payment(@Argument UUID id) { return payments.getPayment(id); }
    @QueryMapping @PreAuthorize("isAuthenticated()") public List<PaymentView> myPayments(@Argument Integer limit) { return payments.listPayments(authentication.currentUserId(), limit == null ? 20 : limit); }
    @QueryMapping @PreAuthorize("hasRole('ADMIN')") public List<UserView> adminUsers(@Argument String search, @Argument String status,
            @Argument String role, @Argument Integer limit, @Argument Integer offset) {
        return identity.listUsers(search, status, role, limit == null ? 20 : limit, offset == null ? 0 : offset);
    }

    @QueryMapping @PreAuthorize("isAuthenticated()")
    public List<ContentView> contentList(@Argument ContentFilterInput filter, @Argument ContentSortInput sort,
                                         @Argument Integer limit, @Argument Integer offset) {
        return catalog.listContent(filter == null ? null : new ContentFilter(filter.categorySlug(), filter.minRating(),
                        filter.yearFrom(), filter.yearTo(), filter.availableOnly()),
                sort == null ? null : new ContentSort(sort.field(), sort.direction()),
                limit == null ? 20 : limit, offset == null ? 0 : offset);
    }

    @QueryMapping @PreAuthorize("isAuthenticated()")
    public CatalogSummaryView catalogSummary(@Argument ContentFilterInput filter) {
        return catalog.getSummary(filter == null ? null : new ContentFilter(filter.categorySlug(), filter.minRating(),
                filter.yearFrom(), filter.yearTo(), filter.availableOnly()));
    }

    @QueryMapping @PreAuthorize("isAuthenticated()")
    public List<ViewingView> myViewingHistory(@Argument Integer limit) {
        return playback.getHistory(authentication.currentUserId(), limit == null ? 20 : limit);
    }

    @QueryMapping @PreAuthorize("isAuthenticated()")
    public List<RecommendationItemView> recommendations(@Argument Integer limit) {
        return recommendations.getRecommendations(authentication.currentUserId(), limit == null ? 10 : limit);
    }

    @QueryMapping @PreAuthorize("isAuthenticated()")
    public List<NotificationView> myNotifications(@Argument Boolean unreadOnly) {
        return notifications.getNotifications(authentication.currentUserId(), Boolean.TRUE.equals(unreadOnly));
    }

    @QueryMapping @PreAuthorize("isAuthenticated()")
    public NotificationSummaryView notificationSummary() { return notifications.getSummary(authentication.currentUserId()); }

    @QueryMapping @PreAuthorize("hasRole('ADMIN')")
    public AnalyticsDashboardView analyticsDashboard(@Argument String from, @Argument String to) {
        return analytics.getDashboard(date(from), date(to));
    }

    @QueryMapping @PreAuthorize("isAuthenticated()")
    public WatchAccessView watchAccess(@Argument UUID contentId) {
        return playback.checkWatchAccess(authentication.currentUserId(), contentId);
    }

    private LocalDate date(String value) { return value == null || value.isBlank() ? null : LocalDate.parse(value); }

    public record ContentFilterInput(String categorySlug, Double minRating, Integer yearFrom, Integer yearTo,
                                     Boolean availableOnly) {}
    public record ContentSortInput(String field, String direction) {}
}
