package com.ielts.api.config;

import com.ielts.contracts.PlatformJson;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.databind.JacksonModule;

@Configuration
public class JsonConfig {

    /**
     * Gives HTTP responses the same instant format the stored documents use, so a
     * document handed to a client verbatim is spelled like the fields around it.
     */
    @Bean
    JacksonModule platformTimestamps() {
        return PlatformJson.timestampModule();
    }
}
