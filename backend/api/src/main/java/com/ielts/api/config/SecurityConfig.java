package com.ielts.api.config;

import com.ielts.admin.infrastructure.AdminJwtAuthenticationFilter;
import com.ielts.candidate.infrastructure.CandidateJwtAuthenticationFilter;
import jakarta.servlet.http.HttpServletResponse;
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
            CandidateJwtAuthenticationFilter candidateTokens) throws Exception {
        return http
                .csrf(csrf -> csrf.disable())
                .cors(cors -> cors.configurationSource(corsConfigurationSource()))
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

    private CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration configuration = new CorsConfiguration();
        configuration.setAllowedOriginPatterns(List.of("*"));
        configuration.setAllowedMethods(List.of("*"));
        configuration.setAllowedHeaders(List.of("*"));

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", configuration);
        return source;
    }
}
