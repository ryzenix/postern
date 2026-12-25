package io.github.ryzenix.postern.tenancy.web;

import static io.github.ryzenix.postern.support.TestApi.deleteAs;
import static io.github.ryzenix.postern.support.TestApi.getAs;
import static io.github.ryzenix.postern.support.TestApi.patchAs;
import static io.github.ryzenix.postern.support.TestApi.postAs;
import static io.github.ryzenix.postern.support.TestApi.signUpAndLogIn;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.github.ryzenix.postern.TestcontainersConfiguration;
import io.github.ryzenix.postern.shared.web.RequestIdFilter;
import io.github.ryzenix.postern.support.TestApi;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.context.WebApplicationContext;

@Tag("integration")
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class MemberIntegrationTest {

    private static final String MEMBERS = "/v1/orgs/acme/members";

    @Autowired
    private WebApplicationContext context;

    @Autowired
    private RequestIdFilter requestIdFilter;

    @Autowired
    private JdbcClient jdbc;

    private MockMvc mvc;
    private String ada;
    private String bob;
    private String cara;

    @BeforeEach
    void setUp() throws Exception {
        mvc = TestApi.mockMvc(context, requestIdFilter);
        ada = signUpAndLogIn(mvc, "ada@example.com");
        bob = signUpAndLogIn(mvc, "bob@example.com");
        cara = signUpAndLogIn(mvc, "cara@example.com");
        postAs(mvc, ada, "/v1/orgs", "{\"slug\": \"acme\", \"name\": \"Acme Inc\"}")
                .andExpect(status().isCreated());
    }

    @AfterEach
    void cleanUp() {
        jdbc.sql("DELETE FROM organizations").update();
        jdbc.sql("DELETE FROM users").update();
    }

    @Test
    void anOwnerCanAddAnExistingUserByEmail() throws Exception {
        postAs(mvc, ada, MEMBERS, "{\"email\": \"Bob@Example.com\", \"role\": \"EDITOR\"}")
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", MEMBERS + "/" + userId("bob@example.com")))
                .andExpect(jsonPath("$.email").value("bob@example.com"))
                .andExpect(jsonPath("$.role").value("EDITOR"));

        getAs(mvc, bob, "/v1/orgs/acme")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("EDITOR"));
    }

    @Test
    void addingAnUnknownEmailIsNotFound() throws Exception {
        postAs(mvc, ada, MEMBERS, "{\"email\": \"ghost@example.com\", \"role\": \"EDITOR\"}")
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }

    @Test
    void addingTheSamePersonTwiceIsAConflict() throws Exception {
        addMember(ada, "bob@example.com", "EDITOR");

        postAs(mvc, ada, MEMBERS, "{\"email\": \"bob@example.com\", \"role\": \"VIEWER\"}")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONFLICT"));
    }

    @Test
    void anInvalidRoleIsRejected() throws Exception {
        postAs(mvc, ada, MEMBERS, "{\"email\": \"bob@example.com\", \"role\": \"ADMIN\"}")
                .andExpect(status().isBadRequest());
    }

    @Test
    void anEditorCannotAddMembers() throws Exception {
        addMember(ada, "bob@example.com", "EDITOR");

        postAs(mvc, bob, MEMBERS, "{\"email\": \"cara@example.com\", \"role\": \"VIEWER\"}")
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @Test
    void aViewerCanListTheMembers() throws Exception {
        addMember(ada, "bob@example.com", "VIEWER");

        getAs(mvc, bob, MEMBERS)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].email").value("ada@example.com"))
                .andExpect(jsonPath("$[0].role").value("OWNER"))
                .andExpect(jsonPath("$[1].email").value("bob@example.com"))
                .andExpect(jsonPath("$[1].role").value("VIEWER"));
    }

    @Test
    void aNonMemberGets404NotForbidden() throws Exception {
        getAs(mvc, cara, MEMBERS).andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("NOT_FOUND"));
        postAs(mvc, cara, MEMBERS, "{\"email\": \"bob@example.com\", \"role\": \"EDITOR\"}")
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }

    @Test
    void anOwnerCanChangeARole() throws Exception {
        addMember(ada, "bob@example.com", "EDITOR");

        patchAs(mvc, ada, MEMBERS + "/" + userId("bob@example.com"), "{\"role\": \"OWNER\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("OWNER"));
    }

    @Test
    void changingTheRoleOfANonMemberIsNotFound() throws Exception {
        patchAs(mvc, ada, MEMBERS + "/" + userId("cara@example.com"), "{\"role\": \"EDITOR\"}")
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("Member not found."));
    }

    @Test
    void theLastOwnerCannotDemoteThemselves() throws Exception {
        UUID adaId = userId("ada@example.com");

        patchAs(mvc, ada, MEMBERS + "/" + adaId, "{\"role\": \"EDITOR\"}")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("LAST_OWNER"));

        String role = jdbc.sql("SELECT role FROM memberships WHERE user_id = ?")
                .params(adaId)
                .query(String.class)
                .single();
        assertThat(role).isEqualTo("OWNER");
    }

    @Test
    void theLastOwnerCannotLeave() throws Exception {
        deleteAs(mvc, ada, MEMBERS + "/" + userId("ada@example.com"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("LAST_OWNER"));
    }

    @Test
    void anOwnerCanRemoveAMemberWhoThenLosesAccess() throws Exception {
        addMember(ada, "bob@example.com", "EDITOR");

        deleteAs(mvc, ada, MEMBERS + "/" + userId("bob@example.com")).andExpect(status().isNoContent());

        getAs(mvc, bob, "/v1/orgs/acme").andExpect(status().isNotFound());
    }

    @Test
    void withTwoOwnersOneOfThemCanLeave() throws Exception {
        addMember(ada, "bob@example.com", "OWNER");

        deleteAs(mvc, ada, MEMBERS + "/" + userId("ada@example.com")).andExpect(status().isNoContent());

        getAs(mvc, bob, "/v1/orgs/acme")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("OWNER"));
    }

    @Test
    void twoOwnersDemotingEachOtherNeverLeaveTheOrganizationWithoutAnOwner() throws Exception {
        UUID orgId = jdbc.sql("SELECT id FROM organizations WHERE slug = 'acme'")
                .query(UUID.class)
                .single();
        UUID adaId = userId("ada@example.com");
        UUID bobId = userId("bob@example.com");
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            for (int round = 0; round < 25; round++) {
                jdbc.sql("DELETE FROM memberships WHERE organization_id = ?")
                        .params(orgId)
                        .update();
                for (UUID id : List.of(adaId, bobId)) {
                    jdbc.sql("INSERT INTO memberships (user_id, organization_id, role) VALUES (?, ?, 'OWNER')")
                            .params(id, orgId)
                            .update();
                }
                CountDownLatch ready = new CountDownLatch(2);
                CountDownLatch go = new CountDownLatch(1);
                Future<Integer> adaDemotesBob = pool.submit(() -> demote(ready, go, ada, bobId));
                Future<Integer> bobDemotesAda = pool.submit(() -> demote(ready, go, bob, adaId));
                ready.await();
                go.countDown();
                List<Integer> statuses = Stream.of(adaDemotesBob.get(), bobDemotesAda.get())
                        .sorted()
                        .toList();

                Long owners = jdbc.sql("SELECT count(*) FROM memberships WHERE organization_id = ? AND role = 'OWNER'")
                        .params(orgId)
                        .query(Long.class)
                        .single();
                assertThat(owners).as("owners left in round %d", round).isEqualTo(1L);
                assertThat(statuses).as("statuses in round %d", round).containsExactly(200, 403);
            }
        } finally {
            pool.shutdownNow();
        }
    }

    private int demote(CountDownLatch ready, CountDownLatch go, String token, UUID targetId) throws Exception {
        ready.countDown();
        go.await();
        return patchAs(mvc, token, MEMBERS + "/" + targetId, "{\"role\": \"EDITOR\"}")
                .andReturn()
                .getResponse()
                .getStatus();
    }

    private void addMember(String token, String email, String role) throws Exception {
        postAs(mvc, token, MEMBERS, "{\"email\": \"%s\", \"role\": \"%s\"}".formatted(email, role))
                .andExpect(status().isCreated());
    }

    private UUID userId(String email) {
        return jdbc.sql("SELECT id FROM users WHERE email = ?")
                .params(email)
                .query(UUID.class)
                .single();
    }
}