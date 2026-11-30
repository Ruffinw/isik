package by.bsuir.kinopotok.gateway;

import by.bsuir.kinopotok.analytics.AnalyticsService;
import by.bsuir.kinopotok.contracts.model.AnalyticsDashboardView;
import by.bsuir.kinopotok.contracts.model.CatalogSummaryView;
import by.bsuir.kinopotok.contracts.model.ContentFilter;
import by.bsuir.kinopotok.contracts.model.ContentSort;
import by.bsuir.kinopotok.contracts.model.ContentView;
import by.bsuir.kinopotok.contracts.model.NotificationView;
import by.bsuir.kinopotok.contracts.model.NotificationSummaryView;
import by.bsuir.kinopotok.contracts.model.RecommendationItemView;
import by.bsuir.kinopotok.contracts.model.SubscriptionView;
import by.bsuir.kinopotok.contracts.model.UserView;
import by.bsuir.kinopotok.contracts.model.ViewingView;
import by.bsuir.kinopotok.identity.IdentityService;
import by.bsuir.kinopotok.notification.NotificationService;
import by.bsuir.kinopotok.playback.PlaybackService;
import by.bsuir.kinopotok.recommendation.RecommendationService;
import by.bsuir.kinopotok.contracts.port.CatalogClient;
import by.bsuir.kinopotok.contracts.port.SubscriptionClient;
import by.bsuir.kinopotok.security.AuthenticationFacade;
import org.springframework.graphql.data.method.annotation.Argument;
import org.springframework.graphql.data.method.annotation.QueryMapping;
import org.springframework.stereotype.Controller;
import org.springframework.security.access.prepost.PreAuthorize;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@Controller
public class QueryController {
    private final IdentityService identityService;
    private final CatalogClient catalogClient;
    private final SubscriptionClient subscriptionClient;
    private final PlaybackService playbackService;
    private final RecommendationService recommendationService;
    private final NotificationService notificationService;
    private final AnalyticsService analyticsService;
    private final AuthenticationFacade authentication;

    public QueryController(IdentityService identityService,
                           CatalogClient catalogClient,
                           SubscriptionClient subscriptionClient,
                           PlaybackService playbackService,
                           RecommendationService recommendationService,
                           NotificationService notificationService,
                           AnalyticsService analyticsService,
                           AuthenticationFacade authentication) {
        this.identityService = identityService;
        this.catalogClient = catalogClient;
        this.subscriptionClient = subscriptionClient;
        this.playbackService = playbackService;
        this.recommendationService = recommendationService;
        this.notificationService = notificationService;
        this.analyticsService = analyticsService;
        this.authentication = authentication;
    }

    @QueryMapping
    @PreAuthorize("isAuthenticated()")
    public UserView me() {
        return identityService.getUser(authentication.currentUserId());
    }

    @QueryMapping
    @PreAuthorize("isAuthenticated()")
    public ContentView content(@Argument("id") UUID id) {
        return catalogClient.getContent(id);
    }

    @QueryMapping
    @PreAuthorize("isAuthenticated()")
    public List<ContentView> contentList(@Argument("filter") ContentFilterInput filter,
                                         @Argument("sort") ContentSortInput sort,
                                         @Argument("limit") Integer limit,
                                         @Argument("offset") Integer offset) {
        ContentFilter serviceFilter = filter == null ? null
                : new ContentFilter(filter.categorySlug(), filter.minRating(),
                filter.yearFrom(), filter.yearTo());
        ContentSort serviceSort = sort == null ? null
                : new ContentSort(sort.field(), sort.direction());
        return catalogClient.listContent(serviceFilter, serviceSort,
                limit == null ? 20 : limit, offset == null ? 0 : offset);
    }

    @QueryMapping
    @PreAuthorize("isAuthenticated()")
    public CatalogSummaryView catalogSummary(@Argument("filter") ContentFilterInput filter) {
        return catalogClient.getSummary(filter == null ? null
                : new ContentFilter(filter.categorySlug(), filter.minRating(), filter.yearFrom(), filter.yearTo()));
    }

    @QueryMapping
    @PreAuthorize("isAuthenticated()")
    public SubscriptionView mySubscription() {
        return subscriptionClient.getCurrent(authentication.currentUserId());
    }

    @QueryMapping
    @PreAuthorize("isAuthenticated()")
    public List<ViewingView> myViewingHistory(@Argument("limit") Integer limit) {
        return playbackService.getHistory(authentication.currentUserId(), limit == null ? 20 : limit);
    }

    @QueryMapping
    @PreAuthorize("isAuthenticated()")
    public List<RecommendationItemView> recommendations(@Argument("limit") Integer limit) {
        return recommendationService.getRecommendations(authentication.currentUserId(),
                limit == null ? 10 : limit);
    }

    @QueryMapping
    @PreAuthorize("isAuthenticated()")
    public List<NotificationView> myNotifications(@Argument("unreadOnly") Boolean unreadOnly) {
        return notificationService.getNotifications(authentication.currentUserId(),
                Boolean.TRUE.equals(unreadOnly));
    }

    @QueryMapping
    @PreAuthorize("isAuthenticated()")
    public NotificationSummaryView notificationSummary() {
        return notificationService.getSummary(authentication.currentUserId());
    }

    @QueryMapping
    @PreAuthorize("hasRole('ADMIN')")
    public AnalyticsDashboardView analyticsDashboard(@Argument("from") String from, @Argument("to") String to) {
        return analyticsService.getDashboard(parseDate(from), parseDate(to));
    }

    @QueryMapping
    @PreAuthorize("isAuthenticated()")
    public PlaybackService.WatchAccess watchAccess(@Argument("contentId") UUID contentId) {
        return playbackService.checkWatchAccess(authentication.currentUserId(), contentId);
    }

    private LocalDate parseDate(String value) {
        return value == null || value.isBlank() ? null : LocalDate.parse(value);
    }

    public record ContentFilterInput(String categorySlug, Double minRating,
                                     Integer yearFrom, Integer yearTo) {
    }

    public record ContentSortInput(String field, String direction) {
    }
}
