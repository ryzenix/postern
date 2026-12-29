package io.github.ryzenix.postern.flags.web;

import io.github.ryzenix.postern.flags.domain.ConfigView;
import io.github.ryzenix.postern.flags.service.FlagConfigService;
import io.github.ryzenix.postern.shared.security.CurrentUser;
import jakarta.validation.Valid;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.RequestHeader;

@RestController
@RequestMapping("/v1/orgs/{org}/projects/{project}/flags/{flag}/environments/{env}")
public class FlagConfigController {

    private final FlagConfigService configs;

    public FlagConfigController(FlagConfigService configs) {
        this.configs = configs;
    }

    @GetMapping
    public ResponseEntity<ConfigResponse> get(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable("org") String org,
            @PathVariable("project") String project,
            @PathVariable("flag") String flag,
            @PathVariable("env") String env) {
        return ok(configs.get(CurrentUser.id(jwt), org, project, flag, env));
    }

    /**
     * The body is taken as raw text on purpose: the parser reads the JSON itself, so its error paths
     * ("$.rules[1]...") and its 64 KB limit apply to exactly what the client sent.
     */
    @PutMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<ConfigResponse> replace(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable("org") String org,
            @PathVariable("project") String project,
            @PathVariable("flag") String flag,
            @PathVariable("env") String env,
            @RequestHeader(name = "If-Match", required = false) String ifMatch,
            @RequestBody String body) {
        return ok(configs.replace(CurrentUser.id(jwt), org, project, flag, env, ifMatch, body));
    }

    @PostMapping("/toggle")
    public ResponseEntity<ConfigResponse> toggle(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable("org") String org,
            @PathVariable("project") String project,
            @PathVariable("flag") String flag,
            @PathVariable("env") String env,
            @RequestHeader(name = "If-Match", required = false) String ifMatch,
            @Valid @RequestBody ToggleRequest request) {
        return ok(configs.toggle(CurrentUser.id(jwt), org, project, flag, env, ifMatch, request.enabled()));
    }

    private static ResponseEntity<ConfigResponse> ok(ConfigView view) {
        return ResponseEntity.ok().eTag(String.valueOf(view.version())).body(ConfigResponse.from(view));
    }
}