package com.vk.studentdiscounts.token;

import com.vk.studentdiscounts.config.AuthProperties;
import com.vk.studentdiscounts.membership.MembershipService;
import com.vk.studentdiscounts.user.Role;
import com.vk.studentdiscounts.user.User;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Component
public class AccessTokenIssuer {

    private final JwtEncoder encoder;
    private final AuthProperties.Jwt properties;

    private final MembershipService memberships;

    public AccessTokenIssuer(JwtEncoder encoder, AuthProperties properties, MembershipService memberships) {
        this.memberships = memberships;
        this.encoder = encoder;
        this.properties = properties.jwt();
    }

    public Jwt issue(User user, UUID sessionId, Instant now) {
        List<String> roles = user.getRoles().stream().map(Enum::name).sorted().toList();
        var builder = JwtClaimsSet.builder()
                .issuer(properties.issuer())
                .audience(List.of(properties.audience()))
                .subject(user.getId().toString())
                .issuedAt(now)
                .expiresAt(now.plus(properties.accessTokenTtl()))
                .claim(TokenClaims.SESSION_ID, sessionId.toString())
                .claim(TokenClaims.ROLES, roles);
        if (user.getRoles().contains(Role.ORG_REPRESENTATIVE)) {
            builder.claim("org_ids", memberships.verifiedOrganizations(user.getId()));
        }
        JwtClaimsSet claims = builder.build();
        JwsHeader header = JwsHeader.with(SignatureAlgorithm.RS256).build();
        return encoder.encode(JwtEncoderParameters.from(header, claims));
    }
}
