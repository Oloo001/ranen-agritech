package com.ranen.ranen.channels;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.provisioning.InMemoryUserDetailsManager;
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
                        // Everything else, including all of /admin, needs a login.
                        .anyRequest().authenticated())
                // Africa's Talking cannot send Spring's CSRF code, so these three are exempt.
                .csrf(csrf -> csrf.ignoringRequestMatchers("/ussd", "/sms/incoming", "/sms/delivery"))
                //.formLogin(form -> form.loginPage("/login").permitAll())
                .formLogin(Customizer.withDefaults())
                .logout(Customizer.withDefaults());
        return http.build();
    }

    @Bean
    PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    // One admin from settings. A users table with roles comes later.
    @Bean
    UserDetailsService users(@Value("${admin.username:admin}") String username,
                             @Value("${admin.password:}") String password,
                             PasswordEncoder encoder) {
        if (password.isBlank()) {
            return new InMemoryUserDetailsManager();   // no password set: nobody can log in
        }
        return new InMemoryUserDetailsManager(
                User.withUsername(username).password(encoder.encode(password)).roles("ADMIN").build());
    }
}
