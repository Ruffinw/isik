package by.bsuir.kinopotok;

import by.bsuir.kinopotok.auth.AuthResult;
import by.bsuir.kinopotok.auth.AuthService;
import by.bsuir.kinopotok.integration.GrpcRuntime;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.graphql.tester.AutoConfigureGraphQlTester;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.graphql.test.tester.GraphQlTester;
import org.springframework.security.test.context.support.WithMockUser;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(properties = "kinopotok.grpc.port=0")
@AutoConfigureGraphQlTester
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class GraphQlApiTest {
    @Autowired
    private GraphQlTester graphQlTester;

    @Autowired
    private GrpcRuntime grpcRuntime;

    @Autowired
    private AuthService authService;

    @Test
    @Order(1)
    @WithMockUser(username = "00000000-0000-0000-0000-000000000001", roles = "CLIENT")
    void filtersSortsAndAggregatesCatalogThroughRealGrpc() {
        graphQlTester.document("""
                        query {
                          contentList(
                            filter: {categorySlug: "science-fiction", minRating: 8.5}
                            sort: {field: RATING, direction: DESC}
                          ) { title avgRating categories { slug } }
                          catalogSummary(filter: {yearFrom: 2024}) {
                            publishedCount averageRating totalPopularity
                          }
                        }
                        """)
                .execute()
                .path("contentList[0].title").entity(String.class).isEqualTo("Алгоритм сердца")
                .path("contentList").entityList(Object.class).hasSize(2)
                .path("catalogSummary.publishedCount").entity(Integer.class).isEqualTo(3);

        assertThat(grpcRuntime.port()).isPositive();
    }

    @Test
    @Order(2)
    @WithMockUser(username = "00000000-0000-0000-0000-000000000001", roles = "CLIENT")
    void assemblesUserBusinessData() {
        graphQlTester.document("""
                        query {
                          me { email roles }
                          mySubscription { planCode status }
                          myViewingHistory(limit: 1) { content { title } progressSec }
                          recommendations(limit: 2) { content { title } reason }
                          myNotifications(unreadOnly: true) { title read }
                          watchAccess(contentId: "11111111-1111-1111-1111-111111111111") {
                            allowed reason entitlement { maxQuality }
                          }
                        }
                        """)
                .execute()
                .path("me.email").entity(String.class).isEqualTo("viewer@kinopotok.by")
                .path("mySubscription.status").entity(String.class).isEqualTo("ACTIVE")
                .path("myViewingHistory[0].content.title").hasValue()
                .path("recommendations").entityList(Object.class).hasSize(2)
                .path("myNotifications").entityList(Object.class).hasSize(2)
                .path("watchAccess.allowed").entity(Boolean.class).isEqualTo(true);
    }

    @Test
    @Order(3)
    @WithMockUser(username = "00000000-0000-0000-0000-000000000001", roles = "CLIENT")
    void executesClientMutationsAndBusinessValidation() {
        graphQlTester.document("""
                        mutation {
                          rateContent(contentId: "11111111-1111-1111-1111-111111111111", score: 9) {
                            title avgRating
                          }
                          recordViewing(input: {
                            contentId: "11111111-1111-1111-1111-111111111111",
                            progressSec: 3600,
                            device: "web"
                          }) { progressSec completed device }
                          markNotificationRead(id: "77777777-7777-7777-7777-777777777772") {
                            id read
                          }
                        }
                        """)
                .execute()
                .path("rateContent.avgRating").entity(Double.class).isEqualTo(9.0)
                .path("recordViewing.progressSec").entity(Integer.class).isEqualTo(3600)
                .path("recordViewing.device").entity(String.class).isEqualTo("WEB")
                .path("markNotificationRead.read").entity(Boolean.class).isEqualTo(true);

        graphQlTester.document("""
                        mutation {
                          rateContent(contentId: "11111111-1111-1111-1111-111111111111", score: 11) { id }
                        }
                        """)
                .execute()
                .errors().expect(error -> "BUSINESS_RULE".equals(error.getExtensions().get("code")));
    }

    @Test
    @Order(4)
    @WithMockUser(username = "00000000-0000-0000-0000-000000000001", roles = "CLIENT")
    void changesSubscriptionState() {
        graphQlTester.document("mutation { cancelSubscription { status autoRenew } }")
                .execute()
                .path("cancelSubscription.status").entity(String.class).isEqualTo("CANCELLED")
                .path("cancelSubscription.autoRenew").entity(Boolean.class).isEqualTo(false);

        graphQlTester.document("""
                        mutation { startSubscription(planCode: "BASIC", autoRenew: false) {
                          planCode status autoRenew
                        } }
                        """)
                .execute()
                .path("startSubscription.planCode").entity(String.class).isEqualTo("BASIC")
                .path("startSubscription.status").entity(String.class).isEqualTo("ACTIVE");
    }

    @Test
    @Order(5)
    @WithMockUser(username = "00000000-0000-0000-0000-000000000002", roles = "ADMIN")
    void allowsAdministrativeMutationsAndAnalytics() {
        graphQlTester.document("""
                        mutation {
                          publishContent(id: "11111111-1111-1111-1111-111111111114") { title status }
                        }
                        """)
                .execute()
                .path("publishContent.status").entity(String.class).isEqualTo("PUBLISHED");

        graphQlTester.document("""
                        query {
                          analyticsDashboard(from: "2026-10-17", to: "2026-10-19") {
                            viewsCount revenue topContent { contentId }
                          }
                        }
                        """)
                .execute()
                .path("analyticsDashboard.viewsCount").entity(Integer.class).isEqualTo(1725);
    }

    @Test
    @Order(6)
    void createsAndRevokesJwtSession() {
        AuthResult result = authService.login("viewer@kinopotok.by", "viewer123");
        assertThat(authService.authenticate(result.accessToken()).email()).isEqualTo("viewer@kinopotok.by");
        authService.logout(result.user().sessionId());
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> authService.authenticate(result.accessToken()))
                .hasMessageContaining("сессия");
    }
}
