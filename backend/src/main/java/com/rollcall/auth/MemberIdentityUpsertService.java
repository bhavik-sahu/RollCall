package com.rollcall.auth;

import com.rollcall.member.Member;
import com.rollcall.member.MemberIdentity;
import com.rollcall.member.MemberIdentityRepository;
import com.rollcall.member.MemberRepository;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class MemberIdentityUpsertService {

    public static final String PROVIDER_GITHUB = "github";

    private final MemberRepository memberRepository;
    private final MemberIdentityRepository memberIdentityRepository;

    public MemberIdentityUpsertService(
            MemberRepository memberRepository,
            MemberIdentityRepository memberIdentityRepository
    ) {
        this.memberRepository = memberRepository;
        this.memberIdentityRepository = memberIdentityRepository;
    }

    @Transactional
    public RollCallPrincipal upsertGithubUser(
            String externalId,
            String login,
            String displayName,
            String avatarUrl,
            String email,
            Map<String, Object> attributes
    ) {
        if (externalId == null || externalId.isBlank()) {
            throw new IllegalArgumentException("GitHub external id is required");
        }
        String resolvedLogin = (login != null && !login.isBlank()) ? login : "github-" + externalId;
        String resolvedName = (displayName != null && !displayName.isBlank()) ? displayName : resolvedLogin;

        Optional<MemberIdentity> existingIdentity =
                memberIdentityRepository.findByProviderAndExternalId(PROVIDER_GITHUB, externalId);

        Member member;
        MemberIdentity identity;

        if (existingIdentity.isPresent()) {
            identity = existingIdentity.get();
            identity.setLogin(resolvedLogin);
            if (email != null && !email.isBlank()) {
                identity.setEmail(email);
            }
            memberIdentityRepository.save(identity);

            member = memberRepository.findById(identity.getMemberId())
                    .orElseThrow(() -> new IllegalStateException("Member missing for identity " + identity.getId()));
            member.setDisplayName(resolvedName);
            if (avatarUrl != null) {
                member.setAvatarUrl(avatarUrl);
            }
            if (email != null && !email.isBlank()) {
                member.setPrimaryEmail(email);
            }
            memberRepository.save(member);
        } else {
            Instant now = Instant.now();
            member = new Member(UUID.randomUUID(), resolvedName, avatarUrl, email, now);
            memberRepository.save(member);

            identity = new MemberIdentity(
                    UUID.randomUUID(),
                    member.getId(),
                    PROVIDER_GITHUB,
                    externalId,
                    resolvedLogin,
                    email,
                    now
            );
            memberIdentityRepository.save(identity);
        }

        return new RollCallPrincipal(
                member.getId(),
                identity.getLogin(),
                member.getDisplayName(),
                member.getAvatarUrl(),
                member.getPrimaryEmail(),
                attributes
        );
    }
}
