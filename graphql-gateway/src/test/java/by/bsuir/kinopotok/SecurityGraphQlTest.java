package by.bsuir.kinopotok;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.graphql.tester.AutoConfigureGraphQlTester;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.graphql.test.tester.GraphQlTester;
import org.springframework.security.test.context.support.WithMockUser;

@SpringBootTest(properties = "kinopotok.grpc.port=0")
@AutoConfigureGraphQlTester
class SecurityGraphQlTest {
    @Autowired
    private GraphQlTester graphQlTester;

    @Test
    void rejectsAnonymousAccess() {
        graphQlTester.document("query { me { email } }")
                .execute()
                .errors().expect(error -> error.getMessage().toLowerCase().contains("unauthorized"));
    }

    @Test
    @WithMockUser(username = "00000000-0000-0000-0000-000000000001", roles = "CLIENT")
    void rejectsClientForAdministratorMutation() {
        graphQlTester.document("""
                        mutation {
                          publishContent(id: "11111111-1111-1111-1111-111111111114") { id }
                        }
                        """)
                .execute()
                .errors().satisfy(errors -> org.assertj.core.api.Assertions.assertThat(errors)
                        .anyMatch(error -> error.getMessage().contains("Недостаточно прав")));
    }
}
