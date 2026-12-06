package by.bsuir.kinopotok.gateway;

import by.bsuir.kinopotok.contracts.model.AuthResultView;
import by.bsuir.kinopotok.contracts.model.CategoryView;
import by.bsuir.kinopotok.contracts.model.ContentUpsert;
import by.bsuir.kinopotok.contracts.model.ContentView;
import by.bsuir.kinopotok.contracts.model.NotificationView;
import by.bsuir.kinopotok.contracts.model.PrincipalView;
import by.bsuir.kinopotok.contracts.model.SubscriptionView;
import by.bsuir.kinopotok.contracts.model.UserView;
import by.bsuir.kinopotok.contracts.model.ViewingView;
import by.bsuir.kinopotok.contracts.port.AuthClient;
import by.bsuir.kinopotok.contracts.port.CatalogClient;
import by.bsuir.kinopotok.contracts.port.IdentityClient;
import by.bsuir.kinopotok.contracts.port.NotificationClient;
import by.bsuir.kinopotok.contracts.port.PlaybackClient;
import by.bsuir.kinopotok.contracts.port.SubscriptionClient;
import by.bsuir.kinopotok.security.AuthenticationFacade;
import org.springframework.graphql.data.method.annotation.Argument;
import org.springframework.graphql.data.method.annotation.MutationMapping;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Controller;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@Controller
public class MutationController {
    private final AuthClient auth;
    private final AuthenticationFacade authentication;
    private final CatalogClient catalog;
    private final SubscriptionClient subscriptions;
    private final PlaybackClient playback;
    private final NotificationClient notifications;
    private final IdentityClient identity;

    public MutationController(AuthClient auth, AuthenticationFacade authentication, CatalogClient catalog,
                              SubscriptionClient subscriptions, PlaybackClient playback,
                              NotificationClient notifications, IdentityClient identity) {
        this.auth = auth;
        this.authentication = authentication;
        this.catalog = catalog;
        this.subscriptions = subscriptions;
        this.playback = playback;
        this.notifications = notifications;
        this.identity = identity;
    }

    @MutationMapping public AuthResultView register(@Argument RegisterInput input) {
        return auth.register(input.email(), input.displayName(), LocalDate.parse(input.birthDate()),
                input.password(), input.requestId());
    }
    @MutationMapping public AuthResultView login(@Argument LoginInput input) { return auth.login(input.email(), input.password()); }

    @MutationMapping @PreAuthorize("isAuthenticated()")
    public boolean logout() {
        PrincipalView principal = authentication.current();
        if (principal.sessionId() != null) auth.logout(principal.sessionId());
        authentication.clear();
        SecurityContextHolder.clearContext();
        return true;
    }

    @MutationMapping @PreAuthorize("hasAnyRole('EMPLOYEE','ADMIN')")
    public ContentView publishContent(@Argument UUID id, @Argument UUID requestId) { return catalog.publishContent(id, requestId); }

    @MutationMapping @PreAuthorize("hasAnyRole('EMPLOYEE','ADMIN')")
    public ContentView upsertContent(@Argument ContentUpsertInput input, @Argument UUID requestId) {
        return catalog.upsertContent(new ContentUpsert(input.id(), input.title(), input.type(), input.description(),
                input.year(), input.durationMin(), input.ageRating(), input.status(), input.categoryIds()), requestId);
    }

    @MutationMapping @PreAuthorize("hasAnyRole('EMPLOYEE','ADMIN')")
    public CategoryView manageCategory(@Argument CategoryInput input, @Argument UUID requestId) {
        return catalog.manageCategory(input.id(), input.name(), input.slug(), input.delete(), requestId);
    }

    @MutationMapping @PreAuthorize("hasAnyRole('CLIENT','ADMIN')")
    public ContentView rateContent(@Argument UUID contentId, @Argument int score, @Argument UUID requestId) {
        return catalog.rateContent(authentication.currentUserId(), contentId, score, requestId);
    }

    @MutationMapping @PreAuthorize("hasAnyRole('CLIENT','ADMIN')")
    public SubscriptionView startSubscription(@Argument String planCode, @Argument Boolean autoRenew,
                                               @Argument String paymentMethod, @Argument UUID requestId) {
        return subscriptions.startSubscription(authentication.currentUserId(), planCode, autoRenew == null || autoRenew,
                paymentMethod, requestId);
    }

    @MutationMapping @PreAuthorize("hasAnyRole('CLIENT','ADMIN')")
    public SubscriptionView renewSubscription(@Argument String paymentMethod, @Argument UUID requestId) {
        return subscriptions.renewSubscription(authentication.currentUserId(), paymentMethod, requestId);
    }

    @MutationMapping @PreAuthorize("hasAnyRole('CLIENT','ADMIN')")
    public SubscriptionView cancelSubscription(@Argument UUID requestId) {
        return subscriptions.cancelSubscription(authentication.currentUserId(), requestId);
    }

    @MutationMapping @PreAuthorize("hasRole('ADMIN')")
    public SubscriptionView adminStartSubscription(@Argument UUID userId, @Argument String planCode,
                                                    @Argument Boolean autoRenew, @Argument String paymentMethod,
                                                    @Argument UUID requestId) {
        return subscriptions.startSubscription(userId, planCode, autoRenew == null || autoRenew, paymentMethod, requestId);
    }

    @MutationMapping @PreAuthorize("hasRole('ADMIN')")
    public SubscriptionView adminRenewSubscription(@Argument UUID userId, @Argument String paymentMethod,
                                                    @Argument UUID requestId) {
        return subscriptions.renewSubscription(userId, paymentMethod, requestId);
    }

    @MutationMapping @PreAuthorize("hasRole('ADMIN')")
    public SubscriptionView adminCancelSubscription(@Argument UUID userId, @Argument UUID requestId) {
        return subscriptions.cancelSubscription(userId, requestId);
    }

    @MutationMapping @PreAuthorize("hasAnyRole('CLIENT','ADMIN')")
    public ViewingView startWatching(@Argument StartWatchingInput input, @Argument UUID requestId) {
        return playback.startWatching(authentication.currentUserId(), input.contentId(), input.device(), requestId);
    }

    @MutationMapping @PreAuthorize("hasAnyRole('CLIENT','ADMIN')")
    public ViewingView updateProgress(@Argument UpdateProgressInput input, @Argument UUID requestId) {
        return playback.updateProgress(authentication.currentUserId(), input.viewingId(), input.progressSec(), requestId);
    }

    @MutationMapping @PreAuthorize("hasAnyRole('CLIENT','ADMIN')")
    public ViewingView recordViewing(@Argument ViewingProgressInput input, @Argument UUID requestId) {
        return playback.recordProgress(authentication.currentUserId(), input.contentId(), input.progressSec(),
                input.device(), requestId);
    }

    @MutationMapping @PreAuthorize("hasAnyRole('CLIENT','ADMIN')")
    public NotificationView markNotificationRead(@Argument UUID id, @Argument UUID requestId) {
        return notifications.markRead(authentication.currentUserId(), id, requestId);
    }

    @MutationMapping @PreAuthorize("hasRole('ADMIN')")
    public UserView assignRole(@Argument UUID userId, @Argument String role, @Argument boolean enabled,
                               @Argument UUID requestId) {
        return identity.assignRole(userId, role, enabled, requestId);
    }

    @MutationMapping @PreAuthorize("hasRole('ADMIN')")
    public UserView changeUserStatus(@Argument UUID userId, @Argument String status, @Argument UUID requestId) {
        return identity.changeStatus(userId, status, requestId);
    }

    @MutationMapping @PreAuthorize("hasRole('ADMIN')")
    public UserView updateEmployeeProfile(@Argument UUID userId, @Argument String position,
                                          @Argument String department, @Argument UUID requestId) {
        return identity.updateEmployeeProfile(userId, position, department, requestId);
    }

    public record RegisterInput(String email, String displayName, String birthDate, String password, UUID requestId) {}
    public record LoginInput(String email, String password) {}
    public record ViewingProgressInput(UUID contentId, int progressSec, String device) {}
    public record StartWatchingInput(UUID contentId, String device) {}
    public record UpdateProgressInput(UUID viewingId, int progressSec) {}
    public record ContentUpsertInput(UUID id, String title, String type, String description, int year,
                                     int durationMin, String ageRating, String status, List<UUID> categoryIds) {}
    public record CategoryInput(UUID id, String name, String slug, boolean delete) {}
}
