package com.rollcall.github;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties(prefix = "github")
public record GitHubProperties(
        @NotBlank String apiBaseUrl,
        @NotBlank String webBaseUrl,
        @Valid App app
) {
    public record App(
            @NotBlank String id,
            @NotBlank String slug,
            @NotBlank String clientId,
            @NotBlank String clientSecret,
            @NotBlank String privateKeyBase64,
            @NotBlank String webhookSecret
    ) {
    }
}
