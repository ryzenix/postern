package io.github.ryzenix.postern.tenancy.web;

import io.github.ryzenix.postern.shared.security.CurrentUser;
import io.github.ryzenix.postern.shared.web.PageResponse;
import io.github.ryzenix.postern.shared.web.Paging;
import io.github.ryzenix.postern.tenancy.domain.ProjectView;
import io.github.ryzenix.postern.tenancy.domain.Role;
import io.github.ryzenix.postern.tenancy.service.ProjectService;
import jakarta.validation.Valid;
import java.net.URI;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/v1/orgs/{org}/projects")
public class ProjectController {

    private final ProjectService projects;

    public ProjectController(ProjectService projects) {
        this.projects = projects;
    }

    @PostMapping
    public ResponseEntity<ProjectResponse> create(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable("org") String org,
            @Valid @RequestBody CreateProjectRequest request) {
        ProjectView created = projects.create(CurrentUser.id(jwt), org, request.key(), request.name());
        return ResponseEntity.created(URI.create("/v1/orgs/" + org + "/projects/" + created.key()))
                .body(ProjectResponse.from(created));
    }

    @GetMapping
    public PageResponse<ProjectResponse> list(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable("org") String org,
            @RequestParam(name = "page", defaultValue = "0") int page,
            @RequestParam(name = "size", defaultValue = "20") int size) {
        return PageResponse.of(
                projects.list(CurrentUser.id(jwt), org, Paging.of(page, size)).map(ProjectResponse::from));
    }

    @GetMapping("/{project}")
    public ProjectResponse get(
            @AuthenticationPrincipal Jwt jwt, @PathVariable("org") String org, @PathVariable("project") String project) {
        return ProjectResponse.from(
                projects.requireProject(CurrentUser.id(jwt), org, project, Role.VIEWER).project());
    }
}