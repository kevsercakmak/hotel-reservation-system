package com.hotel.reservation.controller;

import com.hotel.reservation.entity.Oda;
import com.hotel.reservation.entity.OdaTipi;
import com.hotel.reservation.service.OdaServisi;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/odalar")
@RequiredArgsConstructor
public class OdaDenetleyici {

    private final OdaServisi odaService;

    @GetMapping
    public ResponseEntity<List<Oda>> tumOdalar() {
        return ResponseEntity.ok(odaService.tumOdalar());
    }

    @GetMapping("/tipler")
    public ResponseEntity<List<OdaTipi>> tumOdaTipleri() {
        return ResponseEntity.ok(odaService.tumOdaTipleri());
    }

    @GetMapping("/fiyat-politikasi")
    public ResponseEntity<Map<String, Object>> fiyatPolitikasi() {
        return ResponseEntity.ok(odaService.fiyatPolitikasiGetir());
    }

    @GetMapping("/musait")
    public ResponseEntity<List<Oda>> musaitOdalar(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate girisTarihi,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate cikisTarihi) {
        return ResponseEntity.ok(odaService.musaitOdalariGetir(girisTarihi, cikisTarihi));
    }
}