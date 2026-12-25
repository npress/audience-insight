package com.example.videofeedback.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.provisioning.InMemoryUserDetailsManager;
import org.springframework.security.web.SecurityFilterChain;

/**
 * Operator authentication for the HTTP API. Platform OAuth tokens are not part of this login: they
 * are resolved per channel only when a publisher executes an action.
 */
@Configuration
@EnableWebSecurity
public class SecurityConfiguration {

    private static final Logger log = LoggerFactory.getLogger(SecurityConfiguration.class);

    @Bean
    SecurityFilterChain apiSecurity(HttpSecurity http, AppProperties properties) throws Exception {
        // Stateless Basic auth uses no browser session or cookies, so CSRF tokens do not apply.
        http.csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(session ->
                        session.sessionCreationPolicy(SessionCreationPolicy.STATELESS));
        if (!properties.getSecurity().isEnabled()) {
            log.warn("HTTP API security is disabled. Set APP_SECURITY_ENABLED=true in production.");
            http.authorizeHttpRequests(auth -> auth.anyRequest().permitAll());
        } else {
            http.authorizeHttpRequests(auth -> auth
                            .requestMatchers("/actuator/health", "/actuator/health/**",
                                    "/api/oauth/*/callback", "/error").permitAll()
                            .anyRequest().authenticated())
                    .httpBasic(Customizer.withDefaults());
        }
        return http.build();
    }

    @Bean
    PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    /**
     * Uses configured operator credentials when present. With no password, Spring Boot's generated
     * user remains in effect; the generated password is logged once at startup by Spring Security.
     */
    @Bean
    @ConditionalOnExpression("'${app.security.password:}' != ''")
    UserDetailsService operatorDetails(AppProperties properties, PasswordEncoder encoder) {
        return new InMemoryUserDetailsManager(User
                .withUsername(properties.getSecurity().getUsername())
                .password(encoder.encode(properties.getSecurity().getPassword()))
                .roles("OPERATOR")
                .build());
    }
}
