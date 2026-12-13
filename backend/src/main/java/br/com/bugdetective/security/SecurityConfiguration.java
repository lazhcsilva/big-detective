package br.com.bugdetective.security;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.web.SecurityFilterChain;

@Configuration
public class SecurityConfiguration {
    @Bean
    SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
        String analyses = "/api/v1/investigations/*/stack-traces/*/analyses";
        return http.authorizeHttpRequests(auth -> auth
                .requestMatchers(HttpMethod.GET, "/actuator/health", "/swagger-ui.html",
                        "/swagger-ui/**", "/v3/api-docs/**").permitAll()
                .requestMatchers(HttpMethod.GET, "/api/v1/csrf", "/api/v1/projects", "/api/v1/projects/*").permitAll()
                .requestMatchers(HttpMethod.POST, "/api/v1/projects").permitAll()
                .requestMatchers(HttpMethod.PUT, "/api/v1/projects/*").permitAll()
                .requestMatchers(HttpMethod.DELETE, "/api/v1/projects/*").permitAll()
                .requestMatchers(HttpMethod.GET, "/api/v1/projects/*/versions", "/api/v1/projects/*/versions/*").permitAll()
                .requestMatchers(HttpMethod.POST, "/api/v1/projects/*/versions", "/api/v1/projects/*/versions/git").permitAll()
                .requestMatchers(HttpMethod.GET, "/api/v1/investigations", "/api/v1/investigations/*").permitAll()
                .requestMatchers(HttpMethod.POST, "/api/v1/investigations").permitAll()
                .requestMatchers(HttpMethod.PUT, "/api/v1/investigations/*").permitAll()
                .requestMatchers(HttpMethod.PATCH, "/api/v1/investigations/*/status").permitAll()
                .requestMatchers(HttpMethod.DELETE, "/api/v1/investigations/*").permitAll()
                .requestMatchers(HttpMethod.GET, "/api/v1/investigations/*/stack-traces",
                        "/api/v1/investigations/*/stack-traces/*").permitAll()
                .requestMatchers(HttpMethod.POST, "/api/v1/investigations/*/stack-traces").permitAll()
                .requestMatchers(HttpMethod.POST, analyses).permitAll()
                .requestMatchers(HttpMethod.GET, analyses, analyses + "/*", analyses + "/*/frames",
                        analyses + "/*/frames/*/source").permitAll()
                .requestMatchers(HttpMethod.GET, "/api/v1/dashboard").permitAll()
                .requestMatchers(HttpMethod.GET, "/api/v1/investigations/*/context").permitAll()
                .anyRequest().denyAll()).build();
    }
}
