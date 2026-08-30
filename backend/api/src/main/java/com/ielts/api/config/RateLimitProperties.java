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
     * Per caller per minute, for candidate sign-in and registration. Tight for
     * the same reason as the staff limit: an account with a password behind it
     * is worth guessing at, and the public limit is nowhere near slow enough to
     * make that pointless. Looser than the staff one only because a classroom
     * shares an address and a room full of people do sign in at once.
     */
    private int signInPermitLimit = 15;

    /**
     * Header naming the real client when the API sits behind a reverse proxy
     * (X-Forwarded-For). Empty means count the socket address, which is right
     * whenever the API is reachable directly - a caller can set any header they
     * like, so trusting one is only safe where a proxy overwrites it.
     */
    private String clientAddressHeader = "";

    /**
     * How many proxies append to that header between the client and this process.
     * The caller's address is read that many entries from the right, not from the
     * left: a client can put anything at the front of the chain, and every proxy
     * in front of this one appends rather than replaces, so counting back from
     * the end lands on the address a proxy actually observed.
     */
    private int trustedProxyHops = 1;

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

    public int getTrustedProxyHops() {
        return trustedProxyHops;
    }

    public void setTrustedProxyHops(int trustedProxyHops) {
        this.trustedProxyHops = trustedProxyHops;
    }

    public int getSignInPermitLimit() {
        return signInPermitLimit;
    }

    public void setSignInPermitLimit(int signInPermitLimit) {
        this.signInPermitLimit = signInPermitLimit;
    }

    public String getClientAddressHeader() {
        return clientAddressHeader;
    }

    public void setClientAddressHeader(String clientAddressHeader) {
        this.clientAddressHeader = clientAddressHeader;
    }
}
