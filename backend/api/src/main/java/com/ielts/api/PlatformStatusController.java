package com.ielts.api;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Infrastructure endpoints. The response bodies are part of the API contract the
 * SPA and the .NET host share, so the field names and order are fixed.
 */
@RestController
public class PlatformStatusController {

    public record PlatformStatus(String status, String deployment) {
    }

    public record VersionInfo(String service, String version) {
    }

    /** What the SPA measures its countdown against. */
    public record ServerTime(OffsetDateTime serverNowUtc) {
    }

    @GetMapping("/api/status")
    public ResponseEntity<PlatformStatus> status() {
        return ResponseEntity.ok(new PlatformStatus("modular-monolith-skeleton", "single-api"));
    }

    /**
     * The clock the timer is drawn from. A candidate's machine can be minutes out
     * — and some are — so the SPA measures the difference against this and
     * corrects the countdown, rather than trusting the browser and showing
     * someone less time than they have. Cheap on purpose: it is called on a
     * schedule and on every reconnect, and it carries nothing else.
     */
    @GetMapping("/api/time")
    public ResponseEntity<ServerTime> time() {
        return ResponseEntity.ok(new ServerTime(OffsetDateTime.now(ZoneOffset.UTC)));
    }

    @GetMapping("/version")
    public ResponseEntity<VersionInfo> version() {
        return ResponseEntity.ok(new VersionInfo("api", "0.1.0"));
    }
}
