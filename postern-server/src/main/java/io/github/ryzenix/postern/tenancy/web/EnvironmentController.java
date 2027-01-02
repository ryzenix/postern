package io.github.ryzenix.postern.tenancy.web;

import io.github.ryzenix.postern.shared.security.CurrentUser;
import io.github.ryzenix.postern.tenancy.domain.EnvironmentView;
import io.github.ryzenix.postern.tenancy.service.EnvironmentService;
import io.github.ryzenix.postern.tenancy.service.ProjectService;
import jakarta.validation.Valid;
import java.util.List;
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
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/v1/orgs/{org}/projects/{project}/environments")
public class EnvironmentController {

    private final ProjectService projects;
    private final EnvironmentService environments;

    public EnvironmentController(ProjectService projects, EnvironmentService environments) {
        this.projects = projects;
        this.environments = environments;
    }

    @GetMapping
    public List<EnvironmentResponse> list(
            @AuthenticationPrincipal Jwt jwt, @PathVariable("org") String org, @PathVariable("project") String project) {
        return projects.listEnvironments(CurrentUser.id(jwt), org, project).stream()
                .map(EnvironmentResponse::from)
                .toList();
    }

    @PostMapping
    public ResponseEntity<EnvironmentResponse> create(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable("org") String org,
            @PathVariable("project") String project,
            @Valid @RequestBody CreateEnvironmentRequest request) {
        EnvironmentView created =
                environments.create(CurrentUser.id(jwt), org, project, request.key(), request.name());
        return ResponseEntity.status(HttpStatus.CREATED).body(EnvironmentResponse.from(created));
    }

    @DeleteMapping("/{env}")
    public ResponseEntity<Void> delete(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable("org") String org,
            @PathVariable("project") String project,
            @PathVariable("env") String env) {
        environments.delete(CurrentUser.id(jwt), org, project, env);
        return ResponseEntity.noContent().build();
    }
}