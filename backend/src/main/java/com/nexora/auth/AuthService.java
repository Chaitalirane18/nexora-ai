package com.nexora.auth;

import com.nexora.auth.AuthDtos.*;
import com.nexora.common.*;
import com.nexora.security.AccessResolver;
import com.nexora.security.JwtService;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class AuthService {
    private final JdbcTemplate jdbc;
    private final PasswordEncoder encoder;
    private final JwtService jwt;
    private final AppProps props;
    private final LinkMailer mailer;
    private final AccessResolver access;
    private final AuditService audit;

    private static String norm(String email) { return email.trim().toLowerCase(Locale.ROOT); }

    @Transactional
    public Session register(Register r) {
        String email = norm(r.email());
        if (findUser(email) != null) throw ApiException.conflict("An account with this email already exists");
        UUID userId = createUser(email, r.fullName(), r.password());
        UUID orgId = createOrganizationFor(userId, r.organizationName());
        return startSession(userId, orgId, UUID.randomUUID());
    }

    public UUID createUser(String email, String fullName, String password) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO users(id, email, password_hash, full_name) VALUES (?,?,?,?)", id, norm(email), encoder.encode(password), fullName);
        return id;
    }

    @Transactional
    public UUID createOrganizationFor(UUID userId, String name) {
        UUID orgId = UUID.randomUUID();
        jdbc.update("INSERT INTO organizations(id, name) VALUES (?,?)", orgId, name);
        jdbc.update("INSERT INTO user_roles(id, user_id, organization_id, role_id) VALUES (gen_random_uuid(),?,?,2)", userId, orgId);
        jdbc.update("INSERT INTO warehouses(id, organization_id, name) VALUES (gen_random_uuid(),?,'Main Warehouse')", orgId);
        audit.log(orgId, userId, "ORGANIZATION_CREATED", "Organization", orgId, name);
        return orgId;
    }

    private Map<String, Object> findUser(String email) {
        List<Map<String, Object>> rows = jdbc.queryForList("SELECT id, password_hash FROM users WHERE email = ?", email);
        return rows.isEmpty() ? null : rows.getFirst();
    }

    @Transactional
    public Session login(Login l) {
        Map<String, Object> u = findUser(norm(l.email()));
        if (u == null || !encoder.matches(l.password(), (String) u.get("password_hash"))) throw ApiException.unauthorized("Incorrect email or password");
        UUID userId = (UUID) u.get("id");
        List<UUID> orgs = jdbc.queryForList("SELECT organization_id FROM user_roles WHERE user_id = ? AND active ORDER BY created_at", UUID.class, userId);
        if (orgs.isEmpty()) throw ApiException.forbidden("Your account is not active in any organization");
        return startSession(userId, orgs.getFirst(), UUID.randomUUID());
    }

    private Session startSession(UUID userId, UUID orgId, UUID family) {
        String refresh = Tokens.random();
        jdbc.update("INSERT INTO refresh_tokens(id, user_id, organization_id, family_id, token_hash, expires_at) VALUES (gen_random_uuid(),?,?,?,?,?)",
                userId, orgId, family, Tokens.hash(refresh), Timestamp.from(Instant.now().plus(Duration.ofDays(props.jwt().refreshDays()))));
        return new Session(jwt.issue(userId, orgId), refresh);
    }

    /** Rotates the refresh token. Presenting an already-rotated token revokes its whole family. */
    @Transactional(noRollbackFor = ApiException.class)
    public Session refresh(String token) {
        if (token == null) throw ApiException.unauthorized("Session expired");
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT id, user_id, organization_id, family_id, expires_at, revoked_at FROM refresh_tokens WHERE token_hash = ? FOR UPDATE", Tokens.hash(token));
        if (rows.isEmpty()) throw ApiException.unauthorized("Session expired");
        Map<String, Object> t = rows.getFirst();
        UUID family = (UUID) t.get("family_id"), userId = (UUID) t.get("user_id"), orgId = (UUID) t.get("organization_id");
        if (t.get("revoked_at") != null) {
            jdbc.update("UPDATE refresh_tokens SET revoked_at = now() WHERE family_id = ? AND revoked_at IS NULL", family);
            throw ApiException.unauthorized("Session expired");
        }
        if (((Timestamp) t.get("expires_at")).toInstant().isBefore(Instant.now())) throw ApiException.unauthorized("Session expired");
        jdbc.update("UPDATE refresh_tokens SET revoked_at = now() WHERE id = ?", t.get("id"));
        if (access.resolve(userId, orgId).isEmpty()) throw ApiException.unauthorized("Session expired");
        return startSession(userId, orgId, family);
    }

    @Transactional
    public void logout(String token) {
        if (token == null) return;
        jdbc.update("UPDATE refresh_tokens SET revoked_at = now() WHERE revoked_at IS NULL AND family_id IN (SELECT family_id FROM refresh_tokens WHERE token_hash = ?)", Tokens.hash(token));
    }

    @Transactional
    public Session switchOrg(UUID userId, UUID orgId, String currentRefresh) {
        if (access.resolve(userId, orgId).isEmpty()) throw ApiException.forbidden("You are not a member of that organization");
        logout(currentRefresh);
        return startSession(userId, orgId, UUID.randomUUID());
    }

    @Transactional
    public void forgotPassword(String email) {
        Map<String, Object> u = findUser(norm(email));
        if (u == null) return; // same response either way, to avoid account enumeration
        String token = Tokens.random();
        jdbc.update("INSERT INTO password_reset_tokens(id, user_id, token_hash, expires_at) VALUES (gen_random_uuid(),?,?, now() + interval '1 hour')", u.get("id"), Tokens.hash(token));
        mailer.send(norm(email), "Reset your Nexora AI password", "/reset-password?token=" + token);
    }

    @Transactional
    public void resetPassword(Reset r) {
        List<UUID> ids = jdbc.queryForList("UPDATE password_reset_tokens SET used_at = now() WHERE token_hash = ? AND used_at IS NULL AND expires_at > now() RETURNING user_id", UUID.class, Tokens.hash(r.token()));
        if (ids.isEmpty()) throw ApiException.bad("This reset link is invalid or has expired");
        setPassword(ids.getFirst(), r.password());
    }

    private void setPassword(UUID userId, String password) {
        jdbc.update("UPDATE users SET password_hash = ?, updated_at = now() WHERE id = ?", encoder.encode(password), userId);
        jdbc.update("UPDATE refresh_tokens SET revoked_at = now() WHERE user_id = ? AND revoked_at IS NULL", userId);
    }

    @Transactional
    public void changePassword(UUID userId, ChangePassword r) {
        String hash = jdbc.queryForObject("SELECT password_hash FROM users WHERE id = ?", String.class, userId);
        if (!encoder.matches(r.currentPassword(), hash)) throw ApiException.bad("Current password is incorrect");
        setPassword(userId, r.newPassword());
    }

    @Transactional
    public Session acceptInvitation(AcceptInvitation r) {
        List<Map<String, Object>> rows = jdbc.queryForList("SELECT id, organization_id, email, role_id FROM invitations WHERE token_hash = ? AND accepted_at IS NULL AND expires_at > now() FOR UPDATE", Tokens.hash(r.token()));
        if (rows.isEmpty()) throw ApiException.bad("This invitation is invalid or has expired");
        Map<String, Object> inv = rows.getFirst();
        String email = (String) inv.get("email");
        UUID orgId = (UUID) inv.get("organization_id");
        Map<String, Object> existing = findUser(email);
        UUID userId;
        if (existing == null) {
            if (r.fullName() == null || r.fullName().isBlank()) throw ApiException.bad("Full name is required");
            userId = createUser(email, r.fullName(), r.password());
        } else {
            if (!encoder.matches(r.password(), (String) existing.get("password_hash"))) throw ApiException.bad("This email already has an account. Enter its current password to join.");
            userId = (UUID) existing.get("id");
        }
        jdbc.update("""
                INSERT INTO user_roles(id, user_id, organization_id, role_id) VALUES (gen_random_uuid(),?,?,?)
                ON CONFLICT (user_id, organization_id) DO UPDATE SET role_id = excluded.role_id, active = true, updated_at = now()""", userId, orgId, inv.get("role_id"));
        jdbc.update("UPDATE invitations SET accepted_at = now() WHERE id = ?", inv.get("id"));
        audit.log(orgId, userId, "INVITATION_ACCEPTED", "User", userId, email);
        return startSession(userId, orgId, UUID.randomUUID());
    }

    public Me me() {
        TenantContext.Ctx c = TenantContext.require();
        List<OrgSummary> orgs = jdbc.query("""
                SELECT o.id, o.name, o.currency, r.name FROM user_roles ur JOIN organizations o ON o.id = ur.organization_id
                JOIN roles r ON r.id = ur.role_id WHERE ur.user_id = ? AND ur.active ORDER BY o.name""",
                (rs, i) -> new OrgSummary(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4)), c.userId());
        return jdbc.queryForObject("SELECT email, full_name, phone FROM users WHERE id = ?",
                (rs, i) -> new Me(c.userId(), rs.getString(1), rs.getString(2), rs.getString(3), c.orgId(), c.role(), c.permissions(), orgs), c.userId());
    }

    public void updateProfile(UpdateProfile r) {
        jdbc.update("UPDATE users SET full_name = ?, phone = ?, updated_at = now() WHERE id = ?", r.fullName(), r.phone(), TenantContext.userId());
    }
}
