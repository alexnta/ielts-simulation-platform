package com.ielts.candidate.infrastructure;

import com.ielts.security.BearerTokenProperties;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "ielts.candidate.jwt")
public class CandidateJwtProperties implements BearerTokenProperties {

    private String issuer = "ielts-api";

    /** Its own audience, so a candidate token is never mistaken for a staff one. */
    private String audience = "ielts-candidate";

    private String secretKey = "";

    /** Longer than the console's: a sitting can run three hours. */
    private int lifetimeMinutes = 720;

    @Override
    public String getIssuer() {
        return issuer;
    }

    public void setIssuer(String issuer) {
        this.issuer = issuer;
    }

    @Override
    public String getAudience() {
        return audience;
    }

    public void setAudience(String audience) {
        this.audience = audience;
    }

    @Override
    public String getSecretKey() {
        return secretKey;
    }

    public void setSecretKey(String secretKey) {
        this.secretKey = secretKey;
    }

    @Override
    public int getLifetimeMinutes() {
        return lifetimeMinutes;
    }

    public void setLifetimeMinutes(int lifetimeMinutes) {
        this.lifetimeMinutes = lifetimeMinutes;
    }
}
