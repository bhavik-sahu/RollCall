package com.rollcall.member;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MemberIdentityRepository extends JpaRepository<MemberIdentity, UUID> {

    Optional<MemberIdentity> findByProviderAndExternalId(String provider, String externalId);

    Optional<MemberIdentity> findByMemberIdAndProvider(UUID memberId, String provider);
}
