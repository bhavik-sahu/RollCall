package com.rollcall.auth;

import java.io.Serial;
import java.io.Serializable;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.core.user.OAuth2User;

public class RollCallPrincipal implements OAuth2User, Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    private final UUID memberId;
    private final String githubLogin;
    private final String displayName;
    private final String avatarUrl;
    private final String primaryEmail;
    private final Map<String, Object> attributes;

    public RollCallPrincipal(
            UUID memberId,
            String githubLogin,
            String displayName,
            String avatarUrl,
            String primaryEmail,
            Map<String, Object> attributes
    ) {
        this.memberId = memberId;
        this.githubLogin = githubLogin;
        this.displayName = displayName;
        this.avatarUrl = avatarUrl;
        this.primaryEmail = primaryEmail;
        this.attributes = attributes != null ? Collections.unmodifiableMap(attributes) : Map.of();
    }

    public UUID getMemberId() {
        return memberId;
    }

    public String getGithubLogin() {
        return githubLogin;
    }

    public String getDisplayName() {
        return displayName;
    }

    public String getAvatarUrl() {
        return avatarUrl;
    }

    public String getPrimaryEmail() {
        return primaryEmail;
    }

    @Override
    public Map<String, Object> getAttributes() {
        return attributes;
    }

    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
        return List.of(new SimpleGrantedAuthority("ROLE_USER"));
    }

    @Override
    public String getName() {
        return memberId.toString();
    }
}
