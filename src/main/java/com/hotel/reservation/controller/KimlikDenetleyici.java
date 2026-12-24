package com.hotel.reservation.controller;

import com.hotel.reservation.dto.KimlikYaniti;
import com.hotel.reservation.dto.GirisIstegi;
import com.hotel.reservation.dto.KayitIstegi;
import com.hotel.reservation.security.GirisHizSinirlayici;
import com.hotel.reservation.service.KimlikServisi;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/auth")
public class KimlikDenetleyici {

    private final KimlikServisi authService;
    private final GirisHizSinirlayici rateLimiter;

    public KimlikDenetleyici(KimlikServisi authService, GirisHizSinirlayici rateLimiter) {
        this.authService = authService;
        this.rateLimiter = rateLimiter;
    }

    @PostMapping("/register")
    public ResponseEntity<KimlikYaniti> register(@Valid @RequestBody KayitIstegi request,
                                                 HttpServletRequest httpRequest) {
        rateLimiter.checkRegisterAllowed(resolveClientIp(httpRequest));
        return new ResponseEntity<>(authService.kayitOl(request), HttpStatus.CREATED);
    }

    @PostMapping("/login")
    public ResponseEntity<KimlikYaniti> login(@Valid @RequestBody GirisIstegi request,
                                              HttpServletRequest httpRequest) {
        String ip = resolveClientIp(httpRequest);
        rateLimiter.checkLoginAllowed(ip, request.getKullaniciAdi());
        KimlikYaniti response = authService.girisYap(request);
        rateLimiter.resetLoginKey(ip, request.getKullaniciAdi());
        return ResponseEntity.ok(response);
    }

    private String resolveClientIp(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            return forwarded.split(",")[0].trim();
        }
        return request.getRemoteAddr();
    }
}