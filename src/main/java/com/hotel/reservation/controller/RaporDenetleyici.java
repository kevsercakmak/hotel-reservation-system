package com.hotel.reservation.controller;

import com.hotel.reservation.service.ExcelRaporOlusturucu;
import com.hotel.reservation.service.RaporServisi;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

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

    @GetMapping("/yillik-excel")
    public ResponseEntity<byte[]> yillikExcel(@RequestParam int yil) {
        List<Map<String, Object>> ozet = raporService.yillikAylikOzet(yil);
        byte[] xlsx = ExcelRaporOlusturucu.yillikRaporXlsxOlustur(yil, ozet);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"otel_rapor_" + yil + ".xlsx\"")
                .contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .body(xlsx);
    }
}
