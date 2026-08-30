package com.ielts.candidate.infrastructure;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Google sign-in. Without a client id the feature is simply off: the SPA is told
 * so and draws no button, and the endpoint refuses every request rather than
 * accepting tokens it cannot check an audience against.
 */
@ConfigurationProperties(prefix = "ielts.candidate.google")
public class CandidateGoogleProperties {

    /** The OAuth client id from Google Cloud Console. Public by design. */
    private String clientId = "";

    /** Where Google publishes the keys its id tokens are signed with. */
    private String jwksUri = "https://www.googleapis.com/oauth2/v3/certs";

    /** How long a fetched key set is trusted before it is fetched again. */
    private int jwksCacheMinutes = 60;

    public boolean isEnabled() {
        return clientId != null && !clientId.isBlank();
    }

    public String getClientId() {
        return clientId;
    }

    public void setClientId(String clientId) {
        this.clientId = clientId;
    }

    public String getJwksUri() {
        return jwksUri;
    }

    public void setJwksUri(String jwksUri) {
        this.jwksUri = jwksUri;
    }

    public int getJwksCacheMinutes() {
        return jwksCacheMinutes;
    }

    public void setJwksCacheMinutes(int jwksCacheMinutes) {
        this.jwksCacheMinutes = jwksCacheMinutes;
    }
}
