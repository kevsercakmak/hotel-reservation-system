package com.hotel.reservation.controller;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/resepsiyon")
public class ResepsiyonController {

    private final JdbcTemplate jdbc;

    public ResepsiyonController(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    // 1. Günlük Giriş / Çıkış Listesi (VIEW üzerinden)
    @GetMapping("/gunluk-liste")
    public List<Map<String,Object>> gunlukListe() {
        return jdbc.queryForList("SELECT * FROM vw_bugun_giris_cikis");
    }

    // 2. Aktif Konaklayanlar + Borç Özeti
    @GetMapping("/aktif-konaklamalar")
    public List<Map<String,Object>> aktifKonaklamalar() {
        return jdbc.queryForList("""
            SELECT k.id AS konaklama_id, r.id AS rezervasyon_id,
                   m.ad || ' ' || m.soyad AS misafir_ad,
                   o.oda_numarasi, o.durum AS oda_durumu,
                   r.giris_tarihi, r.cikis_tarihi, r.kisi_sayisi
            FROM konaklama k
            JOIN rezervasyon r ON r.id = k.rezervasyon_id
            JOIN misafir m ON m.id = r.misafir_id
            JOIN oda o ON o.id = r.oda_id
            WHERE k.gercek_cikis IS NULL
            ORDER BY r.cikis_tarihi ASC
        """);
    }

    // 3. Oda Durumları (VIEW üzerinden)
    @GetMapping("/odalar")
    public List<Map<String,Object>> odaDurumlari() {
        return jdbc.queryForList("SELECT * FROM vw_oda_temizlik_durumu");
    }

    // 4. Ek Hizmet Listesi
    @GetMapping("/ek-hizmetler")
    public List<Map<String,Object>> ekHizmetler() {
        return jdbc.queryForList("SELECT id, hizmet_adi, birim_fiyat FROM ekhizmet ORDER BY hizmet_adi");
    }

    // 5. Konaklamaya Ek Hizmet Ekleme
    @PostMapping("/ek-hizmet-ekle")
    public Map<String, Object> ekHizmetEkle(@RequestBody Map<String, Object> body) {
        int konaklamaId = Integer.parseInt(body.get("konaklamaId").toString());
        int ekHizmetId = Integer.parseInt(body.get("ekHizmetId").toString());
        int adet = Integer.parseInt(body.getOrDefault("adet", 1).toString());

        jdbc.update("""
            INSERT INTO konaklamahizmeti (konaklama_id, ek_hizmet_id, adet, tarih)
            VALUES (?, ?, ?, CURRENT_TIMESTAMP)
        """, konaklamaId, ekHizmetId, adet);

        return Map.of("mesaj", "Ek hizmet başarıyla eklendi.");
    }

    // 6. Toplam Borç Hesaplama (Stored Procedure çağrısı)
    @GetMapping("/konaklama-tutar/{konaklamaId}")
    public Map<String, Object> konaklamaTutar(@PathVariable int konaklamaId) {
        return jdbc.queryForMap("SELECT * FROM sp_konaklama_tutari_hesapla(?)", konaklamaId);
    }

    // 7. Check-in (Trigger odayı otomatik 'dolu' yapar)
    @PostMapping("/check-in/{rezervasyonId}")
    @Transactional
    public Map<String, Object> checkIn(@PathVariable int rezervasyonId) {
        jdbc.update("""
            INSERT INTO konaklama (rezervasyon_id, gercek_giris)
            VALUES (?, CURRENT_TIMESTAMP)
        """, rezervasyonId);
        jdbc.update("UPDATE rezervasyon SET durum = 'onayli' WHERE id = ?", rezervasyonId);
        return Map.of("mesaj", "Check-in tamamlandı, oda durumu güncellendi.");
    }

    // 8. Check-out + Ödeme (TEK TRANSACTION — Hata olursa ROLLBACK)
    @PostMapping("/check-out")
    @Transactional
    public Map<String, Object> checkOut(@RequestBody Map<String, Object> body) {
        int konaklamaId = Integer.parseInt(body.get("konaklamaId").toString());
        BigDecimal tutar = new BigDecimal(body.get("tutar").toString());
        String odemeTuru = body.getOrDefault("odemeTuru", "KART").toString();

        // 1) Ödemeyi kaydet
        jdbc.update("""
            INSERT INTO odeme (konaklama_id, tutar, odeme_turu, tarih)
            VALUES (?, ?, ?, CURRENT_TIMESTAMP)
        """, konaklamaId, tutar, odemeTuru);

        // 2) Konaklamayı kapat (Trigger odayı otomatik 'temizlikte' yapar)
        jdbc.update("""
            UPDATE konaklama SET gercek_cikis = CURRENT_TIMESTAMP
            WHERE id = ?
        """, konaklamaId);

        // 3) Rezervasyonu tamamla
        jdbc.update("""
            UPDATE rezervasyon SET durum = 'tamamlandi'
            WHERE id = (SELECT rezervasyon_id FROM konaklama WHERE id = ?)
        """, konaklamaId);

        return Map.of("mesaj", "Check-out ve ödeme başarıyla tamamlandı.");
    }
}