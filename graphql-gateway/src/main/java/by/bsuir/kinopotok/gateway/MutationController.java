package by.bsuir.kinopotok.gateway;

import by.bsuir.kinopotok.auth.AuthResult;
import by.bsuir.kinopotok.auth.AuthService;
import by.bsuir.kinopotok.auth.AuthenticatedUser;
import by.bsuir.kinopotok.contracts.model.ContentView;
import by.bsuir.kinopotok.contracts.model.NotificationView;
import by.bsuir.kinopotok.contracts.model.SubscriptionView;
import by.bsuir.kinopotok.contracts.model.ViewingView;
import by.bsuir.kinopotok.contracts.port.CatalogClient;
import by.bsuir.kinopotok.contracts.port.SubscriptionClient;
import by.bsuir.kinopotok.notification.NotificationService;
import by.bsuir.kinopotok.playback.PlaybackService;
import by.bsuir.kinopotok.security.AuthenticationFacade;
import org.springframework.graphql.data.method.annotation.Argument;
import org.springframework.graphql.data.method.annotation.MutationMapping;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;

import java.util.UUID;

@Controller
public class MutationController {
    private final AuthService authService;
    private final AuthenticationFacade authentication;
    private final CatalogClient catalogClient;
    private final SubscriptionClient subscriptionClient;
    private final PlaybackService playbackService;
    private final NotificationService notificationService;

    public MutationController(AuthService authService, AuthenticationFacade authentication,
                              CatalogClient catalogClient, SubscriptionClient subscriptionClient,
                              PlaybackService playbackService, NotificationService notificationService) {
        this.authService = authService;
        this.authentication = authentication;
        this.catalogClient = catalogClient;
        this.subscriptionClient = subscriptionClient;
        this.playbackService = playbackService;
        this.notificationService = notificationService;
    }

    @MutationMapping
    public AuthResult register(@Argument("input") RegisterInput input) {
        return authService.register(input.email(), input.displayName(), input.password());
    }

    @MutationMapping
    public AuthResult login(@Argument("input") LoginInput input) {
        return authService.login(input.email(), input.password());
    }

    @MutationMapping
    @PreAuthorize("isAuthenticated()")
    public boolean logout() {
        AuthenticatedUser user = authentication.current();
        if (user.sessionId() != null) authService.logout(user.sessionId());
        return true;
    }

    @MutationMapping
    @PreAuthorize("hasRole('ADMIN')")
    public ContentView publishContent(@Argument("id") UUID id) {
        return catalogClient.publishContent(id);
    }

    @MutationMapping
    @PreAuthorize("hasAnyRole('CLIENT','ADMIN')")
    public ContentView rateContent(@Argument("contentId") UUID contentId, @Argument("score") int score) {
        return catalogClient.rateContent(authentication.currentUserId(), contentId, score);
    }

    @MutationMapping
    @PreAuthorize("hasAnyRole('CLIENT','ADMIN')")
    public SubscriptionView startSubscription(@Argument("planCode") String planCode,
                                              @Argument("autoRenew") Boolean autoRenew) {
        return subscriptionClient.startSubscription(authentication.currentUserId(), planCode,
                autoRenew == null || autoRenew);
    }

    @MutationMapping
    @PreAuthorize("hasAnyRole('CLIENT','ADMIN')")
    public SubscriptionView cancelSubscription() {
        return subscriptionClient.cancelSubscription(authentication.currentUserId());
    }

    @MutationMapping
    @PreAuthorize("hasAnyRole('CLIENT','ADMIN')")
    public ViewingView recordViewing(@Argument("input") ViewingProgressInput input) {
        return playbackService.recordProgress(authentication.currentUserId(), input.contentId(),
                input.progressSec(), input.device());
    }

    @MutationMapping
    @PreAuthorize("hasAnyRole('CLIENT','ADMIN')")
    public NotificationView markNotificationRead(@Argument("id") UUID id) {
        return notificationService.markRead(authentication.currentUserId(), id);
    }

    public record RegisterInput(String email, String displayName, String password) {
    }

    public record LoginInput(String email, String password) {
    }

    public record ViewingProgressInput(UUID contentId, int progressSec, String device) {
    }
}
