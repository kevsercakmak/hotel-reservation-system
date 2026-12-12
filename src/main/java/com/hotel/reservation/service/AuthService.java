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
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;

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

    @Transactional
    public AuthResponse kayitOl(RegisterRequest request) {
        if (kullaniciRepository.existsByKullaniciAdi(request.getKullaniciAdi())) {
            throw new IllegalArgumentException("Bu kullanıcı adı zaten alınmış.");
        }

        String rol = request.getRol().toLowerCase().trim();
        Kullanici kullanici = new Kullanici();
        kullanici.setKullaniciAdi(request.getKullaniciAdi());
        kullanici.setSifre(passwordEncoder.encode(request.getSifre()));
        kullanici.setRol(rol);

        String benzersizEk = String.valueOf(System.currentTimeMillis() % 100000000L);

        if ("misafir".equals(rol)) {
            Misafir misafir;
            if (request.getMisafirId() != null && misafirRepository.existsById(request.getMisafirId())
                    && kullaniciRepository.findAll().stream().noneMatch(k -> k.getMisafir() != null && k.getMisafir().getId().equals(request.getMisafirId()))) {
                misafir = misafirRepository.findById(request.getMisafirId()).orElseThrow();
            } else {
                misafir = new Misafir();
                misafir.setAd(request.getKullaniciAdi());
                misafir.setSoyad("Misafir");
                misafir.setKimlikNo("99" + String.format("%09d", System.nanoTime() % 1000000000L));
                misafir.setTelefon("0555" + String.format("%07d", System.currentTimeMillis() % 10000000L));
                misafir.setEposta(request.getKullaniciAdi() + "_" + benzersizEk + "@otel.com");
                misafir.setDogumTarihi(LocalDate.of(1998, 1, 1));
                misafir = misafirRepository.save(misafir);
            }
            kullanici.setMisafir(misafir);
        } else if ("yonetici".equals(rol) || "resepsiyon".equals(rol)) {
            Personel personel;
            if (request.getPersonelId() != null && personelRepository.existsById(request.getPersonelId())) {
                personel = personelRepository.findById(request.getPersonelId()).orElseThrow();
            } else {
                personel = new Personel();
                personel.setAd(request.getKullaniciAdi());
                personel.setSoyad("Personel");
                personel.setGorev(rol);
                personel.setIseGirisTarihi(LocalDate.now());
                personel = personelRepository.save(personel);
            }
            kullanici.setPersonel(personel);
        } else {
            throw new IllegalArgumentException("Geçersiz rol: misafir, resepsiyon veya yonetici seçilmelidir.");
        }

        kullaniciRepository.save(kullanici);

        String token = jwtUtil.tokenUret(kullanici.getKullaniciAdi(), kullanici.getRol());
        Long mId = kullanici.getMisafir() != null ? kullanici.getMisafir().getId() : null;
        Long pId = kullanici.getPersonel() != null ? kullanici.getPersonel().getId() : null;
        return new AuthResponse(token, kullanici.getKullaniciAdi(), kullanici.getRol(), mId, pId);
    }

    public AuthResponse girisYap(LoginRequest request) {
        Kullanici kullanici = kullaniciRepository.findByKullaniciAdi(request.getKullaniciAdi())
                .orElseThrow(() -> new RuntimeException("Kullanıcı adı veya şifre hatalı."));

        if (!passwordEncoder.matches(request.getSifre(), kullanici.getSifre())) {
            throw new RuntimeException("Kullanıcı adı veya şifre hatalı.");
        }

        String token = jwtUtil.tokenUret(kullanici.getKullaniciAdi(), kullanici.getRol());
        Long mId = kullanici.getMisafir() != null ? kullanici.getMisafir().getId() : null;
        Long pId = kullanici.getPersonel() != null ? kullanici.getPersonel().getId() : null;
        return new AuthResponse(token, kullanici.getKullaniciAdi(), kullanici.getRol(), mId, pId);
    }
}
