package com.neobank.audit.config;

import com.neobank.audit.filter.UserHeaderAuthFilter;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

@Configuration
@EnableWebSecurity
@EnableMethodSecurity(prePostEnabled = true)
@RequiredArgsConstructor
public class SecurityConfig {

    private final UserHeaderAuthFilter userHeaderAuthFilter;

    private static final String[] PUBLIC_ENDPOINTS = {
            "/actuator/health",
            "/api-docs/**",
            "/swagger-ui/**",
            "/swagger-ui.html"
    };

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
            .csrf(AbstractHttpConfigurer::disable)
            .sessionManagement(session ->
                session.sessionCreationPolicy(SessionCreationPolicy.STATELESS)
            )
            .authorizeHttpRequests(auth -> auth
                .requestMatchers(PUBLIC_ENDPOINTS).permitAll()
                // Every audit endpoint requires authentication; fine-grained
                // role checks (ADMIN/MANAGER only) are enforced via
                // @PreAuthorize on AuditController itself, since audit logs
                // are sensitive compliance data that ordinary CUSTOMERs
                // should never be able to browse.
                .anyRequest().authenticated()
            )
            .addFilterBefore(userHeaderAuthFilter, UsernamePasswordAuthenticationFilter.class);

        return http.build();
    }
}
