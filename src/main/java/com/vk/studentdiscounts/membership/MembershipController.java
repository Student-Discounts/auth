package com.vk.studentdiscounts.membership;

import com.vk.studentdiscounts.token.TokenClaims;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
@Tag(name = "Представительство организаций")
public class MembershipController {
    public record Request(@NotNull UUID organizationId, @NotBlank @Size(max=500) String evidence) {}
    public record Review(@NotNull MembershipService.Decision decision, @NotBlank @Size(max=500) String reason) {}

    private final MembershipService service;

    public MembershipController(MembershipService service) {
        this.service = service;
    }

    @PostMapping("/me/memberships")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('ORG_MEMBERSHIP_REQUEST')")
    @Operation(summary = "Подать заявку на представительство")
    public Membership request(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody Request request) {
        return service.request(TokenClaims.userId(jwt), request.organizationId(), request.evidence());
    }

    @GetMapping("/me/memberships")
    @Operation(summary = "Мои заявки и решения по ним")
    public List<Membership> mine(@AuthenticationPrincipal Jwt jwt, @RequestParam(defaultValue="0") @Min(0) int offset) {
        return service.mine(TokenClaims.userId(jwt), offset);
    }

    @GetMapping("/users/membership-requests")
    @PreAuthorize("hasAuthority('ORG_MEMBERSHIP_VERIFY')")
    @Operation(summary = "Очередь заявок на проверку")
    public List<Membership> pending(@AuthenticationPrincipal Jwt jwt, @RequestParam(defaultValue="0") @Min(0) int offset) {
        return service.pending(TokenClaims.userId(jwt), offset);
    }

    @PostMapping("/users/membership-requests/{id}/decision")
    @PreAuthorize("hasAuthority('ORG_MEMBERSHIP_VERIFY')")
    @Operation(summary = "Подтвердить или отклонить заявку")
    public Membership decide(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @Valid @RequestBody Review review) {
        return service.decide(TokenClaims.userId(jwt), id, review.decision(), review.reason());
    }
}
