package com.ielts.candidate.infrastructure;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Password reset by email.
 *
 * <p>Off unless a mail host and a base URL are configured, on the same footing
 * as Google sign-in: the SPA is told, draws no link, and the endpoint does
 * nothing. A reset flow that cannot send the email is worse than none, because
 * it tells a candidate to check an inbox that will stay empty.
 */
@ConfigurationProperties(prefix = "ielts.candidate.password-reset")
public class CandidateResetProperties {

    /** Where the link in the email points, e.g. https://ielts.example.org */
    private String siteUrl = "";

    /** Who the email comes from. */
    private String fromAddress = "";

    /** Short: a link left in an inbox is a standing key to the account. */
    private int lifetimeMinutes = 60;

    private boolean enabled = false;

    public boolean isUsable() {
        return enabled && !siteUrl.isBlank() && !fromAddress.isBlank();
    }

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public String getSiteUrl() {
        return siteUrl;
    }

    public void setSiteUrl(String siteUrl) {
        this.siteUrl = siteUrl;
    }

    public String getFromAddress() {
        return fromAddress;
    }

    public void setFromAddress(String fromAddress) {
        this.fromAddress = fromAddress;
    }

    public int getLifetimeMinutes() {
        return lifetimeMinutes;
    }

    public void setLifetimeMinutes(int lifetimeMinutes) {
        this.lifetimeMinutes = lifetimeMinutes;
    }
}
