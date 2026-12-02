package com.rollcall.workspace;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/**
 * Tenant-scoped repository for invite.
 * Intentionally does NOT expose findById(id) without workspaceId.
 */
public interface InviteRepository extends Repository<Invite, UUID> {

    Invite save(Invite invite);

    Optional<Invite> findByIdAndWorkspaceId(UUID id, UUID workspaceId);

    List<Invite> findAllByWorkspaceIdAndAcceptedAtIsNullAndRevokedAtIsNullAndExpiresAtAfterOrderByCreatedAtDesc(
            UUID workspaceId,
            Instant now
    );

    Optional<Invite> findByTokenHash(String tokenHash);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            UPDATE Invite i
            SET i.acceptedBy = :memberId, i.acceptedAt = :now
            WHERE i.id = :id
              AND i.acceptedAt IS NULL
              AND i.revokedAt IS NULL
              AND i.expiresAt > :now
            """)
    int markAcceptedIfPending(
            @Param("id") UUID id,
            @Param("memberId") UUID memberId,
            @Param("now") Instant now
    );
}
