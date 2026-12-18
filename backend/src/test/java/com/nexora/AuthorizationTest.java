package com.nexora;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class AuthorizationTest extends IntegrationTest {
    @ParameterizedTest
    @ValueSource(strings = {"/customers", "/products", "/dashboard", "/sales-orders", "/reports/sales", "/workflows", "/notifications", "/ai/conversations"})
    void anonymousRequestsAreRejected(String path) throws Exception {
        assertThat(get(null, path).status()).isEqualTo(401);
    }

    @Test
    void garbageTokenIsRejected() throws Exception {
        assertThat(get("not-a-jwt", "/customers").status()).isEqualTo(401);
    }

    @ParameterizedTest
    @ValueSource(strings = {"/dashboard", "/reports/profitability", "/payments", "/expenses", "/members", "/audit-logs", "/workflows", "/anomalies", "/admin/organizations"})
    void employeesCannotReadRestrictedModules(String path) throws Exception {
        String employee = memberOf(newOrg(), "EMPLOYEE");
        assertThat(get(employee, path).status()).isEqualTo(403);
    }

    @Test
    void employeesCanCreateButNotDeleteCustomers() throws Exception {
        String employee = memberOf(newOrg(), "EMPLOYEE");
        UUID id = customer(employee);
        assertThat(delete(employee, "/customers/" + id).status()).isEqualTo(403);
    }

    @Test
    void managersCannotManageMembers() throws Exception {
        String manager = memberOf(newOrg(), "MANAGER");
        assertThat(post(manager, "/invitations", Map.of("email", "x@test.example", "role", "ORGANIZATION_ADMIN")).status()).isEqualTo(403);
    }

    @Test
    void organizationAdminIsNotAPlatformAdmin() throws Exception {
        assertThat(get(newOrg(), "/admin/organizations").status()).isEqualTo(403);
    }

    @Test
    void invitationsCannotGrantSuperAdmin() throws Exception {
        assertThat(post(newOrg(), "/invitations", Map.of("email", "x@test.example", "role", "SUPER_ADMIN")).status()).isEqualTo(400);
    }

    @Test
    void deactivatingAMemberCutsAccessImmediately() throws Exception {
        String admin = newOrg();
        String manager = memberOf(admin, "MANAGER");
        assertThat(get(manager, "/customers").status()).isEqualTo(200);
        String userId = get(manager, "/auth/me").data().path("id").asText();
        for (var m : get(admin, "/members").data()) {
            if (m.path("userId").asText().equals(userId))
                assertThat(put(admin, "/members/" + m.path("id").asText(), Map.of("role", "MANAGER", "active", false)).status()).isEqualTo(200);
        }
        assertThat(get(manager, "/customers").status()).isEqualTo(401);
    }

    @Test
    void theLastAdministratorCannotBeDemoted() throws Exception {
        String admin = newOrg();
        String id = get(admin, "/members").data().get(0).path("id").asText();
        assertThat(put(admin, "/members/" + id, Map.of("role", "EMPLOYEE", "active", true)).status()).isEqualTo(409);
    }
}
