package com.vk.studentdiscounts;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.ResultActions;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@TestPropertySource(properties = "sd.auth.memberships.organizations=00000000-0000-0000-0000-000000000001,00000000-0000-0000-0000-000000000002")
class MembershipIntegrationTest extends ApiIntegrationTest {
    private static final String A = "00000000-0000-0000-0000-000000000001";
    private static final String B = "00000000-0000-0000-0000-000000000002";
    private static final String MINE = "/api/v1/me/memberships";
    private static final String QUEUE = "/api/v1/users/membership-requests";

    private Tokens account(String name, boolean reviewer) throws Exception {
        String email = name + "@example.com";
        var id = UUID.fromString(registerUser(email));
        if (reviewer) jdbc.update("insert into user_roles(user_id,role) values (?,'MODERATOR')", id);
        return loginUser(email);
    }

    private ResultActions request(Tokens user, String org) throws Exception {
        return mvc.perform(post(MINE).header("Authorization", bearer(user)).contentType(APPLICATION_JSON)
                .content("""
                        {"organizationId":"%s","evidence":"Письмо организации"}
                        """.formatted(org)));
    }

    private ResultActions decide(Tokens user, String id, String decision) throws Exception {
        return mvc.perform(post(QUEUE + "/" + id + "/decision").header("Authorization", bearer(user))
                .contentType(APPLICATION_JSON).content("""
                        {"decision":"%s","reason":"Проверка письма"}
                        """.formatted(decision)));
    }

    @Test
    void scopedGrantAndRejection() throws Exception {
        var user = account("applicant", false);
        var mod = account("reviewer", true);
        String a = JsonPath.read(body(request(user, A).andExpect(status().isCreated())), "$.id");
        String b = JsonPath.read(body(request(user, B).andExpect(status().isCreated())), "$.id");
        request(user, A).andExpect(status().isConflict());
        request(user, UUID.randomUUID().toString()).andExpect(status().isNotFound());
        mvc.perform(get(MINE).header("Authorization", bearer(mod))).andExpect(jsonPath("$.length()").value(0));
        mvc.perform(get(QUEUE).header("Authorization", bearer(user))).andExpect(status().isForbidden());
        assertThat(roles(loginUser("applicant@example.com"))).doesNotContain("ORG_REPRESENTATIVE");
        decide(user, a, "VERIFIED").andExpect(status().isForbidden());
        decide(mod, b, "REJECTED").andExpect(status().isOk()).andExpect(jsonPath("$.decidedAt").isNotEmpty());
        decide(mod, a, "VERIFIED").andExpect(status().isOk()).andExpect(jsonPath("$.decisionReason").value("Проверка письма"));
        decide(mod, b, "VERIFIED").andExpect(status().isConflict());
        assertThat(jdbc.queryForObject(
                "select count(*) from identity_audit_events where action='MEMBERSHIP_DECIDED'", Integer.class))
                .isEqualTo(2);
        for (var tokens : List.of(Tokens.from(refresh(user.refresh())), loginUser("applicant@example.com"))) {
            assertThat(roles(tokens)).contains("ORG_REPRESENTATIVE");
            assertThat(jwtDecoder.decode(tokens.access()).getClaimAsStringList("org_ids")).containsExactly(A);
        }
    }

    @Test
    void removedOrganizationIsExcludedFromNewTokens() throws Exception {
        var user = account("applicant", false);
        var reviewer = account("reviewer", true);
        String id = JsonPath.read(body(request(user, A).andExpect(status().isCreated())), "$.id");
        decide(reviewer, id, "VERIFIED").andExpect(status().isOk());
        // Simulate a historical membership outside the current allowlist.
        jdbc.update("update organization_memberships set organization_id=? where id=?",
                UUID.randomUUID(), UUID.fromString(id));
        var renewed = Tokens.from(refresh(user.refresh()));
        assertThat(jwtDecoder.decode(renewed.access()).getClaimAsStringList("org_ids")).isEmpty();
    }

    @Test
    void onlyOneIndependentReviewerCanDecide() throws Exception {
        var user = account("author", true);
        var first = account("one", true);
        var second = account("two", true);
        String id = JsonPath.read(body(request(user, A).andExpect(status().isCreated())), "$.id");
        decide(user, id, "VERIFIED").andExpect(status().isForbidden());
        try (var pool = Executors.newFixedThreadPool(2)) {
            var results = pool.invokeAll(List.<Callable<Integer>>of(
                    () -> decide(first,id,"VERIFIED").andReturn().getResponse().getStatus(),
                    () -> decide(second,id,"REJECTED").andReturn().getResponse().getStatus()));
            assertThat(List.of(results.get(0).get(), results.get(1).get())).containsExactlyInAnyOrder(200,409);
        }
    }
}
