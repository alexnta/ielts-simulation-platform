package com.ielts.api;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * The single deployable. Every bounded module lives under {@code com.ielts},
 * so one component scan composes them; modules never reference each other
 * directly, only integration events carried through the outbox.
 */
@SpringBootApplication(scanBasePackages = "com.ielts")
@ConfigurationPropertiesScan("com.ielts")
@EntityScan(basePackages = "com.ielts")
@EnableJpaRepositories(basePackages = "com.ielts")
@EnableScheduling
public class IeltsApiApplication {

    public static void main(String[] args) {
        SpringApplication.run(IeltsApiApplication.class, args);
    }
}
