package com.hotel.reservation.security;

import com.hotel.reservation.entity.Kullanici;
import com.hotel.reservation.repository.KullaniciDeposu;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Collections;
import java.util.Locale;
import java.util.Optional;

@Component
public class JwtKimlikFiltresi extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(JwtKimlikFiltresi.class);
    private final JwtYardimcisi jwtUtil;
    private final KullaniciDeposu kullaniciRepository;

    public JwtKimlikFiltresi(JwtYardimcisi jwtUtil, KullaniciDeposu kullaniciRepository) {
        this.jwtUtil = jwtUtil;
        this.kullaniciRepository = kullaniciRepository;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {

        String authHeader = request.getHeader("Authorization");

        if (authHeader != null && authHeader.startsWith("Bearer ")) {
            String token = authHeader.substring(7).replace("\"", "").trim();
            if (jwtUtil.tokenGecerliMi(token)) {
                String kullaniciAdi = jwtUtil.kullaniciAdiCikar(token);
                if (kullaniciAdi != null) {
                    Optional<Kullanici> kullaniciOpt = kullaniciRepository.findByKullaniciAdi(kullaniciAdi);
                    if (kullaniciOpt.isPresent()) {
                        Kullanici kullanici = kullaniciOpt.get();
                        boolean personelPasif = kullanici.getPersonel() != null
                                && Boolean.FALSE.equals(kullanici.getPersonel().getAktif());
                        boolean misafirAnonim = kullanici.getMisafir() != null
                                && Boolean.TRUE.equals(kullanici.getMisafir().getAnonimlestirildi());
                        if (!personelPasif && !misafirAnonim && kullanici.getRol() != null) {
                            String rol = kullanici.getRol();
                            String formattedRole = rol.toUpperCase(Locale.ENGLISH).startsWith("ROLE_")
                                    ? rol.toUpperCase(Locale.ENGLISH)
                                    : "ROLE_" + rol.toUpperCase(Locale.ENGLISH);

                            SimpleGrantedAuthority authority = new SimpleGrantedAuthority(formattedRole);
                            UsernamePasswordAuthenticationToken authToken =
                                    new UsernamePasswordAuthenticationToken(
                                            kullanici.getKullaniciAdi(), null, Collections.singletonList(authority));

                            SecurityContextHolder.getContext().setAuthentication(authToken);
                        } else {
                            log.debug("Pasif personel tokenı reddedildi: {}", kullaniciAdi);
                        }
                    } else {
                        log.debug("Silinmiş kullanıcıya ait JWT reddedildi: {}", kullaniciAdi);
                    }
                }
            } else {
                log.debug("Geçersiz veya süresi dolmuş JWT token reddedildi (URI: {})", request.getRequestURI());
            }
        }

        filterChain.doFilter(request, response);
    }
}