package io.github.ryzenix.postern.flags.web;

import io.github.ryzenix.postern.flags.domain.FlagView;
import io.github.ryzenix.postern.flags.service.FlagService;
import io.github.ryzenix.postern.shared.security.CurrentUser;
import io.github.ryzenix.postern.shared.web.PageResponse;
import io.github.ryzenix.postern.shared.web.Paging;
import jakarta.validation.Valid;
import java.net.URI;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.RequestHeader;

@RestController
@RequestMapping("/v1/orgs/{org}/projects/{project}/flags")
public class FlagController {

    private final FlagService flags;

    public FlagController(FlagService flags) {
        this.flags = flags;
    }

    @PostMapping
    public ResponseEntity<FlagResponse> create(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable("org") String org,
            @PathVariable("project") String project,
            @Valid @RequestBody CreateFlagRequest request) {
        FlagView created = flags.create(CurrentUser.id(jwt), org, project, request.toNewFlag());
        return ResponseEntity.created(URI.create("/v1/orgs/" + org + "/projects/" + project + "/flags/" + created.key()))
                .eTag(String.valueOf(created.version()))
                .body(FlagResponse.from(created));
    }

    @GetMapping
    public PageResponse<FlagResponse> list(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable("org") String org,
            @PathVariable("project") String project,
            @RequestParam(name = "includeArchived", defaultValue = "false") boolean includeArchived,
            @RequestParam(name = "page", defaultValue = "0") int page,
            @RequestParam(name = "size", defaultValue = "20") int size) {
        return PageResponse.of(flags.list(CurrentUser.id(jwt), org, project, includeArchived, Paging.of(page, size))
                .map(FlagResponse::from));
    }

    @GetMapping("/{flag}")
    public ResponseEntity<FlagResponse> get(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable("org") String org,
            @PathVariable("project") String project,
            @PathVariable("flag") String flag) {
        return ok(flags.get(CurrentUser.id(jwt), org, project, flag));
    }

    @PatchMapping("/{flag}")
    public ResponseEntity<FlagResponse> update(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable("org") String org,
            @PathVariable("project") String project,
            @PathVariable("flag") String flag,
            @RequestHeader(name = "If-Match", required = false) String ifMatch,
            @Valid @RequestBody UpdateFlagRequest request) {
        return ok(flags.update(CurrentUser.id(jwt), org, project, flag, ifMatch, request.toChanges()));
    }

    @PostMapping("/{flag}/archive")
    public ResponseEntity<FlagResponse> archive(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable("org") String org,
            @PathVariable("project") String project,
            @PathVariable("flag") String flag,
            @RequestHeader(name = "If-Match", required = false) String ifMatch) {
        return ok(flags.archive(CurrentUser.id(jwt), org, project, flag, ifMatch));
    }

    private static ResponseEntity<FlagResponse> ok(FlagView flag) {
        return ResponseEntity.ok().eTag(String.valueOf(flag.version())).body(FlagResponse.from(flag));
    }
}