package com.hotel.reservation.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Collections;
import java.util.Locale;

@Component
public class JwtAuthFilter extends OncePerRequestFilter {

    private final JwtUtil jwtUtil;

    public JwtAuthFilter(JwtUtil jwtUtil) {
        this.jwtUtil = jwtUtil;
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
                String rol = jwtUtil.rolCikar(token);

                String formattedRole = rol.toUpperCase(Locale.ENGLISH).startsWith("ROLE_")
                        ? rol.toUpperCase(Locale.ENGLISH)
                        : "ROLE_" + rol.toUpperCase(Locale.ENGLISH);

                SimpleGrantedAuthority authority = new SimpleGrantedAuthority(formattedRole);
                UsernamePasswordAuthenticationToken authToken =
                        new UsernamePasswordAuthenticationToken(kullaniciAdi, null, Collections.singletonList(authority));

                SecurityContextHolder.getContext().setAuthentication(authToken);
            } else {
                System.out.println("JWT GECERSIZ! Gelen token: " + token);
            }
        }

        filterChain.doFilter(request, response);
    }
}