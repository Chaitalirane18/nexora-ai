package com.nexora;

import static org.assertj.core.api.Assertions.assertThat;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

import com.nexora.auth.Tokens;
import jakarta.servlet.http.Cookie;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;

class AuthTest extends IntegrationTest {
    private final String email = UUID.randomUUID() + "@test.example";

    private MockHttpServletResponse register() throws Exception {
        return mvc.perform(MockMvcRequestBuilders.post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("fullName", "A", "email", email, "password", "Password123", "organizationName", "O")))).andReturn().getResponse();
    }

    private MockHttpServletResponse refresh(Cookie cookie) throws Exception {
        return mvc.perform(MockMvcRequestBuilders.post("/api/v1/auth/refresh").cookie(cookie)).andReturn().getResponse();
    }

    @Test
    void registrationSetsHttpOnlyStrictRefreshCookie() throws Exception {
        MockHttpServletResponse res = register();
        assertThat(res.getStatus()).isEqualTo(201);
        assertThat(res.getHeader("Set-Cookie")).contains("nexora_refresh=", "HttpOnly", "SameSite=Strict", "Path=/api/v1/auth");
        assertThat(res.getContentAsString()).doesNotContain(res.getCookie("nexora_refresh").getValue());
    }

    @Test
    void passwordsAreStoredAsBcrypt() throws Exception {
        register();
        assertThat(jdbc.queryForObject("SELECT password_hash FROM users WHERE email = ?", String.class, email)).startsWith("$2a$12$");
    }

    @Test
    void loginAcceptsCorrectAndRejectsWrongPassword() throws Exception {
        register();
        assertThat(post(null, "/auth/login", Map.of("email", email, "password", "Password123")).status()).isEqualTo(200);
        assertThat(post(null, "/auth/login", Map.of("email", email, "password", "nope")).status()).isEqualTo(401);
    }

    @Test
    void duplicateEmailIsRejected() throws Exception {
        register();
        assertThat(register().getStatus()).isEqualTo(409);
    }

    @Test
    void invalidInputReturnsFieldErrors() throws Exception {
        Res r = post(null, "/auth/register", Map.of("fullName", "", "email", "bad", "password", "1", "organizationName", ""));
        assertThat(r.status()).isEqualTo(400);
        assertThat(r.body().path("error").path("fields").has("email")).isTrue();
    }

    @Test
    void refreshRotatesToken() throws Exception {
        Cookie first = register().getCookie("nexora_refresh");
        MockHttpServletResponse res = refresh(first);
        assertThat(res.getStatus()).isEqualTo(200);
        assertThat(res.getCookie("nexora_refresh").getValue()).isNotEqualTo(first.getValue());
    }

    @Test
    void reusingARotatedTokenRevokesTheWholeFamily() throws Exception {
        Cookie first = register().getCookie("nexora_refresh");
        Cookie second = refresh(first).getCookie("nexora_refresh");
        assertThat(refresh(first).getStatus()).isEqualTo(401);
        assertThat(refresh(second).getStatus()).isEqualTo(401);
    }

    @Test
    void logoutRevokesRefreshToken() throws Exception {
        Cookie cookie = register().getCookie("nexora_refresh");
        mvc.perform(MockMvcRequestBuilders.post("/api/v1/auth/logout").cookie(cookie));
        assertThat(refresh(cookie).getStatus()).isEqualTo(401);
    }

    @Test
    void passwordResetIsSingleUseAndRevokesSessions() throws Exception {
        Cookie cookie = register().getCookie("nexora_refresh");
        jdbc.update("INSERT INTO password_reset_tokens(id, user_id, token_hash, expires_at) SELECT gen_random_uuid(), id, ?, now() + interval '1 hour' FROM users WHERE email = ?", Tokens.hash(email), email);
        assertThat(post(null, "/auth/reset-password", Map.of("token", email, "password", "NewPassword1")).status()).isEqualTo(200);
        assertThat(post(null, "/auth/reset-password", Map.of("token", email, "password", "Another123")).status()).isEqualTo(400);
        assertThat(refresh(cookie).getStatus()).isEqualTo(401);
        assertThat(post(null, "/auth/login", Map.of("email", email, "password", "NewPassword1")).status()).isEqualTo(200);
    }

    @Test
    void forgotPasswordDoesNotRevealWhetherAnAccountExists() throws Exception {
        register();
        Res known = post(null, "/auth/forgot-password", Map.of("email", email));
        Res unknown = post(null, "/auth/forgot-password", Map.of("email", "nobody@test.example"));
        assertThat(known.status()).isEqualTo(unknown.status()).isEqualTo(200);
    }

    @Test
    void switchingToAnOrganizationYouDoNotBelongToIsForbidden() throws Exception {
        String mine = newOrg(), other = newOrg();
        String otherOrg = get(other, "/auth/me").data().path("organizationId").asText();
        assertThat(post(mine, "/auth/switch-organization", Map.of("organizationId", otherOrg)).status()).isEqualTo(403);
    }

    @Test
    void existingUserNeedsTheirOwnPasswordToAcceptAnInvitation() throws Exception {
        register();
        String admin = newOrg();
        String link = post(admin, "/invitations", Map.of("email", email, "role", "MANAGER")).data().path("link").asText();
        String token = link.substring(link.indexOf("token=") + 6);
        assertThat(post(null, "/auth/accept-invitation", Map.of("token", token, "password", "WrongPassword1")).status()).isEqualTo(400);
        assertThat(post(null, "/auth/accept-invitation", Map.of("token", token, "password", "Password123")).status()).isEqualTo(200);
    }
}
