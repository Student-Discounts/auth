package com.vk.studentdiscounts.membership;

import com.vk.studentdiscounts.admin.IdentityAudit;
import com.vk.studentdiscounts.admin.IdentityAuditAction;
import com.vk.studentdiscounts.authz.Permission;
import com.vk.studentdiscounts.authz.RolePermissions;
import com.vk.studentdiscounts.error.ApiException;
import com.vk.studentdiscounts.error.ErrorCode;
import com.vk.studentdiscounts.user.Role;
import com.vk.studentdiscounts.user.User;
import com.vk.studentdiscounts.user.UserRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Service
public class MembershipService {
    public enum Decision { VERIFIED, REJECTED }

    private final JdbcClient db;
    private final UserRepository users;
    private final IdentityAudit audit;
    private final Set<UUID> organizations;

    public MembershipService(JdbcClient db, UserRepository users, IdentityAudit audit,
                             @Value("${sd.auth.memberships.organizations:}") Set<UUID> organizations) {
        this.db = db;
        this.users = users;
        this.audit = audit;
        this.organizations = organizations;
    }

    private User active(UUID id) {
        var user = users.findForUpdate(id).orElseThrow(() -> new ApiException(ErrorCode.USER_NOT_FOUND));
        if (user.isBlocked()) throw new ApiException(ErrorCode.ACCOUNT_BLOCKED);
        return user;
    }

    private void require(User user, Permission permission) {
        if (!RolePermissions.of(user.getRoles()).contains(permission)) throw new ApiException(ErrorCode.ACCESS_DENIED);
    }

    @Transactional
    public Membership request(UUID actor, UUID organization, String evidence) {
        require(active(actor), Permission.ORG_MEMBERSHIP_REQUEST);
        if (!organizations.contains(organization)) throw new ApiException(ErrorCode.ORGANIZATION_UNKNOWN);
        return db.sql("""
                insert into organization_memberships (id,user_id,organization_id,evidence)
                values (?,?,?,?) on conflict do nothing returning *
                """).params(UUID.randomUUID(), actor, organization, evidence.strip()).query(Membership.class)
                .optional().orElseThrow(() -> new ApiException(ErrorCode.MEMBERSHIP_CONFLICT));
    }

    public List<Membership> mine(UUID actor, int offset) {
        return db.sql("select * from organization_memberships where user_id=? order by created_at desc,id limit 50 offset ?")
                .params(actor, offset).query(Membership.class).list();
    }

    @Transactional
    public List<Membership> pending(UUID actor, int offset) {
        require(active(actor), Permission.ORG_MEMBERSHIP_VERIFY);
        return db.sql("select * from organization_memberships where status='REQUESTED' order by created_at,id limit 50 offset ?")
                .param(offset).query(Membership.class).list();
    }

    @Transactional
    public Membership decide(UUID actor, UUID id, Decision decision, String reason) {
        var owner = db.sql("select user_id from organization_memberships where id=?").param(id)
                .query(UUID.class).optional().orElseThrow(() -> new ApiException(ErrorCode.MEMBERSHIP_NOT_FOUND));
        if (owner.equals(actor)) throw new ApiException(ErrorCode.SELF_MANAGEMENT_FORBIDDEN);
        // Keep user lock order stable when two reviewers consider each other's requests.
        var first = active(actor.compareTo(owner) < 0 ? actor : owner);
        var second = active(actor.compareTo(owner) < 0 ? owner : actor);
        require(first.getId().equals(actor) ? first : second, Permission.ORG_MEMBERSHIP_VERIFY);
        var applicant = first.getId().equals(owner) ? first : second;
        var membership = db.sql("""
                update organization_memberships set status=?,decided_by=?,decided_at=now(),decision_reason=?
                where id=? and status='REQUESTED' returning *
                """).params(decision.name(), actor, reason.strip(), id).query(Membership.class)
                .optional().orElseThrow(() -> new ApiException(ErrorCode.MEMBERSHIP_CONFLICT));
        if (decision == Decision.VERIFIED && !organizations.contains(membership.organizationId())) {
            throw new ApiException(ErrorCode.ORGANIZATION_UNKNOWN);
        }
        audit.record(owner, IdentityAuditAction.MEMBERSHIP_DECIDED, actor, reason.strip(),
                Map.of("membershipId", id, "organizationId", membership.organizationId(), "decision", decision));
        if (decision == Decision.VERIFIED && applicant.grantRole(Role.ORG_REPRESENTATIVE)) {
            audit.record(owner, IdentityAuditAction.ROLE_GRANTED, actor, reason.strip(),
                    Map.of("role", Role.ORG_REPRESENTATIVE.name(), "membershipId", id));
        }
        return membership;
    }

    public List<String> verifiedOrganizations(UUID user) {
        return db.sql("select organization_id from organization_memberships where user_id=? and status='VERIFIED' order by organization_id")
                .param(user).query(UUID.class).list().stream()
                .filter(organizations::contains).map(UUID::toString).toList();
    }
}
