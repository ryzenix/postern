package io.github.ryzenix.postern.audit.web;

import io.github.ryzenix.postern.audit.domain.AuditEntityType;
import io.github.ryzenix.postern.audit.domain.AuditQuery;
import io.github.ryzenix.postern.audit.service.AuditLogService;
import io.github.ryzenix.postern.shared.error.BadRequestException;
import io.github.ryzenix.postern.shared.security.CurrentUser;
import io.github.ryzenix.postern.shared.web.CursorResponse;
import io.github.ryzenix.postern.shared.web.KeysetPaging;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/v1/orgs/{org}/audit-logs")
public class AuditLogController {

    private final AuditLogService log;

    public AuditLogController(AuditLogService log) {
        this.log = log;
    }

    @GetMapping
    public CursorResponse<AuditEntryResponse> list(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable("org") String org,
            @RequestParam(name = "projectKey", required = false) String projectKey,
            @RequestParam(name = "entityType", required = false) String entityType,
            @RequestParam(name = "cursor", required = false) String cursor,
            @RequestParam(name = "limit", required = false) String limit) {
        Long beforeId = KeysetPaging.decode(cursor);
        int size = KeysetPaging.limit(limit, AuditQuery.DEFAULT_LIMIT, AuditQuery.MAX_LIMIT);
        return AuditEntryResponse.page(log.list(
                CurrentUser.id(jwt), org, blankToNull(projectKey), entityType(entityType), beforeId, size));
    }

    private static String blankToNull(String text) {
        return text == null || text.isEmpty() ? null : text;
    }

    private static AuditEntityType entityType(String raw) {
        if (raw == null || raw.isEmpty()) {
            return null;
        }
        try {
            return AuditEntityType.valueOf(raw);
        } catch (IllegalArgumentException e) {
            throw new BadRequestException(
                    "INVALID_ENTITY_TYPE", "entityType must be FLAG, FLAG_CONFIG or ENVIRONMENT.");
        }
    }
}