package com.nexora.org;

import com.nexora.auth.LinkMailer;
import com.nexora.auth.Tokens;
import com.nexora.common.*;
import com.nexora.org.OrgDtos.*;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class OrgService {
    private final JdbcTemplate jdbc;
    private final AuditService audit;
    private final LinkMailer mailer;
    private final AppProps props;

    private UUID org() { return TenantContext.orgId(); }

    public void update(OrganizationUpdate r) {
        jdbc.update("UPDATE organizations SET name = ?, currency = ?, updated_at = now() WHERE id = ?", r.name(), r.currency(), org());
        audit.log("ORGANIZATION_UPDATED", "Organization", org(), r.name());
    }

    public List<Department> departments() {
        return jdbc.query("""
                SELECT d.id, d.name, count(ur.id) FROM departments d LEFT JOIN user_roles ur ON ur.department_id = d.id
                WHERE d.organization_id = ? GROUP BY d.id, d.name ORDER BY d.name""",
                (rs, i) -> new Department(rs.getObject(1, UUID.class), rs.getString(2), rs.getLong(3)), org());
    }

    public void saveDepartment(UUID id, DepartmentRequest r) {
        if (id == null) jdbc.update("INSERT INTO departments(id, organization_id, name) VALUES (gen_random_uuid(),?,?)", org(), r.name());
        else if (jdbc.update("UPDATE departments SET name = ?, updated_at = now() WHERE id = ? AND organization_id = ?", r.name(), id, org()) == 0) throw ApiException.notFound("Department");
    }

    public void deleteDepartment(UUID id) {
        if (jdbc.update("DELETE FROM departments WHERE id = ? AND organization_id = ?", id, org()) == 0) throw ApiException.notFound("Department");
    }

    public List<Member> members() {
        return jdbc.query("""
                SELECT ur.id, u.id, u.full_name, u.email, r.name, d.id, d.name, ur.job_title, ur.active
                FROM user_roles ur JOIN users u ON u.id = ur.user_id JOIN roles r ON r.id = ur.role_id
                LEFT JOIN departments d ON d.id = ur.department_id
                WHERE ur.organization_id = ? ORDER BY u.full_name""",
                (rs, i) -> new Member(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getString(4), rs.getString(5),
                        rs.getObject(6, UUID.class), rs.getString(7), rs.getString(8), rs.getBoolean(9)), org());
    }

    @Transactional
    public void updateMember(UUID id, MemberUpdate r) {
        // Serialise admin changes per organization so two requests cannot both remove the "last" admin.
        jdbc.queryForList("SELECT id FROM organizations WHERE id = ? FOR UPDATE", org());
        if (r.departmentId() != null && jdbc.queryForObject("SELECT count(*) FROM departments WHERE id = ? AND organization_id = ?", Long.class, r.departmentId(), org()) == 0)
            throw ApiException.notFound("Department");
        int n = jdbc.update("""
                UPDATE user_roles SET role_id = (SELECT id FROM roles WHERE name = ?), department_id = ?, job_title = ?, active = ?, updated_at = now()
                WHERE id = ? AND organization_id = ?""", r.role(), r.departmentId(), r.jobTitle(), r.active(), id, org());
        if (n == 0) throw ApiException.notFound("Member");
        if (jdbc.queryForObject("SELECT count(*) FROM user_roles WHERE organization_id = ? AND active AND role_id = 2", Long.class, org()) == 0)
            throw ApiException.conflict("An organization must keep at least one active administrator");
        audit.log("MEMBER_UPDATED", "Member", id, r.role() + (r.active() ? "" : " (deactivated)"));
    }

    public Invitation invite(InvitationRequest r) {
        String token = Tokens.random(), email = r.email().trim().toLowerCase(Locale.ROOT);
        UUID id = UUID.randomUUID();
        Instant expires = Instant.now().plus(7, ChronoUnit.DAYS);
        jdbc.update("INSERT INTO invitations(id, organization_id, email, role_id, token_hash, expires_at) VALUES (?,?,?,(SELECT id FROM roles WHERE name = ?),?,?)",
                id, org(), email, r.role(), Tokens.hash(token), Timestamp.from(expires));
        String path = "/accept-invitation?token=" + token;
        mailer.send(email, "You have been invited to Nexora AI", path);
        audit.log("MEMBER_INVITED", "Invitation", id, email + " as " + r.role());
        return new Invitation(id, email, r.role(), expires, props.appUrl() + path);
    }

    public List<Invitation> invitations() {
        return jdbc.query("""
                SELECT i.id, i.email, r.name, i.expires_at FROM invitations i JOIN roles r ON r.id = i.role_id
                WHERE i.organization_id = ? AND i.accepted_at IS NULL AND i.expires_at > now() ORDER BY i.created_at DESC""",
                (rs, i) -> new Invitation(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getTimestamp(4).toInstant(), null), org());
    }

    public void revokeInvitation(UUID id) {
        if (jdbc.update("DELETE FROM invitations WHERE id = ? AND organization_id = ? AND accepted_at IS NULL", id, org()) == 0) throw ApiException.notFound("Invitation");
    }

    public List<AuditEntry> auditLog(int page) {
        return jdbc.query("""
                SELECT a.id, u.full_name, a.action, a.entity_type, a.entity_id, a.details, a.created_at FROM audit_logs a
                LEFT JOIN users u ON u.id = a.user_id WHERE a.organization_id = ? ORDER BY a.created_at DESC LIMIT 50 OFFSET ?""",
                (rs, i) -> new AuditEntry(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4), rs.getObject(5, UUID.class), rs.getString(6), rs.getTimestamp(7).toInstant()),
                org(), Math.max(0, page) * 50);
    }

    public List<Map<String, Object>> allOrganizations() {
        return jdbc.queryForList("""
                SELECT o.id, o.name, o.created_at, count(ur.id) AS members FROM organizations o
                LEFT JOIN user_roles ur ON ur.organization_id = o.id GROUP BY o.id ORDER BY o.created_at""");
    }
}
