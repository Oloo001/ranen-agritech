package com.ranen.ranen.channels;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.web.SecurityFilterChain;

@Configuration
@EnableWebSecurity
public class SecurityConfig {

    @Bean
    SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
        http
                .authorizeHttpRequests(auth -> auth
                        // Doors that stay open. The webhooks check their own secret token.
                        .requestMatchers("/ussd", "/sms/incoming", "/sms/delivery", "/health", "/error").permitAll()
                        // Admin only: staff accounts, and the dev buttons that send SMS.
                        .requestMatchers("/admin/users/**", "/admin/run-advice", "/admin/recover-stale").hasRole("ADMIN")
                        // The rest of /admin: any signed-in staff member.
                        .requestMatchers("/admin/**").hasAnyRole("ADMIN", "REVIEWER")
                        .anyRequest().authenticated())
                .csrf(csrf -> csrf.ignoringRequestMatchers("/ussd", "/sms/incoming", "/sms/delivery"))
                .formLogin(Customizer.withDefaults())
                .logout(Customizer.withDefaults());
        return http.build();
    }
}