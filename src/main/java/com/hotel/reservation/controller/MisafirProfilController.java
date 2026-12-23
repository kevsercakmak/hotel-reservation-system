package com.hotel.reservation.controller;

import com.hotel.reservation.entity.Kullanici;
import com.hotel.reservation.entity.Misafir;
import com.hotel.reservation.repository.KullaniciRepository;
import com.hotel.reservation.repository.MisafirRepository;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.util.LinkedHashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/misafir")
@CrossOrigin(origins = "*")
public class MisafirProfilController {

    private final KullaniciRepository kullaniciRepository;
    private final MisafirRepository misafirRepository;

    public MisafirProfilController(KullaniciRepository kullaniciRepository, MisafirRepository misafirRepository) {
        this.kullaniciRepository = kullaniciRepository;
        this.misafirRepository = misafirRepository;
    }

    @GetMapping("/profil")
    public ResponseEntity<Object> profilGetir(Authentication auth) {
        if (auth == null) {
            throw new IllegalArgumentException("Profil bilgisi için giriş yapmalısınız.");
        }
        Kullanici kullanici = kullaniciRepository.findByKullaniciAdi(auth.getName())
                .orElseThrow(() -> new IllegalArgumentException("Kullanıcı bulunamadı."));
        Misafir misafir = kullanici.getMisafir();
        if (misafir == null) {
            return ResponseEntity.ok(Map.of(
                    "kullaniciAdi", kullanici.getKullaniciAdi(),
                    "rol", kullanici.getRol()
            ));
        }

        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("misafirId", misafir.getId());
        resp.put("ad", misafir.getAd());
        resp.put("soyad", misafir.getSoyad());
        resp.put("telefon", misafir.getTelefon() != null ? misafir.getTelefon() : "");
        resp.put("eposta", misafir.getEposta() != null ? misafir.getEposta() : "");
        resp.put("adres", misafir.getAdres() != null ? misafir.getAdres() : "");
        return ResponseEntity.ok(resp);
    }

    @PutMapping("/profil")
    @Transactional
    public ResponseEntity<Object> profilGuncelle(@RequestBody Map<String, String> body, Authentication auth) {
        if (auth == null) {
            throw new IllegalArgumentException("Giriş yapmalısınız.");
        }
        Kullanici kullanici = kullaniciRepository.findByKullaniciAdi(auth.getName())
                .orElseThrow(() -> new IllegalArgumentException("Kullanıcı bulunamadı."));
        Misafir misafir = kullanici.getMisafir();
        if (misafir == null) {
            throw new IllegalArgumentException("Hesabınıza bağlı bir misafir profili bulunamadı.");
        }

        if (body.get("telefon") != null && !body.get("telefon").isBlank()) {
            misafir.setTelefon(body.get("telefon").trim());
        }
        if (body.get("eposta") != null && !body.get("eposta").isBlank()) {
            String yeniEposta = body.get("eposta").trim();
            misafirRepository.findByEposta(yeniEposta)
                    .filter(existing -> !existing.getId().equals(misafir.getId()))
                    .ifPresent(existing -> {
                        throw new IllegalArgumentException("Bu e-posta adresi başka bir misafir tarafından kullanılıyor.");
                    });
            misafir.setEposta(yeniEposta);
        }
        if (body.get("adres") != null) {
            misafir.setAdres(body.get("adres").trim());
        }

        misafirRepository.save(misafir);
        return ResponseEntity.ok(Map.of("mesaj", "İletişim bilgileriniz güncellendi."));
    }
}
