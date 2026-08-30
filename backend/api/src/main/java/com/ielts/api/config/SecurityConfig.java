package com.ielts.api.config;

import com.ielts.admin.infrastructure.AdminJwtAuthenticationFilter;
import com.ielts.candidate.infrastructure.CandidateJwtAuthenticationFilter;
import jakarta.servlet.http.HttpServletResponse;
import java.time.Duration;
import java.util.List;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.authentication.AuthenticationTrustResolver;
import org.springframework.security.authentication.AuthenticationTrustResolverImpl;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

/**
 * Authentication is wired here; authorisation is not. Each module declares what
 * its own endpoints require with {@code @PreAuthorize}, the way the .NET host
 * declares it per endpoint with {@code RequireAuthorization}.
 */
@Configuration
@EnableMethodSecurity
public class SecurityConfig {

    @Bean
    SecurityFilterChain securityFilterChain(
            HttpSecurity http,
            AdminJwtAuthenticationFilter adminTokens,
            CandidateJwtAuthenticationFilter candidateTokens,
            CorsProperties cors) throws Exception {
        return http
                .csrf(csrf -> csrf.disable())
                .cors(configurer -> configurer.configurationSource(corsConfigurationSource(cors)))
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                // Every path is open at this level: method security is what actually
                // guards the admin endpoints, so a missing annotation cannot be
                // masked by a broad path rule here.
                .authorizeHttpRequests(auth -> auth.anyRequest().permitAll())
                // Two audiences, one chain. Each filter ignores a token addressed
                // to the other, so a candidate token can never authenticate as staff.
                .addFilterBefore(adminTokens, UsernamePasswordAuthenticationFilter.class)
                .addFilterBefore(candidateTokens, UsernamePasswordAuthenticationFilter.class)
                // Answer with a bare status and no body, as the .NET host does. The
                // container default would forward to /error and return a body whose
                // "error" field means something else entirely to the SPA.
                .exceptionHandling(exceptions -> exceptions
                        .authenticationEntryPoint((request, response, ex) ->
                                response.setStatus(HttpServletResponse.SC_UNAUTHORIZED))
                        .accessDeniedHandler((request, response, ex) ->
                                // A caller who never presented a token gets 401, not 403:
                                // the request is unauthenticated, not forbidden.
                                response.setStatus(isAnonymous()
                                        ? HttpServletResponse.SC_UNAUTHORIZED
                                        : HttpServletResponse.SC_FORBIDDEN)))
                .build();
    }

    private static final AuthenticationTrustResolver TRUST_RESOLVER = new AuthenticationTrustResolverImpl();

    private static boolean isAnonymous() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        return authentication == null || TRUST_RESOLVER.isAnonymous(authentication);
    }

    /**
     * No origin is allowed unless one is named. The SPA is served by the same
     * host that proxies {@code /api}, and so is the dev server, so nothing that
     * should work is cross-origin — while allowing every origin would let any
     * page a candidate visits call this API from their browser and read what
     * comes back. A deployment that really does serve the SPA from elsewhere
     * lists that origin explicitly.
     */
    private CorsConfigurationSource corsConfigurationSource(CorsProperties properties) {
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        if (properties.getAllowedOrigins().isEmpty()) {
            return source;
        }

        CorsConfiguration configuration = new CorsConfiguration();
        configuration.setAllowedOrigins(properties.getAllowedOrigins());
        configuration.setAllowedMethods(List.of("GET", "POST", "PUT", "DELETE", "OPTIONS"));
        configuration.setAllowedHeaders(List.of("Authorization", "Content-Type"));
        configuration.setMaxAge(Duration.ofHours(1));
        source.registerCorsConfiguration("/**", configuration);
        return source;
    }
}
