package com.proyecto.vistobueno.config;

import com.proyecto.vistobueno.service.UserDetailsServiceImpl;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.util.matcher.AntPathRequestMatcher;

@Configuration
@EnableWebSecurity
public class SecurityConfig {

    private final UserDetailsServiceImpl userDetailsService;

    public SecurityConfig(UserDetailsServiceImpl userDetailsService) {
        this.userDetailsService = userDetailsService;
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public DaoAuthenticationProvider authenticationProvider() {
        DaoAuthenticationProvider authProvider = new DaoAuthenticationProvider();
        authProvider.setUserDetailsService(userDetailsService);
        authProvider.setPasswordEncoder(passwordEncoder());
        return authProvider;
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
                .authenticationProvider(authenticationProvider())
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/css/**", "/js/**", "/images/**", "/webjars/**", "/favicon.ico", "/error").permitAll()
                        .requestMatchers(org.springframework.http.HttpMethod.GET, "/solicitudes/dictamen-para-imprimir/*").permitAll()
                        .requestMatchers("/uploads/**", "/solicitudes/imprimir/**").authenticated()
                        .requestMatchers("/buzon/responder", "/buzon/responder/**").hasAnyRole("SUPERVISOR", "DIRECTOR")
                        .requestMatchers("/login", "/login?error", "/login?logout").permitAll()
                        .requestMatchers("/", "/inicio").authenticated()
                        .requestMatchers("/dias-inhabiles", "/dias-inhabiles/**").hasAnyRole("ADMIN", "SUPER_ADMIN", "SUPERVISOR", "DIRECTOR")
                        .requestMatchers("/solicitudes/nueva").hasAnyRole("SECRETARIA", "CAJERO")
                        .requestMatchers("/usuarios/**", "/roles/**", "/plantillas/**", "/agenda-correos/**", "/configuracion-firma/**",
                                "/api/contactos-correo/guardar", "/api/contactos-correo/eliminar/**").hasAnyRole("ADMIN", "SUPER_ADMIN")
                        .anyRequest().authenticated()
                )
                .formLogin(form -> form
                        .loginPage("/login")
                        .loginProcessingUrl("/login")
                        .defaultSuccessUrl("/inicio")
                        .failureUrl("/login?error=true")
                        .permitAll()
                )
                .logout(logout -> logout
                        .logoutUrl("/logout")
                        .logoutRequestMatcher(new AntPathRequestMatcher("/logout"))
                        .logoutSuccessUrl("/login?logout")
                        .invalidateHttpSession(true)
                        .deleteCookies("JSESSIONID")
                        .permitAll()
                )
                .exceptionHandling(ex -> ex
                        .accessDeniedPage("/inicio?denegado=true")
                );

        return http.build();
    }
}
