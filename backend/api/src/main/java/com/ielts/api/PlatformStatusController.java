package com.ielts.api;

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

    @GetMapping("/api/status")
    public ResponseEntity<PlatformStatus> status() {
        return ResponseEntity.ok(new PlatformStatus("modular-monolith-skeleton", "single-api"));
    }

    @GetMapping("/version")
    public ResponseEntity<VersionInfo> version() {
        return ResponseEntity.ok(new VersionInfo("api", "0.1.0"));
    }
}
