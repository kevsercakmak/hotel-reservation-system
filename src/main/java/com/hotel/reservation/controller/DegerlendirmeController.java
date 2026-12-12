package com.hotel.reservation.controller;

import com.hotel.reservation.entity.Degerlendirme;
import com.hotel.reservation.repository.DegerlendirmeRepository;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.List;

@RestController
@RequestMapping("/api/degerlendirmeler")
@CrossOrigin(origins = "*")
public class DegerlendirmeController {

    private final DegerlendirmeRepository repository;

    public DegerlendirmeController(DegerlendirmeRepository repository) {
        this.repository = repository;
    }

    @GetMapping
    public ResponseEntity<List<Degerlendirme>> tumunuGetir() {
        return ResponseEntity.ok(repository.findAllByOrderByTarihDesc());
    }

    @PostMapping
    public ResponseEntity<Degerlendirme> ekle(@RequestBody Degerlendirme istek, Authentication auth) {
        if (istek.getPuan() == null || istek.getPuan() < 1 || istek.getPuan() > 5) {
            throw new RuntimeException("Puan 1 ile 5 arasında olmalıdır.");
        }
        if (istek.getYorum() == null || istek.getYorum().isBlank()) {
            throw new RuntimeException("Yorum alanı boş bırakılamaz.");
        }
        String kullanici = (auth != null) ? auth.getName() : "misafir";
        istek.setKullaniciAdi(kullanici);
        istek.setTarih(LocalDateTime.now());
        return new ResponseEntity<>(repository.save(istek), HttpStatus.CREATED);
    }
}
