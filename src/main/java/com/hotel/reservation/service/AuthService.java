package com.hotel.reservation.service;

import com.hotel.reservation.dto.AuthResponse;
import com.hotel.reservation.dto.LoginRequest;
import com.hotel.reservation.dto.RegisterRequest;
import com.hotel.reservation.entity.Kullanici;
import com.hotel.reservation.entity.Misafir;
import com.hotel.reservation.entity.Personel;
import com.hotel.reservation.repository.KullaniciRepository;
import com.hotel.reservation.repository.MisafirRepository;
import com.hotel.reservation.repository.PersonelRepository;
import com.hotel.reservation.security.JwtUtil;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

@Service
public class AuthService {

    private final KullaniciRepository kullaniciRepository;
    private final MisafirRepository misafirRepository;
    private final PersonelRepository personelRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtUtil jwtUtil;

    public AuthService(KullaniciRepository kullaniciRepository,
                       MisafirRepository misafirRepository,
                       PersonelRepository personelRepository,
                       PasswordEncoder passwordEncoder,
                       JwtUtil jwtUtil) {
        this.kullaniciRepository = kullaniciRepository;
        this.misafirRepository = misafirRepository;
        this.personelRepository = personelRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtUtil = jwtUtil;
    }

    public AuthResponse kayitOl(RegisterRequest request) {
        if (kullaniciRepository.existsByKullaniciAdi(request.getKullaniciAdi())) {
            throw new IllegalArgumentException("Bu kullanıcı adı zaten alınmış.");
        }

        Kullanici kullanici = new Kullanici();
        kullanici.setKullaniciAdi(request.getKullaniciAdi());
        kullanici.setSifre(passwordEncoder.encode(request.getSifre()));
        kullanici.setRol(request.getRol().toLowerCase());

        if (request.getMisafirId() != null) {
            Misafir misafir = misafirRepository.findById(request.getMisafirId())
                    .orElseThrow(() -> new RuntimeException("Belirtilen misafir bulunamadı."));
            kullanici.setMisafir(misafir);
        }

        if (request.getPersonelId() != null) {
            Personel personel = personelRepository.findById(request.getPersonelId())
                    .orElseThrow(() -> new RuntimeException("Belirtilen personel bulunamadı."));
            kullanici.setPersonel(personel);
        }

        kullaniciRepository.save(kullanici);

        String token = jwtUtil.tokenUret(kullanici.getKullaniciAdi(), kullanici.getRol());
        return new AuthResponse(token, kullanici.getKullaniciAdi(), kullanici.getRol());
    }

    public AuthResponse girisYap(LoginRequest request) {
        Kullanici kullanici = kullaniciRepository.findByKullaniciAdi(request.getKullaniciAdi())
                .orElseThrow(() -> new RuntimeException("Kullanıcı adı veya şifre hatalı."));

        if (!passwordEncoder.matches(request.getSifre(), kullanici.getSifre())) {
            throw new RuntimeException("Kullanıcı adı veya şifre hatalı.");
        }

        String token = jwtUtil.tokenUret(kullanici.getKullaniciAdi(), kullanici.getRol());
        return new AuthResponse(token, kullanici.getKullaniciAdi(), kullanici.getRol());
    }
}