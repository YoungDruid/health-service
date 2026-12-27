package com.example.health;

import com.example.health.repository.UserRepository;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.userdetails.*;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;

@Configuration
public class SecurityConfig {
    @Bean
    BCryptPasswordEncoder encoder() {
        return new BCryptPasswordEncoder(12);
    }

    @Bean
    UserDetailsService accounts(UserRepository users) {
        return username -> users.findByUsername(username)
                .filter(user -> user.getPasswordHash() != null)
                .map(user -> User.withUsername(user.getId().toString())
                        .password(user.getPasswordHash()).roles("USER").build())
                .orElseThrow(() -> new UsernameNotFoundException("Unknown account"));
    }

    @Bean
    SecurityFilterChain security(HttpSecurity http) throws Exception {
        return http.authorizeHttpRequests(rules -> rules
                        .dispatcherTypeMatchers(jakarta.servlet.DispatcherType.ERROR).permitAll()
                        .requestMatchers("/health", "/health/", "/api/auth/csrf", "/api/auth/register").permitAll()
                        .requestMatchers("/api/profile", "/api/profile/*").authenticated()
                        .anyRequest().denyAll())
                .requestCache(cache -> cache.disable())
                .exceptionHandling(errors -> errors.authenticationEntryPoint((req, res, ex) -> res.setStatus(401)))
                .formLogin(login -> login.loginProcessingUrl("/api/auth/login")
                        .successHandler((req, res, auth) -> res.setStatus(204))
                        .failureHandler((req, res, ex) -> res.setStatus(401)).permitAll())
                .logout(logout -> logout.logoutUrl("/api/auth/logout")
                        .invalidateHttpSession(true)
                        .logoutSuccessHandler((req, res, auth) -> {
                            var cookie = new jakarta.servlet.http.Cookie("PROFILESESSION", "");
                            cookie.setPath("/api");
                            cookie.setHttpOnly(true);
                            cookie.setSecure(req.isSecure());
                            cookie.setMaxAge(0);
                            res.addCookie(cookie);
                            res.setStatus(204);
                        }))
                .build();
    }
}
