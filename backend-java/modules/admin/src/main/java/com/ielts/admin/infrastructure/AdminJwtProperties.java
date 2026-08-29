package com.ielts.admin.infrastructure;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "ielts.admin.jwt")
public class AdminJwtProperties {

    private String issuer = "ielts-api";
    private String audience = "ielts-admin";
    private String secretKey = "";
    private int lifetimeMinutes = 60;

    public String getIssuer() {
        return issuer;
    }

    public void setIssuer(String issuer) {
        this.issuer = issuer;
    }

    public String getAudience() {
        return audience;
    }

    public void setAudience(String audience) {
        this.audience = audience;
    }

    public String getSecretKey() {
        return secretKey;
    }

    public void setSecretKey(String secretKey) {
        this.secretKey = secretKey;
    }

    public int getLifetimeMinutes() {
        return lifetimeMinutes;
    }

    public void setLifetimeMinutes(int lifetimeMinutes) {
        this.lifetimeMinutes = lifetimeMinutes;
    }
}
