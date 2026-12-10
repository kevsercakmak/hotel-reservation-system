package com.hotel.reservation.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.Date;

@Component
public class JwtUtil {

    // En az 256-bit (32 karakter) gizli anahtar
    @Value("${jwt.secret:HotelReservationSystemSuperSecretKey2026!}")
    private String secret;

    private final long expirationMs = 86400000; // 24 saat

    private SecretKey getSigningKey() {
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