package com.ielts.catalog.infrastructure;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Where editor-uploaded audio and figures are written.
 *
 * <p>The same directory the web tier serves {@code /media/} from. It is mounted
 * read-only there and read-write here, so a file can only be added through this
 * endpoint and never by anything reaching the static server.
 */
@ConfigurationProperties(prefix = "ielts.media")
public class MediaStorageProperties {

    private String root = "";

    /** Refused above this. A Listening part is a few megabytes; nothing here is large. */
    private long maxUploadBytes = 32L * 1024 * 1024;

    public boolean isEnabled() {
        return root != null && !root.isBlank();
    }

    public String getRoot() {
        return root;
    }

    public void setRoot(String root) {
        this.root = root;
    }

    public long getMaxUploadBytes() {
        return maxUploadBytes;
    }

    public void setMaxUploadBytes(long maxUploadBytes) {
        this.maxUploadBytes = maxUploadBytes;
    }
}
