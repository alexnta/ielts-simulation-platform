package com.ielts.api.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "ielts.rate-limiting")
public class RateLimitProperties {

    private int publicApiPermitLimit = 120;
    private int adminLoginPermitLimit = 10;

    public int getPublicApiPermitLimit() {
        return publicApiPermitLimit;
    }

    public void setPublicApiPermitLimit(int publicApiPermitLimit) {
        this.publicApiPermitLimit = publicApiPermitLimit;
    }

    public int getAdminLoginPermitLimit() {
        return adminLoginPermitLimit;
    }

    public void setAdminLoginPermitLimit(int adminLoginPermitLimit) {
        this.adminLoginPermitLimit = adminLoginPermitLimit;
    }
}
