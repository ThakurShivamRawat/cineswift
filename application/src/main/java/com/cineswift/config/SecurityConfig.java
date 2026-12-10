package com.cineswift.config;

import com.cineswift.common.exception.ErrorCode;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.authentication.JwtGrantedAuthoritiesConverter;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.AccessDeniedHandler;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;

@Configuration
@EnableWebSecurity
@EnableMethodSecurity
public class SecurityConfig {

    @Bean
    public SecurityFilterChain securityFilterChain(
            HttpSecurity http,
            DatabaseBackedJwtAuthenticationConverter databaseBackedJwtAuthenticationConverter) throws Exception {
        http
                .csrf(AbstractHttpConfigurer::disable)
                .cors(Customizer.withDefaults())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/actuator/health", "/actuator/health/**").permitAll()
                        .requestMatchers("/actuator/metrics", "/actuator/metrics/**").hasRole("ADMIN")
                        .requestMatchers("/actuator", "/actuator/**").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.POST, "/api/auth/login").permitAll()
                        .requestMatchers(HttpMethod.PUT, "/api/auth/password").authenticated()
                        .requestMatchers(HttpMethod.GET, "/api/auth/me").authenticated()
                        .requestMatchers(HttpMethod.POST, "/api/users/register/customer", "/api/users/register/host").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/users/me").hasAnyRole("CUSTOMER", "HOST", "ADMIN")
                        .requestMatchers(HttpMethod.PATCH, "/api/users/me", "/api/users/me/phone-number").hasAnyRole("CUSTOMER", "HOST", "ADMIN")
                        .requestMatchers(HttpMethod.DELETE, "/api/users/me").hasAnyRole("CUSTOMER", "HOST")
                        .requestMatchers(HttpMethod.GET, "/api/users", "/api/users/**").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.PUT, "/api/users/**").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.POST, "/api/users/*/reset-password").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.DELETE, "/api/users/**").hasRole("ADMIN")
                        .requestMatchers("/error").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/theatres/cities", "/api/theatres/nearby", "/api/theatres/*/schedule").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/theatres").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/theatres", "/api/theatres/**", "/api/auditoriums/**", "/api/sections/**", "/api/seats/**").authenticated()
                        .requestMatchers(HttpMethod.POST, "/api/theatres", "/api/theatres/**", "/api/auditoriums/**", "/api/sections/**", "/api/seats/**").hasAnyRole("HOST", "ADMIN")
                        .requestMatchers(HttpMethod.PUT, "/api/theatres/**", "/api/auditoriums/**", "/api/sections/**", "/api/seats/**").hasAnyRole("HOST", "ADMIN")
                        .requestMatchers(HttpMethod.DELETE, "/api/theatres/**", "/api/auditoriums/**", "/api/sections/**", "/api/seats/**").hasAnyRole("HOST", "ADMIN")
                        .requestMatchers("/api/movies/*/posters", "/api/movies/*/posters/**").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.GET, "/api/movies/*/shows").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/movies", "/api/movies/*", "/api/genres", "/api/genres/*", "/api/languages", "/api/languages/*", "/api/certificates", "/api/certificates/*", "/api/projections", "/api/projections/*", "/api/movies/*/projections", "/api/movies/*/releases", "/api/movies/*/releases/*").permitAll()
                        .requestMatchers("/api/admin/**").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.GET, "/api/host/shows/*/occupancy").hasAnyRole("HOST", "ADMIN")
                        .requestMatchers("/api/host/**").hasRole("HOST")
                        .requestMatchers(HttpMethod.GET, "/api/movies/**", "/api/genres/**", "/api/languages/**", "/api/certificates/**", "/api/projections/**").authenticated()
                        .requestMatchers(HttpMethod.POST, "/api/movies", "/api/movies/**", "/api/genres", "/api/genres/**", "/api/languages", "/api/languages/**", "/api/certificates", "/api/certificates/**").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.PUT, "/api/movies/**", "/api/genres/**", "/api/languages/**", "/api/certificates/**").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.DELETE, "/api/movies/**", "/api/genres/**", "/api/languages/**", "/api/certificates/**").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.GET, "/api/schedules", "/api/schedules/**").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/schedules", "/api/schedules/**").hasAnyRole("HOST", "ADMIN")
                        .requestMatchers(HttpMethod.PUT, "/api/schedules/**").hasAnyRole("HOST", "ADMIN")
                        .requestMatchers(HttpMethod.DELETE, "/api/schedules/**").hasAnyRole("HOST", "ADMIN")
                        .requestMatchers(HttpMethod.POST, "/api/projections", "/api/projections/**").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.PUT, "/api/projections/**").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.DELETE, "/api/projections/**").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.GET, "/api/shows", "/api/shows/**").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/shows/*/holds").hasAnyRole("CUSTOMER", "HOST", "ADMIN")
                        .requestMatchers(HttpMethod.DELETE, "/api/shows/*/holds/*").hasAnyRole("CUSTOMER", "HOST", "ADMIN")
                        .requestMatchers(HttpMethod.POST, "/api/shows/*/bookings").hasAnyRole("CUSTOMER", "HOST", "ADMIN")
                        .requestMatchers(HttpMethod.GET, "/api/bookings", "/api/bookings/**").authenticated()
                        .requestMatchers(HttpMethod.PUT, "/api/bookings/*/cancel").hasAnyRole("CUSTOMER", "HOST", "ADMIN")
                        .requestMatchers(HttpMethod.POST, "/api/shows", "/api/shows/**").hasAnyRole("HOST", "ADMIN")
                        .requestMatchers(HttpMethod.PUT, "/api/shows/**").hasAnyRole("HOST", "ADMIN")
                        .requestMatchers(HttpMethod.GET, "/api/tickets/*/verify").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/payments").hasRole("CUSTOMER")
                        .requestMatchers(HttpMethod.POST, "/api/payments/*/simulate").hasAnyRole("CUSTOMER", "ADMIN")
                        .requestMatchers(HttpMethod.GET, "/api/payments/**").authenticated()
                        .requestMatchers(HttpMethod.GET, "/api/tickets/**").authenticated()
                        .anyRequest().authenticated()
                )
                .oauth2ResourceServer(oauth2 -> oauth2
                        .jwt(jwt -> jwt.jwtAuthenticationConverter(databaseBackedJwtAuthenticationConverter))
                        .authenticationEntryPoint(customAuthenticationEntryPoint())
                        .accessDeniedHandler(customAccessDeniedHandler())
                )
                .exceptionHandling(exceptions -> exceptions
                        .authenticationEntryPoint(customAuthenticationEntryPoint())
                        .accessDeniedHandler(customAccessDeniedHandler())
                );

        return http.build();
    }

    @Bean
    public JwtAuthenticationConverter jwtAuthenticationConverter() {
        JwtGrantedAuthoritiesConverter grantedAuthoritiesConverter = new JwtGrantedAuthoritiesConverter();
        grantedAuthoritiesConverter.setAuthoritiesClaimName("role");
        grantedAuthoritiesConverter.setAuthorityPrefix("ROLE_");

        JwtAuthenticationConverter jwtAuthenticationConverter = new JwtAuthenticationConverter();
        jwtAuthenticationConverter.setJwtGrantedAuthoritiesConverter(grantedAuthoritiesConverter);
        return jwtAuthenticationConverter;
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public DaoAuthenticationProvider daoAuthenticationProvider(
            UserDetailsService userDetailsService,
            PasswordEncoder passwordEncoder) {
        DaoAuthenticationProvider provider = new DaoAuthenticationProvider(userDetailsService);
        provider.setPasswordEncoder(passwordEncoder);
        return provider;
    }

    @Bean
    public AuthenticationManager authenticationManager(DaoAuthenticationProvider daoAuthenticationProvider) {
        return new ProviderManager(daoAuthenticationProvider);
    }

    @Bean
    public AuthenticationEntryPoint customAuthenticationEntryPoint() {
        return (request, response, authException) ->
                writeJsonError(response, HttpServletResponse.SC_UNAUTHORIZED, ErrorCode.AUTH_UNAUTHORIZED, "Full authentication is required to access this resource");
    }

    @Bean
    public AccessDeniedHandler customAccessDeniedHandler() {
        return (request, response, accessDeniedException) ->
                writeJsonError(response, HttpServletResponse.SC_FORBIDDEN, ErrorCode.ACCESS_DENIED, "Access is denied");
    }

    private void writeJsonError(HttpServletResponse response, int status, String code, String message) throws IOException {
        response.setStatus(status);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        String body = String.format("{\"code\":\"%s\",\"message\":\"%s\",\"timestamp\":\"%s\"}",
                code, message, Instant.now());
        response.getWriter().write(body);
    }
}
