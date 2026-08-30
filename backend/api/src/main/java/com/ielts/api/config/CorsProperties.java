package com.ielts.api.config;

import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Which other origins a browser may call this API from.
 *
 * <p>Empty by default, and empty is the normal deployment: the SPA is served by
 * the same nginx that proxies {@code /api}, and the dev server proxies it too,
 * so nothing legitimate is cross-origin. Allowing every origin would let any page
 * on the internet call this API from a visitor's browser and read the answer.
 */
@ConfigurationProperties(prefix = "ielts.cors")
public class CorsProperties {

    /** Exact origins, e.g. {@code https://ielts.example.org}. Never a wildcard. */
    private List<String> allowedOrigins = List.of();

    public List<String> getAllowedOrigins() {
        return allowedOrigins;
    }

    public void setAllowedOrigins(List<String> allowedOrigins) {
        this.allowedOrigins = allowedOrigins == null ? List.of() : allowedOrigins;
    }
}
