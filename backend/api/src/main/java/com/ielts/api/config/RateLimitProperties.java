package com.ielts.api.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "ielts.rate-limiting")
public class RateLimitProperties {

    /**
     * Per caller per minute. Generous, because a NATed classroom is one caller:
     * this is sized to stop a script without ever getting in a class's way.
     */
    private int publicApiPermitLimit = 1200;

    /** Per caller per minute. Tight: this is what makes password guessing slow. */
    private int adminLoginPermitLimit = 10;

    /**
     * Header naming the real client when the API sits behind a reverse proxy
     * (X-Forwarded-For). Empty means count the socket address, which is right
     * whenever the API is reachable directly - a caller can set any header they
     * like, so trusting one is only safe where a proxy overwrites it.
     */
    private String clientAddressHeader = "";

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

    public String getClientAddressHeader() {
        return clientAddressHeader;
    }

    public void setClientAddressHeader(String clientAddressHeader) {
        this.clientAddressHeader = clientAddressHeader;
    }
}
