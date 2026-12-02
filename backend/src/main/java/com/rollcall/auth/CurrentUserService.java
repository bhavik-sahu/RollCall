package com.rollcall.auth;

import com.rollcall.member.Member;
import com.rollcall.member.MemberIdentity;
import com.rollcall.member.MemberIdentityRepository;
import com.rollcall.member.MemberRepository;
import java.util.UUID;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.core.user.OAuth2User;
import org.springframework.stereotype.Service;

@Service
public class CurrentUserService {

    private final MemberRepository memberRepository;
    private final MemberIdentityRepository memberIdentityRepository;

    public CurrentUserService(
            MemberRepository memberRepository,
            MemberIdentityRepository memberIdentityRepository
    ) {
        this.memberRepository = memberRepository;
        this.memberIdentityRepository = memberIdentityRepository;
    }

    public UUID getCurrentMemberId() {
        return getCurrentPrincipal().getMemberId();
    }

    public RollCallPrincipal getCurrentPrincipal() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated()) {
            throw new IllegalStateException("No authenticated user in security context");
        }
        Object principal = auth.getPrincipal();
        if (principal instanceof RollCallPrincipal rc) {
            return rc;
        }
        if (principal instanceof OAuth2User oauth2User) {
            Object rawId = oauth2User.getAttribute("id");
            if (rawId != null) {
                MemberIdentity identity = memberIdentityRepository
                        .findByProviderAndExternalId(MemberIdentityUpsertService.PROVIDER_GITHUB, String.valueOf(rawId))
                        .orElseThrow(() -> new IllegalStateException("Authenticated GitHub user not found in database"));
                Member member = memberRepository.findById(identity.getMemberId())
                        .orElseThrow(() -> new IllegalStateException("Member not found"));
                return new RollCallPrincipal(
                        member.getId(),
                        identity.getLogin(),
                        member.getDisplayName(),
                        member.getAvatarUrl(),
                        member.getPrimaryEmail(),
                        oauth2User.getAttributes()
                );
            }
        }
        throw new IllegalStateException("Unsupported principal type: " + principal.getClass().getName());
    }
}
