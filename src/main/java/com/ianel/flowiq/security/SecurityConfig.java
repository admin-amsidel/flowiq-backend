/*
 * Copyright (c) 2026 IANEL Technologies. All rights reserved.
 * FLOWIQ: internal product of IANEL Technologies.
 */
package com.ianel.flowiq.security;

import com.nimbusds.jose.jwk.source.ImmutableSecret;
import jakarta.servlet.DispatcherType;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.security.web.SecurityFilterChain;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.util.Base64;

/**
 * Who may call what. Stateless: every call carries "Authorization: asd &lt;token&gt;" from POST /api/auth/login. Which
 * menus (and their APIs) each person may use is set in the database (MenuAccessService, @Checkpoint).
 */
@Configuration
public class SecurityConfig {

    private static final String[] EVERY_ROLE = {"OWNER", "ADMIN", "MANAGER", "DEVELOPER", "TESTER", "BRAND"};

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http, UserTokenConverter tokenConverter) throws Exception {
        http
                .csrf(csrf -> csrf.disable())
                .cors(Customizer.withDefaults())
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .httpBasic(basic -> basic.disable())
                .formLogin(form -> form.disable())
                .authorizeHttpRequests(auth -> auth
                        .dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                        .requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()
                        .requestMatchers("/actuator/health/**", "/actuator/info").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/auth/login").permitAll()
                        // reachable with a temporary password too, so the person can replace it
                        .requestMatchers("/api/auth/**").authenticated()
                        // whatever the menu access says, only owners and admins change users and menu access
                        .requestMatchers(HttpMethod.GET, "/api/users/**", "/api/menu-access/**").hasAnyRole(EVERY_ROLE)
                        .requestMatchers("/api/users/**", "/api/menu-access/**").hasAnyRole("OWNER", "ADMIN")
                        .anyRequest().hasAnyRole(EVERY_ROLE))
                .exceptionHandling(e -> e.authenticationEntryPoint(SecurityConfig::sessionEnded))
                .oauth2ResourceServer(rs -> rs
                        .bearerTokenResolver(new AsdTokenResolver())
                        .authenticationEntryPoint(SecurityConfig::sessionEnded)
                        .jwt(jwt -> jwt.jwtAuthenticationConverter(tokenConverter)));
        return http.build();
    }

    /** 401 with a message the web app shows on its sign-in page. */
    private static void sessionEnded(jakarta.servlet.http.HttpServletRequest request, jakarta.servlet.http.HttpServletResponse response,
                                     org.springframework.security.core.AuthenticationException ex) throws java.io.IOException {
        response.setStatus(HttpStatus.UNAUTHORIZED.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.getWriter().write("{\"status\":401,\"error\":\"Your session has ended. Please sign in again.\"}");
    }

    @Bean
    public SecretKey jwtSigningKey(@Value("${app.jwt.secret}") String secret) {
        // base64 (as Render's generated values and the example key are); any other text is used as it is
        byte[] bytes;
        try {
            bytes = Base64.getDecoder().decode(secret.trim());
        } catch (IllegalArgumentException notBase64) {
            bytes = secret.trim().getBytes(StandardCharsets.UTF_8);
        }
        if (bytes.length < 32) {
            throw new IllegalStateException("app.jwt.secret (JWT_SECRET) must be at least 32 bytes: a random base64 value is best");
        }
        return new SecretKeySpec(bytes, "HmacSHA256");
    }

    @Bean
    public JwtEncoder jwtEncoder(SecretKey jwtSigningKey) {
        return new NimbusJwtEncoder(new ImmutableSecret<>(jwtSigningKey));
    }

    @Bean
    public JwtDecoder jwtDecoder(SecretKey jwtSigningKey, @Value("${app.jwt.issuer}") String issuer) {
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withSecretKey(jwtSigningKey).macAlgorithm(MacAlgorithm.HS256).build();
        decoder.setJwtValidator(JwtValidators.createDefaultWithIssuer(issuer));
        return decoder;
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return PasswordEncoderFactories.createDelegatingPasswordEncoder();
    }
}
