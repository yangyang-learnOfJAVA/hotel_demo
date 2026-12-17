package com.hotel.framework.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.hotel.common.core.domain.R;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

import java.nio.charset.StandardCharsets;

/**
 * 统一安全配置。业务模块不要再各自声明 SecurityFilterChain。
 */
@Configuration
@EnableMethodSecurity
@RequiredArgsConstructor
public class SecurityConfig {

    private final JwtAuthFilter jwtAuthFilter;
    private final ObjectMapper objectMapper;

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http.csrf(AbstractHttpConfigurer::disable)
                .cors(Customizer.withDefaults())
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .exceptionHandling(ex -> ex
                        .authenticationEntryPoint((request, response, authException) ->
                                writeJson(response, HttpServletResponse.SC_UNAUTHORIZED, "登录已失效，请重新登录"))
                        .accessDeniedHandler((request, response, accessDeniedException) ->
                                writeJson(response, HttpServletResponse.SC_FORBIDDEN, "没有权限执行此操作")))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(
                                "/api/health",
                                "/api/system/auth/login",
                                "/api/system/auth/register",
                                "/api/system/auth/reset",
                                "/doc.html",
                                "/webjars/**",
                                "/v3/api-docs/**",
                                "/swagger-ui/**",
                                "/swagger-ui.html",
                                "/files/**"
                        ).permitAll()
                        .requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()
                        .requestMatchers("/api/system/auth/me", "/api/system/auth/password").authenticated()
                        .requestMatchers("/api/system/**", "/api/master/**", "/api/integration/**").hasRole("ADMIN")
                        .requestMatchers("/api/purchase/requisitions/events",
                                "/api/purchase/emergency/**")
                            .hasAnyRole("ADMIN", "BUYER", "KITCHEN", "WAREHOUSE")
                        .requestMatchers("/api/purchase/requisitions/**").hasAnyRole("ADMIN", "BUYER", "KITCHEN")
                        .requestMatchers("/api/purchase/**").hasAnyRole("ADMIN", "BUYER")
                        .requestMatchers(HttpMethod.GET, "/api/inventory/stocks", "/api/inventory/applies/**")
                            .hasAnyRole("APPLICANT", "ADMIN", "WAREHOUSE")
                        .requestMatchers(HttpMethod.POST, "/api/inventory/applies")
                            .hasRole("APPLICANT")
                        .requestMatchers(HttpMethod.PATCH, "/api/inventory/applies/*/approval")
                            .hasAnyRole("ADMIN", "WAREHOUSE")
                        .requestMatchers("/api/inventory/applies/**").hasAnyRole("APPLICANT", "ADMIN", "WAREHOUSE")
                        .requestMatchers("/api/inventory/**").hasAnyRole("ADMIN", "WAREHOUSE")
                        .anyRequest().denyAll())
                .addFilterBefore(jwtAuthFilter, UsernamePasswordAuthenticationFilter.class);
        return http.build();
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    private void writeJson(HttpServletResponse response, int status, String msg) throws java.io.IOException {
        response.setStatus(status);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        objectMapper.writeValue(response.getWriter(), R.fail(status, msg));
    }
}
