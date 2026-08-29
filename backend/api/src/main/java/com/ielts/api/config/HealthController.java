package com.ielts.api.config;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Liveness and readiness on the paths the container health check and the compose
 * file already use. Actuator serves richer health at /actuator/health; these two
 * keep the plain-text "Healthy" contract the .NET host answers with.
 */
@RestController
public class HealthController {

    @GetMapping(value = "/health/live", produces = MediaType.TEXT_PLAIN_VALUE)
    public String live() {
        return "Healthy";
    }

    @GetMapping(value = "/health/ready", produces = MediaType.TEXT_PLAIN_VALUE)
    public String ready() {
        return "Healthy";
    }
}
