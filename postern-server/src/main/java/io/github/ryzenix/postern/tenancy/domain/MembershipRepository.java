package io.github.ryzenix.postern.tenancy.domain;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface MembershipRepository extends JpaRepository<Membership, MembershipId> {

    /** Empty when the organization does not exist OR the user is not a member: callers cannot tell which. */
    @Query("""
            select new io.github.ryzenix.postern.tenancy.domain.OrganizationAccess(
                o.id, o.slug, o.name, o.createdAt, m.role)
            from Membership m join Organization o on o.id = m.id.organizationId
            where m.id.userId = :userId and o.slug = :slug
            """)
    Optional<OrganizationAccess> findAccess(@Param("userId") UUID userId, @Param("slug") String slug);

    @Query("""
            select new io.github.ryzenix.postern.tenancy.domain.OrganizationAccess(
                o.id, o.slug, o.name, o.createdAt, m.role)
            from Membership m join Organization o on o.id = m.id.organizationId
            where m.id.userId = :userId
            order by o.name
            """)
    List<OrganizationAccess> findAccessibleTo(@Param("userId") UUID userId);

    List<Membership> findByIdOrganizationIdOrderByCreatedAt(UUID organizationId);

    long countByIdOrganizationIdAndRole(UUID organizationId, Role role);
}