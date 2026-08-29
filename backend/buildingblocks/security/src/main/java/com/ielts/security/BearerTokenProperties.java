package com.ielts.security;

/** What a module needs to issue and check its own bearer tokens. */
public interface BearerTokenProperties {

    String getIssuer();

    /** Separates one audience of token from another: a candidate token is not a staff token. */
    String getAudience();

    String getSecretKey();

    int getLifetimeMinutes();
}
