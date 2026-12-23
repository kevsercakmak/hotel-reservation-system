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
        return kullaniciOlusturInternal(request, false);
    }

    @Transactional
    public AuthResponse yetkiliKullaniciOlustur(RegisterRequest request) {
        return kullaniciOlusturInternal(request, true);
    }

    private AuthResponse kullaniciOlusturInternal(RegisterRequest request, boolean yetkiliRollereIzinVer) {
        String kullaniciAdi = request.getKullaniciAdi().trim();
        if (request.getSifre() == null || request.getSifre().length() < 4) {
            throw new IllegalArgumentException("Şifre en az 4 karakter olmalıdır.");
        }
        if (kullaniciRepository.existsByKullaniciAdi(kullaniciAdi)) {
            throw new IllegalArgumentException("Bu kullanıcı adı zaten alınmış.");
        }

        String rol = request.getRol() != null ? request.getRol().toLowerCase().trim() : "misafir";
        if (!yetkiliRollereIzinVer && !"misafir".equals(rol)) {
            throw new org.springframework.security.access.AccessDeniedException(
                    "Genel kayıt ekranından yalnızca misafir hesabı oluşturulabilir.");
        }

        Kullanici kullanici = new Kullanici();
        kullanici.setKullaniciAdi(kullaniciAdi);
        kullanici.setSifre(passwordEncoder.encode(request.getSifre()));
        kullanici.setRol(rol);

        String benzersizEk = String.valueOf(System.currentTimeMillis() % 100000000L);

        if ("misafir".equals(rol)) {
            Misafir misafir;
            if (request.getMisafirId() != null && misafirRepository.existsById(request.getMisafirId())
                    && !kullaniciRepository.existsByMisafirId(request.getMisafirId())) {
                misafir = misafirRepository.findById(request.getMisafirId()).orElseThrow();
            } else {
                misafir = new Misafir();
                misafir.setAd(kullaniciAdi);
                misafir.setSoyad("Misafir");
                misafir.setKimlikNo("99" + String.format("%09d", Math.abs(System.nanoTime()) % 1000000000L));
                misafir.setTelefon("0555" + String.format("%07d", Math.abs(System.currentTimeMillis()) % 10000000L));
                misafir.setEposta(kullaniciAdi + "_" + benzersizEk + "@otel.com");
                misafir.setDogumTarihi(LocalDate.of(1998, 1, 1));
                misafir = misafirRepository.save(misafir);
            }
            kullanici.setMisafir(misafir);
        } else if ("yonetici".equals(rol) || "resepsiyon".equals(rol)) {
            Personel personel;
            if (request.getPersonelId() != null) {
                personel = personelRepository.findById(request.getPersonelId())
                        .orElseThrow(() -> new IllegalArgumentException("Seçilen personel bulunamadı: #" + request.getPersonelId()));
                if (kullaniciRepository.existsByPersonelId(request.getPersonelId())) {
                    throw new IllegalStateException("Bu personel için zaten bir giriş hesabı mevcut.");
                }
            } else {
                String personelAd = (request.getAd() != null && !request.getAd().isBlank())
                        ? request.getAd().trim()
                        : kullaniciAdi;
                String personelSoyad = (request.getSoyad() != null && !request.getSoyad().isBlank())
                        ? request.getSoyad().trim()
                        : ("resepsiyon".equals(rol) ? "Resepsiyon" : "Yönetici");
                personel = new Personel();
                personel.setAd(personelAd);
                personel.setSoyad(personelSoyad);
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
