package com.hotel.reservation.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;
import java.util.Date;

@Component
public class JwtYardimcisi {

    private static final Logger log = LoggerFactory.getLogger(JwtYardimcisi.class);

    @Value("${jwt.secret:}")
    private String secret;

    private final Environment environment;
    private final long expirationMs = 86400000; // 24 saat

    public JwtYardimcisi() {
        this.environment = null;
    }

    @org.springframework.beans.factory.annotation.Autowired
    public JwtYardimcisi(Environment environment) {
        this.environment = environment;
    }

    @PostConstruct
    void initSecret() {
        if (secret == null || secret.trim().getBytes(StandardCharsets.UTF_8).length < 32) {
            boolean isLocalOrTest = environment == null
                    || Arrays.stream(environment.getActiveProfiles())
                            .anyMatch(p -> "local".equalsIgnoreCase(p) || "test".equalsIgnoreCase(p));
            if (!isLocalOrTest) {
                throw new IllegalStateException(
                        "jwt.secret (JWT_SECRET) en az 32 karakter olacak şekilde ortam değişkeni veya application-local.properties içinde tanımlanmalıdır.");
            }
            byte[] randomBytes = new byte[48];
            new SecureRandom().nextBytes(randomBytes);
            this.secret = Base64.getEncoder().encodeToString(randomBytes);
            log.warn("JWT_SECRET tanımlı değil! Geliştirme (local) profili için geçici rastgele anahtar üretildi. Üretim ortamında mutlaka JWT_SECRET tanımlayın.");
        }
    }

    private SecretKey getSigningKey() {
        if (secret == null || secret.getBytes(StandardCharsets.UTF_8).length < 32) {
            initSecret();
        }
        return Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
    }

    public String tokenUret(String kullaniciAdi, String rol) {
        return Jwts.builder()
                .subject(kullaniciAdi)
                .claim("rol", rol)
                .issuedAt(new Date())
                .expiration(new Date(System.currentTimeMillis() + expirationMs))
                .signWith(getSigningKey())
                .compact();
    }

    public String kullaniciAdiCikar(String token) {
        return tumClaimsleriCikar(token).getSubject();
    }

    public String rolCikar(String token) {
        return tumClaimsleriCikar(token).get("rol", String.class);
    }

    public boolean tokenGecerliMi(String token) {
        try {
            Claims claims = tumClaimsleriCikar(token);
            return !claims.getExpiration().before(new Date());
        } catch (Exception e) {
            return false;
        }
    }

    private Claims tumClaimsleriCikar(String token) {
        return Jwts.parser()
                .verifyWith(getSigningKey())
                .build()
                .parseSignedClaims(token)
                .getPayload();
    }
}