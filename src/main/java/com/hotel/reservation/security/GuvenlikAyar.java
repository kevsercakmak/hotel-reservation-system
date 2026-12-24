package com.hotel.reservation.security;

import org.springframework.beans.factory.annotation.Value;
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
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.util.Arrays;
import java.util.List;

@Configuration
@EnableWebSecurity
public class GuvenlikAyar {

    private final JwtKimlikFiltresi jwtAuthFilter;

    @Value("${app.cors.allowed-origins:http://localhost:8080,http://127.0.0.1:8080,http://localhost:8089}")
    private String allowedOrigins;

    @Value("${app.swagger.public:false}")
    private boolean swaggerPublic;

    public GuvenlikAyar(JwtKimlikFiltresi jwtAuthFilter) {
        this.jwtAuthFilter = jwtAuthFilter;
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration config = new CorsConfiguration();
        List<String> origins = Arrays.stream(allowedOrigins.split(","))
                .map(String::trim)
                .filter(s -> !s.isBlank())
                .toList();
        config.setAllowedOrigins(origins);
        config.setAllowedMethods(List.of("GET", "POST", "PUT", "DELETE", "OPTIONS"));
        config.setAllowedHeaders(List.of("Authorization", "Content-Type", "Accept"));
        config.setAllowCredentials(false);
        config.setMaxAge(3600L);

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", config);
        return source;
    }

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
        http
            .cors(Customizer.withDefaults())
            .csrf(csrf -> csrf.disable())
            .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .authorizeHttpRequests(auth -> {
                // Statik kaynaklar ve sayfa yönlendirmeleri
                auth.requestMatchers("/", "/index.html", "/musteri", "/admin", "/admin.html", "/resepsiyon", "/resepsiyon.html", "/odalar/*", "/oda-detay.html", "/css/**", "/js/**", "/images/**", "/uploads/**", "/favicon.ico", "/error").permitAll();

                // Swagger / OpenAPI: Varsayılan olarak yalnızca YONETICI erişebilir
                if (swaggerPublic) {
                    auth.requestMatchers("/swagger-ui/**", "/swagger-ui.html", "/v3/api-docs/**").permitAll();
                } else {
                    auth.requestMatchers("/swagger-ui/**", "/swagger-ui.html", "/v3/api-docs/**").hasRole("YONETICI");
                }

                // Kimlik doğrulama
                auth.requestMatchers("/api/auth/**").permitAll();

                // Misafir (giriş yapmamış) okuma izinleri
                auth.requestMatchers(HttpMethod.GET, "/uploads/**", "/api/odalar/**", "/api/degerlendirmeler/**", "/api/ek-hizmetler").permitAll();

                // Yönetici özel uçları
                auth.requestMatchers("/api/yonetici/**").hasRole("YONETICI");

                // Eski resepsiyon-eşdeğeri uçlar: Yönetici gözetim kurallarının atlatılmasını önlemek için sadece RESEPSIYON
                auth.requestMatchers("/api/checkout/**", "/api/konaklamalar/**").hasRole("RESEPSIYON");
                auth.requestMatchers(HttpMethod.POST, "/api/odemeler").hasRole("RESEPSIYON");

                // Resepsiyon + Yönetici ortak operasyon/rapor uçları (ResepsiyonDenetleyici içinde yönetici kısıtları ayrıca denetlenir)
                auth.requestMatchers(
                        "/api/raporlar/**",
                        "/api/operasyon/**",
                        "/api/resepsiyon/**",
                        "/api/personeller/**"
                ).hasAnyRole("RESEPSIYON", "YONETICI");
                auth.requestMatchers(HttpMethod.GET, "/api/rezervasyonlar").hasAnyRole("RESEPSIYON", "YONETICI");
                auth.requestMatchers(HttpMethod.GET, "/api/odemeler/konaklama/**").hasAnyRole("RESEPSIYON", "YONETICI");

                // Diğer tüm işlemler için giriş zorunlu
                auth.anyRequest().authenticated();
            })
            .addFilterBefore(jwtAuthFilter, UsernamePasswordAuthenticationFilter.class);

        return http.build();
    }
}
