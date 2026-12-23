package io.github.ryzenix.postern.sdk.web;

import io.github.ryzenix.postern.sdk.domain.CreatedSdkKey;
import io.github.ryzenix.postern.sdk.service.SdkKeyService;
import io.github.ryzenix.postern.shared.security.CurrentUser;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/v1/orgs/{org}/projects/{project}/environments/{env}/sdk-keys")
public class SdkKeyController {

    private final SdkKeyService sdkKeys;

    public SdkKeyController(SdkKeyService sdkKeys) {
        this.sdkKeys = sdkKeys;
    }

    @PostMapping
    public ResponseEntity<CreatedSdkKeyResponse> create(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable("org") String org,
            @PathVariable("project") String project,
            @PathVariable("env") String env,
            @Valid @RequestBody CreateSdkKeyRequest request) {
        CreatedSdkKey created =
                sdkKeys.create(CurrentUser.id(jwt), org, project, env, request.name(), request.type());
        URI location = URI.create("/v1/orgs/" + org + "/projects/" + project + "/environments/" + env
                + "/sdk-keys/" + created.key().id());
        return ResponseEntity.created(location).body(CreatedSdkKeyResponse.from(created));
    }

    @GetMapping
    public List<SdkKeyResponse> list(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable("org") String org,
            @PathVariable("project") String project,
            @PathVariable("env") String env) {
        return sdkKeys.list(CurrentUser.id(jwt), org, project, env).stream()
                .map(SdkKeyResponse::from)
                .toList();
    }

    @DeleteMapping("/{keyId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void revoke(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable("org") String org,
            @PathVariable("project") String project,
            @PathVariable("env") String env,
            @PathVariable("keyId") UUID keyId) {
        sdkKeys.revoke(CurrentUser.id(jwt), org, project, env, keyId);
    }
}