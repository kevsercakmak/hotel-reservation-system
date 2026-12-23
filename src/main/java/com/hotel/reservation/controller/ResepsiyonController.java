package com.hotel.reservation.controller;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import com.hotel.reservation.service.EmailBildirimService;
import com.hotel.reservation.service.TemizlikOtomasyonService;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/resepsiyon")
@CrossOrigin(origins = "*")
public class ResepsiyonController {

    private static final Set<String> GECERLI_ODA_DURUMLARI = Set.of("bos", "dolu", "temizlikte", "bakimda");
    private static final Set<String> GECERLI_ODEME_TURLERI = Set.of("nakit", "kart", "havale", "eft");
    private static final Set<String> GECERLI_REZ_DURUMLARI = Set.of("beklemede", "onayli", "aktif", "iptal", "tamamlandi");

    private final JdbcTemplate jdbc;
    private final TemizlikOtomasyonService temizlikOtomasyonService;
    private final EmailBildirimService emailBildirimService;

    public ResepsiyonController(JdbcTemplate jdbc,
                                TemizlikOtomasyonService temizlikOtomasyonService,
                                EmailBildirimService emailBildirimService) {
        this.jdbc = jdbc;
        this.temizlikOtomasyonService = temizlikOtomasyonService;
        this.emailBildirimService = emailBildirimService;
    }

    // 1. Günlük Giriş / Çıkış Listesi (VIEW üzerinden)
    @GetMapping("/gunluk-liste")
    public List<Map<String, Object>> gunlukListe() {
        return jdbc.queryForList("SELECT * FROM vw_bugun_giris_cikis");
    }

    // 2. Aktif Konaklayanlar + Borç Özeti
    @GetMapping("/aktif-konaklamalar")
    public List<Map<String, Object>> aktifKonaklamalar() {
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
    public List<Map<String, Object>> odaDurumlari() {
        return jdbc.queryForList("SELECT * FROM vw_oda_temizlik_durumu ORDER BY oda_numarasi ASC");
    }

    // 3b. Oda Durumu Güncelleme (Örn: temizlikte -> bos)
    @PutMapping("/odalar/{odaId}/durum")
    @Transactional
    public Map<String, Object> odaDurumuGuncelle(
            @PathVariable int odaId,
            @RequestBody Map<String, String> body,
            Authentication auth) {
        String yeniDurum = body.get("durum") != null ? body.get("durum").trim().toLowerCase(Locale.ENGLISH) : "";
        if (!GECERLI_ODA_DURUMLARI.contains(yeniDurum)) {
            throw new IllegalArgumentException("Geçersiz oda durumu: " + yeniDurum);
        }

        List<Map<String, Object>> mevcut = jdbc.queryForList("SELECT durum FROM oda WHERE id = ?", odaId);
        if (mevcut.isEmpty()) {
            throw new IllegalArgumentException("Oda bulunamadı: #" + odaId);
        }
        String eskiDurum = String.valueOf(mevcut.get(0).get("durum"));

        jdbc.update("UPDATE oda SET durum = ? WHERE id = ?", yeniDurum, odaId);

        // Temizlikten boşa geçildiyse temizlik kaydı oluştur
        if ("temizlikte".equals(eskiDurum) && "bos".equals(yeniDurum)) {
            Integer personelId = resolvePersonelId(auth);
            if (personelId != null) {
                jdbc.update(
                        "INSERT INTO temizlikkaydi (oda_id, personel_id, tarih, durum) VALUES (?, ?, CURRENT_TIMESTAMP, 'tamamlandi')",
                        odaId, personelId);
            }
        }

        return Map.of("mesaj", "Oda durumu '" + yeniDurum + "' olarak güncellendi.");
    }

    // 4. Ek Hizmet Listesi
    @GetMapping("/ek-hizmetler")
    public List<Map<String, Object>> ekHizmetler() {
        return jdbc.queryForList("SELECT id, hizmet_adi, birim_fiyat FROM ekhizmet ORDER BY hizmet_adi");
    }

    // 5. Konaklamaya Ek Hizmet Ekleme
    @PostMapping("/ek-hizmet-ekle")
    @Transactional
    public Map<String, Object> ekHizmetEkle(@RequestBody Map<String, Object> body) {
        if (body.get("konaklamaId") == null || body.get("ekHizmetId") == null) {
            throw new IllegalArgumentException("Konaklama ID ve Ek Hizmet ID zorunludur.");
        }
        int konaklamaId = Integer.parseInt(body.get("konaklamaId").toString());
        int ekHizmetId = Integer.parseInt(body.get("ekHizmetId").toString());
        int adet = Integer.parseInt(body.getOrDefault("adet", 1).toString());
        if (adet <= 0) {
            throw new IllegalArgumentException("Adet en az 1 olmalıdır.");
        }

        Integer aktifKonaklama = jdbc.queryForObject(
                "SELECT COUNT(*) FROM konaklama WHERE id = ? AND gercek_cikis IS NULL",
                Integer.class, konaklamaId);
        if (aktifKonaklama == null || aktifKonaklama == 0) {
            throw new IllegalArgumentException("Aktif konaklama kaydı bulunamadı: #" + konaklamaId);
        }

        jdbc.update("""
            INSERT INTO konaklamahizmeti (konaklama_id, ek_hizmet_id, adet, tarih)
            VALUES (?, ?, ?, CURRENT_TIMESTAMP)
        """, konaklamaId, ekHizmetId, adet);

        return Map.of("mesaj", "Ek hizmet başarıyla eklendi.");
    }

    // 6. Toplam Borç Hesaplama (Stored Procedure çağrısı)
    @GetMapping("/konaklama-tutar/{konaklamaId}")
    public Map<String, Object> konaklamaTutar(@PathVariable int konaklamaId) {
        Integer exists = jdbc.queryForObject("SELECT COUNT(*) FROM konaklama WHERE id = ?", Integer.class, konaklamaId);
        if (exists == null || exists == 0) {
            throw new IllegalArgumentException("Konaklama bulunamadı: #" + konaklamaId);
        }
        return jdbc.queryForMap("SELECT * FROM sp_konaklama_tutari_hesapla(?)", konaklamaId);
    }

    // 7. Check-in (Trigger odayı otomatik 'dolu', rezervasyonu 'aktif' yapar)
    @PostMapping("/check-in/{rezervasyonId}")
    @Transactional
    public Map<String, Object> checkIn(@PathVariable int rezervasyonId, Authentication auth) {
        List<Map<String, Object>> rezList = jdbc.queryForList(
                "SELECT id, durum FROM rezervasyon WHERE id = ?", rezervasyonId);
        if (rezList.isEmpty()) {
            throw new IllegalArgumentException("Rezervasyon bulunamadı: #" + rezervasyonId);
        }
        String durum = String.valueOf(rezList.get(0).get("durum"));
        if ("iptal".equalsIgnoreCase(durum) || "tamamlandi".equalsIgnoreCase(durum)) {
            throw new IllegalStateException("Bu rezervasyon durumu check-in için uygun değil: " + durum);
        }

        Integer mevcutKonaklama = jdbc.queryForObject(
                "SELECT COUNT(*) FROM konaklama WHERE rezervasyon_id = ?", Integer.class, rezervasyonId);
        if (mevcutKonaklama != null && mevcutKonaklama > 0) {
            throw new IllegalStateException("Bu rezervasyon için zaten check-in yapılmış.");
        }

        Integer personelId = resolvePersonelId(auth);
        if (personelId == null) {
            throw new IllegalStateException("Check-in için geçerli personel kaydı bulunamadı.");
        }

        jdbc.update("""
            INSERT INTO konaklama (rezervasyon_id, gercek_giris, giris_yapan_personel_id)
            VALUES (?, CURRENT_TIMESTAMP, ?)
        """, rezervasyonId, personelId);

        jdbc.update("UPDATE rezervasyon SET durum = 'aktif' WHERE id = ?", rezervasyonId);
        emailBildirimService.rezervasyonBildirimiGonder((long) rezervasyonId, "Check-in İşleminiz Tamamlandı", "Otelimize hoş geldiniz!");
        return Map.of("mesaj", "Check-in tamamlandı, oda durumu güncellendi.");
    }

    // 8. Check-out + Ödeme (TEK TRANSACTION — Hata olursa ROLLBACK)
    @PostMapping("/check-out")
    @Transactional
    public Map<String, Object> checkOut(@RequestBody Map<String, Object> body, Authentication auth) {
        if (body.get("konaklamaId") == null || body.get("tutar") == null) {
            throw new IllegalArgumentException("Konaklama ID ve tutar zorunludur.");
        }
        int konaklamaId = Integer.parseInt(body.get("konaklamaId").toString());
        BigDecimal tutar = new BigDecimal(body.get("tutar").toString());
        String odemeTuru = body.getOrDefault("odemeTuru", "kart").toString().trim().toLowerCase(Locale.ENGLISH);

        if (tutar.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("Ödeme tutarı 0'dan büyük olmalıdır.");
        }
        if (!GECERLI_ODEME_TURLERI.contains(odemeTuru)) {
            throw new IllegalArgumentException("Geçersiz ödeme türü. İzin verilenler: nakit, kart, havale, eft.");
        }

        List<Map<String, Object>> konaklamaRows = jdbc.queryForList(
                "SELECT id, gercek_cikis FROM konaklama WHERE id = ?", konaklamaId);
        if (konaklamaRows.isEmpty()) {
            throw new IllegalArgumentException("Konaklama bulunamadı: #" + konaklamaId);
        }
        if (konaklamaRows.get(0).get("gercek_cikis") != null) {
            throw new IllegalStateException("Bu konaklama için zaten check-out yapılmış.");
        }

        Integer personelId = resolvePersonelId(auth);

        // 1) Ödemeyi kaydet
        jdbc.update("""
            INSERT INTO odeme (konaklama_id, tutar, odeme_turu, tarih)
            VALUES (?, ?, ?, CURRENT_TIMESTAMP)
        """, konaklamaId, tutar, odemeTuru);

        // 2) Konaklamayı kapat (Trigger odayı otomatik 'temizlikte' yapar)
        jdbc.update("""
            UPDATE konaklama SET gercek_cikis = CURRENT_TIMESTAMP, cikis_yapan_personel_id = ?
            WHERE id = ?
        """, personelId, konaklamaId);

        // 3) Rezervasyonu tamamla ve oda/rezervasyon bilgilerini al
        List<Map<String, Object>> konaklamaBilgi = jdbc.queryForList("""
            SELECT k.rezervasyon_id, r.oda_id
            FROM konaklama k
            JOIN rezervasyon r ON r.id = k.rezervasyon_id
            WHERE k.id = ?
        """, konaklamaId);

        jdbc.update("""
            UPDATE rezervasyon SET durum = 'tamamlandi'
            WHERE id = (SELECT rezervasyon_id FROM konaklama WHERE id = ?)
        """, konaklamaId);

        // 4) Açık vardiya varsa kasa toplamını güncelle
        List<Map<String, Object>> acikVardiya = jdbc.queryForList(
                "SELECT id FROM vardiya_kaydi WHERE durum = 'ACIK' ORDER BY id DESC LIMIT 1");
        if (!acikVardiya.isEmpty()) {
            int vardiyaId = ((Number) acikVardiya.get(0).get("id")).intValue();
            if ("nakit".equals(odemeTuru)) {
                jdbc.update("UPDATE vardiya_kaydi SET nakit_toplam = COALESCE(nakit_toplam, 0) + ? WHERE id = ?", tutar, vardiyaId);
            } else if ("kart".equals(odemeTuru)) {
                jdbc.update("UPDATE vardiya_kaydi SET kart_toplam = COALESCE(kart_toplam, 0) + ? WHERE id = ?", tutar, vardiyaId);
            } else {
                jdbc.update("UPDATE vardiya_kaydi SET havale_toplam = COALESCE(havale_toplam, 0) + ? WHERE id = ?", tutar, vardiyaId);
            }
        }

        // 5) Check-out sonrası otomatik temizlik personeli ata & müşteriye e-posta gönder
        String atananPersonel = null;
        if (!konaklamaBilgi.isEmpty()) {
            Long rezId = ((Number) konaklamaBilgi.get(0).get("rezervasyon_id")).longValue();
            Long odaId = ((Number) konaklamaBilgi.get(0).get("oda_id")).longValue();
            atananPersonel = temizlikOtomasyonService.cikisSonrasiOtomatikPersonelAta(
                    odaId, auth != null ? auth.getName() : "resepsiyon");
            emailBildirimService.rezervasyonBildirimiGonder(
                    rezId, "Check-out ve Ödeme İşleminiz Tamamlandı",
                    "Ödenen tutar: " + tutar + " TL (" + odemeTuru + "). Bizi tercih ettiğiniz için teşekkür ederiz.");
        }

        String mesaj = "Check-out ve ödeme başarıyla tamamlandı." +
                (atananPersonel != null ? " Oda temizliği için " + atananPersonel + " otomatik atandı." : "");
        return Map.of("mesaj", mesaj);
    }

    // 9. Misafir Arama & Listeleme
    @GetMapping("/misafirler")
    public List<Map<String, Object>> misafirleriAra(@RequestParam(required = false, defaultValue = "") String q) {
        String arama = "%" + q.trim().toLowerCase(Locale.ENGLISH) + "%";
        return jdbc.queryForList("""
            SELECT m.id, m.ad, m.soyad, m.kimlik_no, m.telefon, m.eposta,
                   COALESCE(m.sadakat_puani, 0) AS sadakat_puani,
                   COALESCE(m.kara_liste, false) AS kara_liste,
                   (SELECT COUNT(*) FROM rezervasyon r WHERE r.misafir_id = m.id) AS rez_sayisi
            FROM misafir m
            WHERE LOWER(m.ad || ' ' || m.soyad) LIKE ?
               OR LOWER(m.eposta) LIKE ?
               OR LOWER(m.telefon) LIKE ?
               OR LOWER(m.kimlik_no) LIKE ?
            ORDER BY m.id DESC
            LIMIT 50
        """, arama, arama, arama, arama);
    }

    // 10. Rezervasyon Listesi & Durum Güncelleme
    @GetMapping("/rezervasyonlar")
    public List<Map<String, Object>> rezervasyonlar(@RequestParam(required = false, defaultValue = "ALL") String durum) {
        if (durum != null && !durum.isBlank() && !"ALL".equalsIgnoreCase(durum)) {
            return jdbc.queryForList("""
                SELECT r.id, m.ad || ' ' || m.soyad AS misafir_adi, o.oda_numarasi,
                       r.giris_tarihi, r.cikis_tarihi, r.kisi_sayisi,
                       COALESCE(r.toplam_tutar, 0) AS toplam_tutar, r.durum
                FROM rezervasyon r
                JOIN misafir m ON m.id = r.misafir_id
                JOIN oda o ON o.id = r.oda_id
                WHERE r.durum = ?
                ORDER BY r.id DESC
                LIMIT 60
            """, durum.trim().toLowerCase(Locale.ENGLISH));
        }
        return jdbc.queryForList("""
            SELECT r.id, m.ad || ' ' || m.soyad AS misafir_adi, o.oda_numarasi,
                   r.giris_tarihi, r.cikis_tarihi, r.kisi_sayisi,
                   COALESCE(r.toplam_tutar, 0) AS toplam_tutar, r.durum
            FROM rezervasyon r
            JOIN misafir m ON m.id = r.misafir_id
            JOIN oda o ON o.id = r.oda_id
            ORDER BY r.id DESC
            LIMIT 60
        """);
    }

    @PutMapping("/rezervasyonlar/{id}/durum")
    @Transactional
    public Map<String, Object> rezervasyonDurumuGuncelle(@PathVariable int id, @RequestBody Map<String, String> body, Authentication auth) {
        String yeniDurum = body.get("durum") != null ? body.get("durum").trim().toLowerCase(Locale.ENGLISH) : "";
        if (!GECERLI_REZ_DURUMLARI.contains(yeniDurum)) {
            throw new IllegalArgumentException("Geçersiz rezervasyon durumu: " + yeniDurum);
        }
        int updated = jdbc.update("UPDATE rezervasyon SET durum = ? WHERE id = ?", yeniDurum, id);
        if (updated == 0) {
            throw new IllegalArgumentException("Rezervasyon bulunamadı: #" + id);
        }
        String ekstra = "";
        if ("onayli".equals(yeniDurum)) {
            emailBildirimService.rezervasyonBildirimiGonder((long) id, "Rezervasyonunuz Onaylandı", "Konaklamanız için sabırsızlanıyoruz.");
        } else if ("iptal".equals(yeniDurum)) {
            emailBildirimService.rezervasyonBildirimiGonder((long) id, "Rezervasyonunuz İptal Edildi", null);
        } else if ("tamamlandi".equals(yeniDurum)) {
            List<Map<String, Object>> odaRows = jdbc.queryForList("SELECT oda_id FROM rezervasyon WHERE id = ?", id);
            if (!odaRows.isEmpty()) {
                Long odaId = ((Number) odaRows.get(0).get("oda_id")).longValue();
                String atanan = temizlikOtomasyonService.cikisSonrasiOtomatikPersonelAta(odaId, auth != null ? auth.getName() : "resepsiyon");
                if (atanan != null) ekstra = " Temizlik için " + atanan + " otomatik atandı.";
            }
            emailBildirimService.rezervasyonBildirimiGonder((long) id, "Check-out İşleminiz Tamamlandı", "Bizi tercih ettiğiniz için teşekkür ederiz.");
        }
        return Map.of("mesaj", "Rezervasyon #" + id + " durumu '" + yeniDurum + "' olarak güncellendi." + ekstra);
    }

    // 10b. Resepsiyon Doğrudan Yeni Rezervasyon Oluşturma
    @PostMapping("/rezervasyon-olustur")
    @Transactional
    public Map<String, Object> resepsiyonRezervasyonOlustur(@RequestBody Map<String, Object> body, Authentication auth) {
        if (body.get("odaId") == null || body.get("girisTarihi") == null || body.get("cikisTarihi") == null) {
            throw new IllegalArgumentException("Oda, giriş tarihi ve çıkış tarihi zorunludur.");
        }

        int odaId = Integer.parseInt(body.get("odaId").toString());
        LocalDate giris = LocalDate.parse(body.get("girisTarihi").toString());
        LocalDate cikis = LocalDate.parse(body.get("cikisTarihi").toString());
        int kisiSayisi = body.get("kisiSayisi") != null ? Integer.parseInt(body.get("kisiSayisi").toString()) : 1;

        if (giris.isBefore(LocalDate.now())) {
            throw new IllegalArgumentException("Giriş tarihi bugünden önce olamaz.");
        }
        if (!cikis.isAfter(giris)) {
            throw new IllegalArgumentException("Çıkış tarihi giriş tarihinden sonra olmalıdır.");
        }
        if (kisiSayisi < 1) {
            throw new IllegalArgumentException("Kişi sayısı en az 1 olmalıdır.");
        }

        // Misafir çöz veya yeni misafir oluştur
        int misafirId;
        boolean yeniMisafir = Boolean.parseBoolean(String.valueOf(body.getOrDefault("yeniMisafir", false)));
        if (yeniMisafir) {
            String ad = body.get("ad") != null ? body.get("ad").toString().trim() : "";
            String soyad = body.get("soyad") != null ? body.get("soyad").toString().trim() : "";
            String kimlikNo = body.get("kimlikNo") != null ? body.get("kimlikNo").toString().trim() : "";
            String telefon = body.get("telefon") != null ? body.get("telefon").toString().trim() : "";
            String eposta = body.get("eposta") != null ? body.get("eposta").toString().trim() : "";
            String adres = body.get("adres") != null ? body.get("adres").toString().trim() : "";
            if (ad.isBlank() || soyad.isBlank() || kimlikNo.isBlank() || telefon.isBlank() || eposta.isBlank()) {
                throw new IllegalArgumentException("Yeni misafir için ad, soyad, kimlik no, telefon ve e-posta zorunludur.");
            }
            misafirId = jdbc.queryForObject("""
                INSERT INTO misafir (ad, soyad, kimlik_no, telefon, eposta, dogum_tarihi, adres)
                VALUES (?, ?, ?, ?, ?, DATE '1995-01-01', ?) RETURNING id
            """, Integer.class, ad, soyad, kimlikNo, telefon, eposta, adres);
        } else {
            if (body.get("misafirId") == null) {
                throw new IllegalArgumentException("Lütfen mevcut bir misafir seçin veya yeni misafir bilgilerini girin.");
            }
            misafirId = Integer.parseInt(body.get("misafirId").toString());
        }

        List<Map<String, Object>> odaRows = jdbc.queryForList("""
            SELECT o.id, o.durum, ot.temel_fiyat, ot.kapasite
            FROM oda o JOIN odatipi ot ON ot.id = o.oda_tipi_id
            WHERE o.id = ?
        """, odaId);
        if (odaRows.isEmpty()) {
            throw new IllegalArgumentException("Seçilen oda bulunamadı.");
        }
        String odaDurum = String.valueOf(odaRows.get(0).get("durum"));
        if ("bakimda".equalsIgnoreCase(odaDurum)) {
            throw new IllegalStateException("Bakımda olan odaya rezervasyon yapılamaz.");
        }
        int kapasite = ((Number) odaRows.get(0).get("kapasite")).intValue();
        if (kisiSayisi > kapasite) {
            throw new IllegalArgumentException("Kişi sayısı oda kapasitesini (" + kapasite + ") aşıyor.");
        }

        Integer cakisma = jdbc.queryForObject("""
            SELECT COUNT(*) FROM rezervasyon
            WHERE oda_id = ? AND durum IN ('beklemede', 'onayli', 'aktif')
              AND giris_tarihi < ? AND cikis_tarihi > ?
        """, Integer.class, odaId, cikis, giris);
        if (cakisma != null && cakisma > 0) {
            throw new IllegalStateException("Seçilen tarihler arasında bu oda zaten rezerve edilmiştir.");
        }

        long gece = ChronoUnit.DAYS.between(giris, cikis);
        BigDecimal gecelik = new BigDecimal(odaRows.get(0).get("temel_fiyat").toString());
        BigDecimal toplamTutar = gecelik.multiply(BigDecimal.valueOf(gece));

        Integer yeniRezId = jdbc.queryForObject("""
            INSERT INTO rezervasyon (misafir_id, oda_id, giris_tarihi, cikis_tarihi, kisi_sayisi, toplam_tutar, durum)
            VALUES (?, ?, ?, ?, ?, ?, 'onayli') RETURNING id
        """, Integer.class, misafirId, odaId, giris, cikis, kisiSayisi, toplamTutar);

        Object ekObj = body.get("ekHizmetIds");
        if (ekObj instanceof List<?> ekIds && !ekIds.isEmpty()) {
            BigDecimal ekToplam = BigDecimal.ZERO;
            for (Object idObj : ekIds) {
                int hid = Integer.parseInt(idObj.toString());
                List<Map<String, Object>> hRows = jdbc.queryForList("SELECT birim_fiyat FROM ekhizmet WHERE id = ?", hid);
                if (!hRows.isEmpty()) {
                    BigDecimal hFiyat = new BigDecimal(hRows.get(0).get("birim_fiyat").toString());
                    ekToplam = ekToplam.add(hFiyat);
                    jdbc.update(
                            "INSERT INTO rezervasyon_ek_hizmet (rezervasyon_id, ek_hizmet_id, adet, toplam_tutar) VALUES (?, ?, 1, ?)",
                            yeniRezId, hid, hFiyat);
                }
            }
            toplamTutar = toplamTutar.add(ekToplam);
            jdbc.update("UPDATE rezervasyon SET toplam_tutar = ? WHERE id = ?", toplamTutar, yeniRezId);
        }

        emailBildirimService.rezervasyonBildirimiGonder(
                yeniRezId.longValue(), "Rezervasyonunuz Onaylandı",
                "Resepsiyon tarafından oluşturuldu (" + (auth != null ? auth.getName() : "resepsiyon") + ").");

        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("id", yeniRezId);
        resp.put("toplamTutar", toplamTutar);
        resp.put("mesaj", "Rezervasyon #" + yeniRezId + " başarıyla oluşturuldu (Toplam: " + toplamTutar + " ₺).");
        return resp;
    }

    // 11. Vardiya & Kasa Takibi
    @GetMapping("/vardiya")
    public Map<String, Object> vardiyaOzeti() {
        List<Map<String, Object>> acik = jdbc.queryForList("""
            SELECT v.id, v.personel_id,
                   COALESCE(p.ad || ' ' || p.soyad, 'Sistem') AS personel_adi,
                   v.baslangic_zamani, v.bitis_zamani,
                   COALESCE(v.nakit_toplam, 0) AS nakit_toplam,
                   COALESCE(v.kart_toplam, 0) AS kart_toplam,
                   COALESCE(v.havale_toplam, 0) AS havale_toplam,
                   v.durum, COALESCE(v.notlar, '') AS notlar
            FROM vardiya_kaydi v
            LEFT JOIN personel p ON p.id = v.personel_id
            WHERE v.durum = 'ACIK'
            ORDER BY v.id DESC LIMIT 1
        """);

        List<Map<String, Object>> gecmis = jdbc.queryForList("""
            SELECT v.id, COALESCE(p.ad || ' ' || p.soyad, 'Sistem') AS personel_adi,
                   v.baslangic_zamani, v.bitis_zamani,
                   COALESCE(v.nakit_toplam, 0) AS nakit_toplam,
                   COALESCE(v.kart_toplam, 0) AS kart_toplam,
                   COALESCE(v.havale_toplam, 0) AS havale_toplam,
                   v.durum, COALESCE(v.notlar, '') AS notlar
            FROM vardiya_kaydi v
            LEFT JOIN personel p ON p.id = v.personel_id
            ORDER BY v.id DESC LIMIT 10
        """);

        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("aktifVardiya", acik.isEmpty() ? null : acik.get(0));
        resp.put("gecmis", gecmis);
        return resp;
    }

    @PostMapping("/vardiya/ac")
    @Transactional
    public Map<String, Object> vardiyaAc(@RequestBody(required = false) Map<String, String> body, Authentication auth) {
        Integer acikSayisi = jdbc.queryForObject("SELECT COUNT(*) FROM vardiya_kaydi WHERE durum = 'ACIK'", Integer.class);
        if (acikSayisi != null && acikSayisi > 0) {
            throw new IllegalStateException("Zaten açık bir vardiya bulunuyor. Önce mevcut vardiyayı kapatın.");
        }
        Integer personelId = resolvePersonelId(auth);
        String notlar = (body != null && body.get("notlar") != null) ? body.get("notlar").trim() : "";
        jdbc.update("""
            INSERT INTO vardiya_kaydi (personel_id, baslangic_zamani, nakit_toplam, kart_toplam, havale_toplam, durum, notlar)
            VALUES (?, CURRENT_TIMESTAMP, 0, 0, 0, 'ACIK', ?)
        """, personelId, notlar);
        return Map.of("mesaj", "Yeni vardiya açıldı.");
    }

    @PostMapping("/vardiya/kapat")
    @Transactional
    public Map<String, Object> vardiyaKapat(@RequestBody(required = false) Map<String, String> body) {
        List<Map<String, Object>> acik = jdbc.queryForList(
                "SELECT id FROM vardiya_kaydi WHERE durum = 'ACIK' ORDER BY id DESC LIMIT 1");
        if (acik.isEmpty()) {
            throw new IllegalStateException("Kapatılacak açık vardiya bulunamadı.");
        }
        int vardiyaId = ((Number) acik.get(0).get("id")).intValue();
        String notlar = (body != null && body.get("notlar") != null) ? body.get("notlar").trim() : null;
        if (notlar != null && !notlar.isBlank()) {
            jdbc.update(
                    "UPDATE vardiya_kaydi SET durum = 'KAPALI', bitis_zamani = CURRENT_TIMESTAMP, notlar = ? WHERE id = ?",
                    notlar, vardiyaId);
        } else {
            jdbc.update(
                    "UPDATE vardiya_kaydi SET durum = 'KAPALI', bitis_zamani = CURRENT_TIMESTAMP WHERE id = ?",
                    vardiyaId);
        }
        return Map.of("mesaj", "Vardiya #" + vardiyaId + " başarıyla kapatıldı.");
    }

    private Integer resolvePersonelId(Authentication auth) {
        if (auth != null && auth.getName() != null) {
            List<Map<String, Object>> rows = jdbc.queryForList(
                    "SELECT personel_id FROM kullanici WHERE kullanici_adi = ? AND personel_id IS NOT NULL",
                    auth.getName());
            if (!rows.isEmpty() && rows.get(0).get("personel_id") != null) {
                return ((Number) rows.get(0).get("personel_id")).intValue();
            }
        }
        List<Map<String, Object>> fallback = jdbc.queryForList(
                "SELECT id FROM personel WHERE gorev = 'resepsiyon' ORDER BY id ASC LIMIT 1");
        if (!fallback.isEmpty()) {
            return ((Number) fallback.get(0).get("id")).intValue();
        }
        List<Map<String, Object>> anyPersonel = jdbc.queryForList("SELECT id FROM personel ORDER BY id ASC LIMIT 1");
        return anyPersonel.isEmpty() ? null : ((Number) anyPersonel.get(0).get("id")).intValue();
    }
}
