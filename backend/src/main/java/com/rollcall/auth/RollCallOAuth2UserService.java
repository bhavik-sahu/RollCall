package com.rollcall.auth;

import java.util.HashMap;
import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.oauth2.client.userinfo.DefaultOAuth2UserService;
import org.springframework.security.oauth2.client.userinfo.OAuth2UserRequest;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.user.OAuth2User;
import org.springframework.stereotype.Service;

@Service
public class RollCallOAuth2UserService extends DefaultOAuth2UserService {

    private final MemberIdentityUpsertService upsertService;
    private final GitHubEmailClient gitHubEmailClient;

    @Autowired
    public RollCallOAuth2UserService(
            MemberIdentityUpsertService upsertService,
            GitHubEmailClient gitHubEmailClient
    ) {
        this.upsertService = upsertService;
        this.gitHubEmailClient = gitHubEmailClient;
    }

    @Override
    public OAuth2User loadUser(OAuth2UserRequest userRequest) throws OAuth2AuthenticationException {
        OAuth2User oauth2User = super.loadUser(userRequest);
        return processLoadedUser(userRequest, oauth2User);
    }

    OAuth2User processLoadedUser(OAuth2UserRequest userRequest, OAuth2User oauth2User) {
        Map<String, Object> attrs = new HashMap<>(oauth2User.getAttributes());

        Object rawId = attrs.get("id");
        String externalId = rawId != null ? String.valueOf(rawId) : null;
        String login = asString(attrs.get("login"));
        String name = asString(attrs.get("name"));
        String avatarUrl = asString(attrs.get("avatar_url"));
        String email = asString(attrs.get("email"));

        if (email == null || email.isBlank()) {
            String accessToken = userRequest.getAccessToken() != null
                    ? userRequest.getAccessToken().getTokenValue()
                    : null;
            // Token used in memory only to resolve primary verified email; never stored.
            email = gitHubEmailClient.fetchPrimaryVerifiedEmail(accessToken).orElse(null);
        }

        return upsertService.upsertGithubUser(externalId, login, name, avatarUrl, email, attrs);
    }

    private static String asString(Object val) {
        return val != null ? val.toString() : null;
    }
}
