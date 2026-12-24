package com.hotel.reservation.controller;

import com.hotel.reservation.dto.RezervasyonOlusturIstegi;
import com.hotel.reservation.dto.RezervasyonYaniti;
import com.hotel.reservation.service.RezervasyonServisi;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/rezervasyonlar")
@RequiredArgsConstructor
public class RezervasyonDenetleyici {

    private final RezervasyonServisi rezervasyonService;

    @GetMapping
    public ResponseEntity<List<RezervasyonYaniti>> tumRezervasyonlar() {
        return ResponseEntity.ok(rezervasyonService.tumRezervasyonlar());
    }

    @PostMapping
    public ResponseEntity<RezervasyonYaniti> rezervasyonOlustur(
            @Valid @RequestBody RezervasyonOlusturIstegi request,
            Authentication auth) {
        RezervasyonYaniti response = rezervasyonService.rezervasyonOlustur(request, auth);
        return new ResponseEntity<>(response, HttpStatus.CREATED);
    }

    @GetMapping("/misafir/{misafirId}")
    public ResponseEntity<List<RezervasyonYaniti>> misafirRezervasyonlari(
            @PathVariable Long misafirId,
            Authentication auth) {
        return ResponseEntity.ok(rezervasyonService.misafirRezervasyonlariniGetir(misafirId, auth));
    }

    @PutMapping("/{id}/iptal")
    public ResponseEntity<String> rezervasyonIptal(@PathVariable Long id, Authentication auth) {
        return ResponseEntity.ok(rezervasyonService.rezervasyonIptalEt(id, auth));
    }
}