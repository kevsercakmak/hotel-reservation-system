package com.hotel.reservation.security;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

@Configuration
@EnableWebSecurity
public class SecurityConfig {

    private final JwtAuthFilter jwtAuthFilter;

    public SecurityConfig(JwtAuthFilter jwtAuthFilter) {
        this.jwtAuthFilter = jwtAuthFilter;
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
        http
            .cors(Customizer.withDefaults())
            .csrf(csrf -> csrf.disable())
            .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .authorizeHttpRequests(auth -> auth
               // Statik kaynaklar ve sayfa yönlendirmeleri
                .requestMatchers("/", "/index.html", "/admin", "/admin.html", "/resepsiyon", "/resepsiyon.html", "/odalar/*", "/oda-detay.html", "/css/**", "/js/**", "/images/**", "/uploads/**", "/favicon.ico").permitAll()
                .requestMatchers("/swagger-ui/**", "/swagger-ui.html", "/v3/api-docs/**", "/error").permitAll()
                // Kimlik doğrulama
                .requestMatchers("/api/auth/**").permitAll()
                // Misafir (giriş yapmamış) okuma izinleri
                .requestMatchers(HttpMethod.GET, "/uploads/**", "/api/odalar/**", "/api/degerlendirmeler/**", "/api/ek-hizmetler").permitAll()
                // Yönetici özel uçları (sunucu tarafı sıkı kontrol)
                .requestMatchers("/api/yonetici/**").hasRole("YONETICI")
                // Personel + Resepsiyon + Yönetici operasyon uçları
                .requestMatchers(
                        "/api/raporlar/**",
                        "/api/checkout/**",
                        "/api/operasyon/**",
                        "/api/resepsiyon/**",
                        "/api/konaklamalar/**",
                        "/api/personeller/**"
                ).hasAnyRole("PERSONEL", "RESEPSIYON", "YONETICI")
                .requestMatchers(HttpMethod.GET, "/api/rezervasyonlar").hasAnyRole("PERSONEL", "RESEPSIYON", "YONETICI")
                .requestMatchers(HttpMethod.POST, "/api/odemeler").hasAnyRole("PERSONEL", "RESEPSIYON", "YONETICI")
                .requestMatchers(HttpMethod.GET, "/api/odemeler/konaklama/**").hasAnyRole("PERSONEL", "RESEPSIYON", "YONETICI")
                // Diğer tüm işlemler için giriş zorunlu
                .anyRequest().authenticated()
            )
            .addFilterBefore(jwtAuthFilter, UsernamePasswordAuthenticationFilter.class);

        return http.build();
    }
}
