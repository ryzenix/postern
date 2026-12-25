package io.github.ryzenix.postern.tenancy.domain;

import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "memberships")
public class Membership {

    @EmbeddedId
    private MembershipId id;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Role role;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected Membership() {
        // for JPA
    }

    public Membership(MembershipId id, Role role, Instant createdAt) {
        this.id = id;
        this.role = role;
        this.createdAt = createdAt;
    }

    public MembershipId getId() {
        return id;
    }

    public Role getRole() {
        return role;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void changeRole(Role newRole) {
        this.role = newRole;
    }
}