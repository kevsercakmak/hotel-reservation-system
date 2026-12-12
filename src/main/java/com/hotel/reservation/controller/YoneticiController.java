package com.hotel.reservation.controller;

import com.hotel.reservation.dto.OdaEkleGuncelleRequest;
import com.hotel.reservation.entity.EkHizmet;
import com.hotel.reservation.entity.Oda;
import com.hotel.reservation.entity.Personel;
import com.hotel.reservation.service.YoneticiService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/yonetici")
@CrossOrigin(origins = "*")
public class YoneticiController {

    private final YoneticiService yoneticiService;

    public YoneticiController(YoneticiService yoneticiService) {
        this.yoneticiService = yoneticiService;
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