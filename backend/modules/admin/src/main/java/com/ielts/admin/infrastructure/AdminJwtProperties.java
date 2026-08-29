package com.ielts.admin.infrastructure;

import com.ielts.security.BearerTokenProperties;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "ielts.admin.jwt")
public class AdminJwtProperties implements BearerTokenProperties {

    private String issuer = "ielts-api";
    private String audience = "ielts-admin";
    private String secretKey = "";
    private int lifetimeMinutes = 60;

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
