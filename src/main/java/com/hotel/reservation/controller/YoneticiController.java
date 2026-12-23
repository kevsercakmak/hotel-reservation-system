package com.hotel.reservation.controller;

import com.hotel.reservation.dto.AuthResponse;
import com.hotel.reservation.dto.OdaEkleGuncelleRequest;
import com.hotel.reservation.dto.RegisterRequest;
import com.hotel.reservation.entity.EkHizmet;
import com.hotel.reservation.entity.Kullanici;
import com.hotel.reservation.entity.Oda;
import com.hotel.reservation.entity.Personel;
import com.hotel.reservation.repository.KullaniciRepository;
import com.hotel.reservation.service.AuthService;
import com.hotel.reservation.service.YoneticiService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/yonetici")
@CrossOrigin(origins = "*")
public class YoneticiController {

    private final YoneticiService yoneticiService;
    private final AuthService authService;
    private final KullaniciRepository kullaniciRepository;

    public YoneticiController(YoneticiService yoneticiService,
                              AuthService authService,
                              KullaniciRepository kullaniciRepository) {
        this.yoneticiService = yoneticiService;
        this.authService = authService;
        this.kullaniciRepository = kullaniciRepository;
    }

    @GetMapping("/kullanicilar")
    public ResponseEntity<List<Map<String, Object>>> yetkiliKullanicilariGetir() {
        List<Map<String, Object>> list = new ArrayList<>();
        for (Kullanici k : kullaniciRepository.findAll()) {
            if ("resepsiyon".equalsIgnoreCase(k.getRol()) || "yonetici".equalsIgnoreCase(k.getRol())) {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("id", k.getId());
                m.put("kullaniciAdi", k.getKullaniciAdi());
                m.put("rol", k.getRol());
                if (k.getPersonel() != null) {
                    m.put("adSoyad", k.getPersonel().getAd() + " " + k.getPersonel().getSoyad());
                    m.put("personelId", k.getPersonel().getId());
                } else {
                    m.put("adSoyad", k.getKullaniciAdi());
                    m.put("personelId", null);
                }
                list.add(m);
            }
        }
        return ResponseEntity.ok(list);
    }

    @PostMapping("/kullanicilar")
    public ResponseEntity<AuthResponse> yetkiliKullaniciOlustur(@Valid @RequestBody RegisterRequest request) {
        return new ResponseEntity<>(authService.yetkiliKullaniciOlustur(request), HttpStatus.CREATED);
    }

    @DeleteMapping("/kullanicilar/{id}")
    public ResponseEntity<Map<String, String>> yetkiliKullaniciSil(@PathVariable Long id, Authentication auth) {
        Kullanici hedef = kullaniciRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Kullanıcı bulunamadı: #" + id));
        if (auth != null && auth.getName().equalsIgnoreCase(hedef.getKullaniciAdi())) {
            throw new IllegalStateException("Kendi aktif yönetici hesabınızı silemezsiniz.");
        }
        kullaniciRepository.deleteById(id);
        return ResponseEntity.ok(Map.of("mesaj", "Giriş hesabı silindi: " + hedef.getKullaniciAdi()));
    }

    @PostMapping("/odalar")
    public ResponseEntity<Oda> odaEkle(@Valid @RequestBody OdaEkleGuncelleRequest request) {
        return new ResponseEntity<>(yoneticiService.odaEkle(request), HttpStatus.CREATED);
    }

    @PutMapping("/odalar/{id}")
    public ResponseEntity<Oda> odaGuncelle(@PathVariable Long id, @Valid @RequestBody OdaEkleGuncelleRequest request) {
        return ResponseEntity.ok(yoneticiService.odaGuncelle(id, request));
    }

    @DeleteMapping("/odalar/{id}")
    public ResponseEntity<String> odaSil(@PathVariable Long id) {
        yoneticiService.odaSil(id);
        return ResponseEntity.ok("Oda başarıyla silindi.");
    }

    @PostMapping("/ek-hizmetler")
    public ResponseEntity<EkHizmet> ekHizmetEkle(@RequestBody EkHizmet ekHizmet) {
        return new ResponseEntity<>(yoneticiService.ekHizmetEkle(ekHizmet), HttpStatus.CREATED);
    }

    @DeleteMapping("/ek-hizmetler/{id}")
    public ResponseEntity<String> ekHizmetSil(@PathVariable Long id) {
        yoneticiService.ekHizmetSil(id);
        return ResponseEntity.ok("Ek hizmet silindi.");
    }

    @PostMapping("/personeller")
    public ResponseEntity<Personel> personelEkle(@RequestBody Personel personel) {
        return new ResponseEntity<>(yoneticiService.personelEkle(personel), HttpStatus.CREATED);
    }

    @DeleteMapping("/personeller/{id}")
    public ResponseEntity<String> personelSil(@PathVariable Long id) {
        yoneticiService.personelSil(id);
        return ResponseEntity.ok("Personel kaydı silindi.");
    }
}