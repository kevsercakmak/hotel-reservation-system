package com.hotel.reservation.controller;

import com.hotel.reservation.dto.KimlikYaniti;
import com.hotel.reservation.dto.OdaEkleGuncelleIstegi;
import com.hotel.reservation.dto.KayitIstegi;
import com.hotel.reservation.entity.EkHizmet;
import com.hotel.reservation.entity.Kullanici;
import com.hotel.reservation.entity.Oda;
import com.hotel.reservation.entity.Personel;
import com.hotel.reservation.repository.KullaniciDeposu;
import com.hotel.reservation.service.KimlikServisi;
import com.hotel.reservation.service.YoneticiServisi;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

@RestController
@RequestMapping("/api/yonetici")
public class YoneticiDenetleyici {

    private static final Set<String> GECERLI_GOREVLER = Set.of(
            "resepsiyon", "kat_gorevlisi", "temizlik", "teknik", "mutfak", "yonetici");

    private final YoneticiServisi yoneticiService;
    private final KimlikServisi authService;
    private final KullaniciDeposu kullaniciRepository;

    public YoneticiDenetleyici(YoneticiServisi yoneticiService,
                              KimlikServisi authService,
                              KullaniciDeposu kullaniciRepository) {
        this.yoneticiService = yoneticiService;
        this.authService = authService;
        this.kullaniciRepository = kullaniciRepository;
    }

    @Transactional(readOnly = true)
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
    public ResponseEntity<KimlikYaniti> yetkiliKullaniciOlustur(@Valid @RequestBody KayitIstegi request) {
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
    public ResponseEntity<Oda> odaEkle(@Valid @RequestBody OdaEkleGuncelleIstegi request) {
        return new ResponseEntity<>(yoneticiService.odaEkle(request), HttpStatus.CREATED);
    }

    @PutMapping("/odalar/{id}")
    public ResponseEntity<Oda> odaGuncelle(@PathVariable Long id, @Valid @RequestBody OdaEkleGuncelleIstegi request) {
        return ResponseEntity.ok(yoneticiService.odaGuncelle(id, request));
    }

    @DeleteMapping("/odalar/{id}")
    public ResponseEntity<String> odaSil(@PathVariable Long id) {
        yoneticiService.odaSil(id);
        return ResponseEntity.ok("Oda başarıyla silindi.");
    }

    @PostMapping("/ek-hizmetler")
    public ResponseEntity<EkHizmet> ekHizmetEkle(@RequestBody EkHizmet ekHizmet) {
        if (ekHizmet == null || ekHizmet.getHizmetAdi() == null || ekHizmet.getHizmetAdi().isBlank()) {
            throw new IllegalArgumentException("Hizmet adı zorunludur.");
        }
        if (ekHizmet.getBirimFiyat() == null || ekHizmet.getBirimFiyat().compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("Birim fiyat 0'dan büyük olmalıdır.");
        }
        EkHizmet yeni = new EkHizmet();
        yeni.setHizmetAdi(ekHizmet.getHizmetAdi().trim());
        yeni.setBirimFiyat(ekHizmet.getBirimFiyat());
        return new ResponseEntity<>(yoneticiService.ekHizmetEkle(yeni), HttpStatus.CREATED);
    }

    @DeleteMapping("/ek-hizmetler/{id}")
    public ResponseEntity<String> ekHizmetSil(@PathVariable Long id) {
        yoneticiService.ekHizmetSil(id);
        return ResponseEntity.ok("Ek hizmet silindi.");
    }

    @PostMapping("/personeller")
    public ResponseEntity<Personel> personelEkle(@RequestBody Personel personel) {
        if (personel == null || personel.getAd() == null || personel.getAd().isBlank()
                || personel.getSoyad() == null || personel.getSoyad().isBlank()) {
            throw new IllegalArgumentException("Personel ad ve soyadı zorunludur.");
        }
        String gorev = personel.getGorev() != null ? personel.getGorev().trim().toLowerCase(Locale.ENGLISH) : "";
        if (!GECERLI_GOREVLER.contains(gorev)) {
            throw new IllegalArgumentException("Geçersiz personel görevi: " + gorev);
        }
        Personel yeni = Personel.builder()
                .ad(personel.getAd().trim())
                .soyad(personel.getSoyad().trim())
                .gorev(gorev)
                .aktif(Boolean.TRUE)
                .build();
        return new ResponseEntity<>(yoneticiService.personelEkle(yeni), HttpStatus.CREATED);
    }

    @DeleteMapping("/personeller/{id}")
    public ResponseEntity<String> personelSil(@PathVariable Long id) {
        yoneticiService.personelSil(id);
        return ResponseEntity.ok("Personel kaydı silindi.");
    }
}