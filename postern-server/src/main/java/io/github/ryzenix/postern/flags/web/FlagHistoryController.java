package io.github.ryzenix.postern.flags.web;

import io.github.ryzenix.postern.audit.domain.AuditQuery;
import io.github.ryzenix.postern.audit.web.AuditEntryResponse;
import io.github.ryzenix.postern.flags.service.FlagHistoryService;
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
@RequestMapping("/v1/orgs/{org}/projects/{project}/flags/{flag}/history")
public class FlagHistoryController {

    private final FlagHistoryService history;

    public FlagHistoryController(FlagHistoryService history) {
        this.history = history;
    }

    @GetMapping
    public CursorResponse<AuditEntryResponse> history(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable("org") String org,
            @PathVariable("project") String project,
            @PathVariable("flag") String flag,
            @RequestParam(name = "cursor", required = false) String cursor,
            @RequestParam(name = "limit", required = false) String limit) {
        Long beforeId = KeysetPaging.decode(cursor);
        int size = KeysetPaging.limit(limit, AuditQuery.DEFAULT_LIMIT, AuditQuery.MAX_LIMIT);
        return AuditEntryResponse.page(
                history.history(CurrentUser.id(jwt), org, project, flag, beforeId, size));
    }
}