package com.vk.studentdiscounts.membership;

import java.time.OffsetDateTime;
import java.util.UUID;

public record Membership(UUID id, UUID userId, UUID organizationId, String evidence, String status,
                         OffsetDateTime createdAt, UUID decidedBy, OffsetDateTime decidedAt, String decisionReason) {}
