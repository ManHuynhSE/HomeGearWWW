package iuh.fit.demoprj.config;

import iuh.fit.demoprj.service.AccountUserDetailsService;
import org.springframework.context.annotation.*;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.AuthenticationSuccessHandler;
import jakarta.servlet.http.HttpServletResponse;

@Configuration
@EnableMethodSecurity
public class SecurityConfig {
    //BCrypt
    @Bean
    PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    // Redirect users to the appropriate page based on their roles after successful authentication.
    @Bean
    AuthenticationSuccessHandler authenticationSuccessHandler() {
        return (request, response, authentication) -> {
            boolean isAdmin = authentication.getAuthorities().stream()
                    .anyMatch(authority -> "ROLE_ADMIN".equals(authority.getAuthority()));
            response.sendRedirect(request.getContextPath() + (isAdmin ? "/admin" : "/products"));
        };
    }

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http,
                                             AccountUserDetailsService userDetailsService,
                                             AuthenticationSuccessHandler authenticationSuccessHandler) throws Exception {
        http.userDetailsService(userDetailsService)
                .authorizeHttpRequests(auth -> auth
                        // Public pages/APIs (guest): storefront, product detail
                        // (including the SEO /san-pham/** URLs), guest cart and
                        // static asssets. Everything else is listed explicitly
                        // below; there is deliberately no permitAll() fallback.
                        .requestMatchers("/", "/products", "/products/**", "/san-pham/**",
                                "/login", "/register", "/forgot-password", "/forgot-password/**",
                                "/reset-password", "/reset-password/**",
                                "/cart", "/cart/**",
                                "/payment/return", "/payment/ipn/**", "/payment/status",
                                "/actuator/prometheus",
                                "/v3/api-docs/**", "/swagger-ui/**", "/swagger-ui.html",
                                "/css/**", "/js/**", "/images/**", "/favicon.ico",
                                "/error", "/api/chat/**", "/api/track").permitAll()
                        .requestMatchers("/api/admin/**").hasRole("ADMIN")
                        .requestMatchers("/admin/**").hasRole("ADMIN")
                        .requestMatchers("/checkout", "/checkout/**", "/orders", "/orders/**", "/account", "/account/**")
                        .hasAnyRole("CUSTOMER", "ADMIN")
                        // Secure default: any endpoint not listed above requires
                        // a logged-in user instead of being public by accident.
                        .anyRequest().authenticated())
                .formLogin(form -> form
                        .loginPage("/login")
                        .successHandler(authenticationSuccessHandler)
                        .permitAll())
                .logout(logout -> logout.logoutSuccessUrl("/products?logout").permitAll());
        return http.build();
    }
}
