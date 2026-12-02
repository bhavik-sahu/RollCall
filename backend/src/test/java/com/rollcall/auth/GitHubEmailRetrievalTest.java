package com.rollcall.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.rollcall.member.Member;
import com.rollcall.member.MemberIdentity;
import com.rollcall.member.MemberIdentityRepository;
import com.rollcall.member.MemberRepository;
import java.lang.reflect.Proxy;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.userinfo.OAuth2UserRequest;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.OAuth2AccessToken;
import org.springframework.security.oauth2.core.user.DefaultOAuth2User;
import org.springframework.security.oauth2.core.user.OAuth2User;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

class GitHubEmailRetrievalTest {

    @Test
    void gitHubEmailClientPicksPrimaryVerifiedEmail() {
        RestClient.Builder builder = RestClient.builder().baseUrl("https://api.github.com/user/emails");
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        GitHubEmailClient client = new GitHubEmailClient(builder.build());

        server.expect(requestTo("https://api.github.com/user/emails"))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer gh-token-123"))
                .andRespond(withSuccess("""
                        [
                          {"email": "unverified@acme.dev", "primary": true, "verified": false},
                          {"email": "secondary@acme.dev", "primary": false, "verified": true},
                          {"email": "primary@acme.dev", "primary": true, "verified": true}
                        ]
                        """, MediaType.APPLICATION_JSON));

        Optional<String> result = client.fetchPrimaryVerifiedEmail("gh-token-123");
        assertThat(result).contains("primary@acme.dev");
        server.verify();
    }

    @Test
    void gitHubEmailClientReturnsEmptyWhenNoPrimaryVerifiedEmailExists() {
        RestClient.Builder builder = RestClient.builder().baseUrl("https://api.github.com/user/emails");
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        GitHubEmailClient client = new GitHubEmailClient(builder.build());

        server.expect(requestTo("https://api.github.com/user/emails"))
                .andRespond(withSuccess("""
                        [
                          {"email": "unverified@acme.dev", "primary": true, "verified": false},
                          {"email": "secondary@acme.dev", "primary": false, "verified": true}
                        ]
                        """, MediaType.APPLICATION_JSON));

        Optional<String> result = client.fetchPrimaryVerifiedEmail("gh-token-123");
        assertThat(result).isEmpty();
        server.verify();
    }

    @Test
    void gitHubEmailClientReturnsEmptyOnHttpFailure() {
        RestClient.Builder builder = RestClient.builder().baseUrl("https://api.github.com/user/emails");
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        GitHubEmailClient client = new GitHubEmailClient(builder.build());

        server.expect(requestTo("https://api.github.com/user/emails"))
                .andRespond(withServerError());

        Optional<String> result = client.fetchPrimaryVerifiedEmail("gh-token-123");
        assertThat(result).isEmpty();
        server.verify();
    }

    @Test
    void oAuth2UserServiceFetchesPrimaryVerifiedEmailWhenProfileEmailIsNull() {
        RestClient.Builder builder = RestClient.builder().baseUrl("https://api.github.com/user/emails");
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        GitHubEmailClient emailClient = new GitHubEmailClient(builder.build());
        RollCallOAuth2UserService service = new RollCallOAuth2UserService(inMemoryUpsertService(), emailClient);

        server.expect(requestTo("https://api.github.com/user/emails"))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer secret-login-token"))
                .andRespond(withSuccess("""
                        [{"email": "alice@acme.dev", "primary": true, "verified": true}]
                        """, MediaType.APPLICATION_JSON));

        OAuth2UserRequest request = buildUserRequest("secret-login-token");
        Map<String, Object> attrs = new HashMap<>();
        attrs.put("id", 42);
        attrs.put("login", "alice");
        attrs.put("name", "Alice");
        attrs.put("avatar_url", "https://img");
        attrs.put("email", null);
        OAuth2User rawUser = new DefaultOAuth2User(List.of(new SimpleGrantedAuthority("ROLE_USER")), attrs, "id");

        OAuth2User result = service.processLoadedUser(request, rawUser);

        assertThat(((RollCallPrincipal) result).getPrimaryEmail()).isEqualTo("alice@acme.dev");
        server.verify();
    }

    @Test
    void oAuth2UserServiceContinuesWithNullEmailWhenFallbackFails() {
        RestClient.Builder builder = RestClient.builder().baseUrl("https://api.github.com/user/emails");
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        GitHubEmailClient emailClient = new GitHubEmailClient(builder.build());
        RollCallOAuth2UserService service = new RollCallOAuth2UserService(inMemoryUpsertService(), emailClient);

        server.expect(requestTo("https://api.github.com/user/emails"))
                .andRespond(withServerError());

        OAuth2UserRequest request = buildUserRequest("secret-login-token");
        Map<String, Object> attrs = new HashMap<>();
        attrs.put("id", 43);
        attrs.put("login", "bob");
        attrs.put("name", "Bob");
        attrs.put("email", null);
        OAuth2User rawUser = new DefaultOAuth2User(List.of(new SimpleGrantedAuthority("ROLE_USER")), attrs, "id");

        OAuth2User result = service.processLoadedUser(request, rawUser);

        assertThat(((RollCallPrincipal) result).getPrimaryEmail()).isNull();
        server.verify();
    }

    @Test
    void oAuth2UserServiceSkipsEmailsEndpointWhenProfileEmailIsPresent() {
        RestClient.Builder builder = RestClient.builder().baseUrl("https://api.github.com/user/emails");
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        GitHubEmailClient emailClient = new GitHubEmailClient(builder.build());
        RollCallOAuth2UserService service = new RollCallOAuth2UserService(inMemoryUpsertService(), emailClient);

        OAuth2UserRequest request = buildUserRequest("secret-login-token");
        Map<String, Object> attrs = new HashMap<>();
        attrs.put("id", 44);
        attrs.put("login", "carol");
        attrs.put("name", "Carol");
        attrs.put("email", "carol@acme.dev");
        OAuth2User rawUser = new DefaultOAuth2User(List.of(new SimpleGrantedAuthority("ROLE_USER")), attrs, "id");

        OAuth2User result = service.processLoadedUser(request, rawUser);

        assertThat(((RollCallPrincipal) result).getPrimaryEmail()).isEqualTo("carol@acme.dev");
        server.verify();
    }

    private static MemberIdentityUpsertService inMemoryUpsertService() {
        Map<UUID, Member> members = new HashMap<>();
        Map<String, MemberIdentity> identities = new HashMap<>();

        MemberRepository memberRepo = (MemberRepository) Proxy.newProxyInstance(
                MemberRepository.class.getClassLoader(),
                new Class<?>[]{MemberRepository.class},
                (proxy, method, args) -> {
                    if ("save".equals(method.getName())) {
                        Member m = (Member) args[0];
                        members.put(m.getId(), m);
                        return m;
                    }
                    if ("findById".equals(method.getName())) {
                        return Optional.ofNullable(members.get((UUID) args[0]));
                    }
                    throw new UnsupportedOperationException(method.getName());
                }
        );

        MemberIdentityRepository identityRepo = (MemberIdentityRepository) Proxy.newProxyInstance(
                MemberIdentityRepository.class.getClassLoader(),
                new Class<?>[]{MemberIdentityRepository.class},
                (proxy, method, args) -> {
                    if ("findByProviderAndExternalId".equals(method.getName())) {
                        return Optional.ofNullable(identities.get(args[0] + ":" + args[1]));
                    }
                    if ("save".equals(method.getName())) {
                        MemberIdentity id = (MemberIdentity) args[0];
                        identities.put(id.getProvider() + ":" + id.getExternalId(), id);
                        return id;
                    }
                    throw new UnsupportedOperationException(method.getName());
                }
        );

        return new MemberIdentityUpsertService(memberRepo, identityRepo);
    }

    private static OAuth2UserRequest buildUserRequest(String tokenValue) {
        ClientRegistration registration = ClientRegistration.withRegistrationId("github")
                .clientId("client-id")
                .clientSecret("client-secret")
                .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
                .redirectUri("{baseUrl}/login/oauth2/code/{registrationId}")
                .authorizationUri("https://github.com/login/oauth/authorize")
                .tokenUri("https://github.com/login/oauth/access_token")
                .userInfoUri("https://api.github.com/user")
                .userNameAttributeName("id")
                .build();
        OAuth2AccessToken token = new OAuth2AccessToken(
                OAuth2AccessToken.TokenType.BEARER,
                tokenValue,
                Instant.now(),
                Instant.now().plusSeconds(3600)
        );
        return new OAuth2UserRequest(registration, token);
    }
}
