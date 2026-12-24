package com.hotel.reservation.controller;

import com.hotel.reservation.service.RaporServisi;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/raporlar")
public class RaporDenetleyici {

    private final RaporServisi raporService;

    public RaporDenetleyici(RaporServisi raporService) {
        this.raporService = raporService;
    }

    @GetMapping("/gunluk-giris-cikis")
    public ResponseEntity<List<Object>> gunlukGirisCikis() {
        return ResponseEntity.ok(raporService.gunlukGirisCikisRaporu());
    }

    @GetMapping("/oda-temizlik-durumu")
    public ResponseEntity<List<Object>> odaTemizlikDurumu() {
        return ResponseEntity.ok(raporService.odaTemizlikDurumRaporu());
    }

    @GetMapping("/aylik-gelir")
    public ResponseEntity<List<Object>> aylikGelir(
            @RequestParam int yil,
            @RequestParam int ay) {
        return ResponseEntity.ok(raporService.aylikGelirVeDolulukRaporu(yil, ay));
    }

    @GetMapping("/yillik-ozet")
    public ResponseEntity<?> yillikOzet(@RequestParam int yil) {
        return ResponseEntity.ok(raporService.yillikAylikOzet(yil));
    }
}
