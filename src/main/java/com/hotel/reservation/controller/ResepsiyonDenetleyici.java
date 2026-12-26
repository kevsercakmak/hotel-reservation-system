package com.hotel.reservation.controller;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import com.hotel.reservation.security.KisiselVeriMaskeleme;
import com.hotel.reservation.service.EpostaBildirimServisi;
import com.hotel.reservation.service.FiyatlamaServisi;
import com.hotel.reservation.service.TemizlikOtomasyonServisi;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/resepsiyon")
public class ResepsiyonDenetleyici {

    private static final Set<String> GECERLI_ODA_DURUMLARI = Set.of("bos", "dolu", "temizlikte", "bakimda");
    private static final Set<String> GECERLI_ODEME_TURLERI = Set.of("nakit", "kart");
    private static final Set<String> GECERLI_REZ_DURUMLARI = Set.of("beklemede", "onayli", "iptal");

    private final JdbcTemplate jdbc;
    private final TemizlikOtomasyonServisi temizlikOtomasyonService;
    private final EpostaBildirimServisi emailBildirimService;
    private final FiyatlamaServisi fiyatlamaService;

    public ResepsiyonDenetleyici(JdbcTemplate jdbc,
                                TemizlikOtomasyonServisi temizlikOtomasyonService,
                                EpostaBildirimServisi emailBildirimService) {
        this(jdbc, temizlikOtomasyonService, emailBildirimService, new FiyatlamaServisi(jdbc));
    }

    @Autowired
    public ResepsiyonDenetleyici(JdbcTemplate jdbc,
                                TemizlikOtomasyonServisi temizlikOtomasyonService,
                                EpostaBildirimServisi emailBildirimService,
                                FiyatlamaServisi fiyatlamaService) {
        this.jdbc = jdbc;
        this.temizlikOtomasyonService = temizlikOtomasyonService;
        this.emailBildirimService = emailBildirimService;
        this.fiyatlamaService = fiyatlamaService;
    }

    // 1. Günlük Giriş / Çıkış Listesi (VIEW üzerinden)
    @GetMapping("/gunluk-liste")
    public List<Map<String, Object>> gunlukListe() {
        return jdbc.queryForList("SELECT * FROM vw_bugun_giris_cikis");
    }

    // 2. Aktif Konaklayanlar + İşlemi Yapan Personel + Gerçek Giriş Zamanı
    @GetMapping("/aktif-konaklamalar")
    public List<Map<String, Object>> aktifKonaklamalar() {
        return jdbc.queryForList("""
            SELECT k.id AS konaklama_id, r.id AS rezervasyon_id,
                   TRIM(m.ad || ' ' || COALESCE(m.soyad, '')) AS misafir_ad,
                   o.oda_numarasi, o.durum AS oda_durumu,
                   TO_CHAR(r.giris_tarihi, 'YYYY-MM-DD') AS giris_tarihi,
                   TO_CHAR(r.cikis_tarihi, 'YYYY-MM-DD') AS cikis_tarihi,
                   r.kisi_sayisi,
                   TO_CHAR(k.gercek_giris, 'YYYY-MM-DD HH24:MI') AS gercek_giris,
                   COALESCE(NULLIF(TRIM(pg.ad || ' ' || COALESCE(pg.soyad, '')), ''), '-') AS giris_personel
            FROM konaklama k
            JOIN rezervasyon r ON r.id = k.rezervasyon_id
            JOIN misafir m ON m.id = r.misafir_id
            JOIN oda o ON o.id = r.oda_id
            LEFT JOIN personel pg ON pg.id = k.giris_yapan_personel_id
            WHERE k.gercek_cikis IS NULL
            ORDER BY r.cikis_tarihi ASC
        """);
    }

    // 2b. Tamamlanan Konaklamalar & Ödeme Geçmişi (Konaklama personeli + Ödeme türü/tutar/tarih)
    @GetMapping("/tamamlanan-konaklamalar")
    public List<Map<String, Object>> tamamlananKonaklamalar() {
        return jdbc.queryForList("""
            SELECT k.id AS konaklama_id, r.id AS rezervasyon_id,
                   TRIM(m.ad || ' ' || COALESCE(m.soyad, '')) AS misafir_ad,
                   o.oda_numarasi,
                   TO_CHAR(k.gercek_giris, 'YYYY-MM-DD HH24:MI') AS gercek_giris,
                   TO_CHAR(k.gercek_cikis, 'YYYY-MM-DD HH24:MI') AS gercek_cikis,
                   COALESCE(NULLIF(TRIM(pg.ad || ' ' || COALESCE(pg.soyad, '')), ''), '-') AS giris_personel,
                   COALESCE(NULLIF(TRIM(pc.ad || ' ' || COALESCE(pc.soyad, '')), ''), '-') AS cikis_personel,
                   STRING_AGG(DISTINCT od.odeme_turu, ', ') AS odeme_turu,
                   SUM(od.tutar) AS odeme_tutari,
                   TO_CHAR(MAX(od.tarih), 'YYYY-MM-DD HH24:MI') AS odeme_tarihi
            FROM konaklama k
            JOIN rezervasyon r ON r.id = k.rezervasyon_id
            JOIN misafir m ON m.id = r.misafir_id
            JOIN oda o ON o.id = r.oda_id
            LEFT JOIN personel pg ON pg.id = k.giris_yapan_personel_id
            LEFT JOIN personel pc ON pc.id = k.cikis_yapan_personel_id
            LEFT JOIN odeme od ON od.konaklama_id = k.id
            WHERE k.gercek_cikis IS NOT NULL
            GROUP BY k.id, r.id, m.ad, m.soyad, o.oda_numarasi, k.gercek_giris, k.gercek_cikis,
                     pg.ad, pg.soyad, pc.ad, pc.soyad
            ORDER BY k.gercek_cikis DESC
            LIMIT 25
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

        List<Map<String, Object>> mevcut = jdbc.queryForList("SELECT oda_numarasi, durum FROM oda WHERE id = ?", odaId);
        if (mevcut.isEmpty()) {
            throw new IllegalArgumentException("Oda bulunamadı: #" + odaId);
        }
        String odaNo = String.valueOf(mevcut.get(0).get("oda_numarasi"));
        String eskiDurum = String.valueOf(mevcut.get(0).get("durum"));

        jdbc.update("UPDATE oda SET durum = ? WHERE id = ?", yeniDurum, odaId);

        // Temizlikten boşa geçildiyse temizlik kaydı ve açık temizlik görevlerini tamamla
        if ("temizlikte".equals(eskiDurum) && "bos".equals(yeniDurum)) {
            Integer personelId = resolvePersonelId(auth);
            if (personelId != null) {
                jdbc.update(
                        "INSERT INTO temizlikkaydi (oda_id, personel_id, tarih, durum) VALUES (?, ?, CURRENT_TIMESTAMP, 'tamamlandi')",
                        odaId, personelId);
            }
            jdbc.update(
                    "UPDATE temizlik_gorevleri SET durum = 'tamamlandi' WHERE oda_id = ? AND durum <> 'tamamlandi'",
                    odaId);
        }

        String kim = resolveActor(auth);
        auditKaydet(auth, "ODA_DURUM_GUNCELLEME",
                "islem_yapan = " + kim + " | Oda " + odaNo + " (#" + odaId + "): " + eskiDurum + " -> " + yeniDurum);

        return Map.of("mesaj", "Oda " + odaNo + " durumu '" + yeniDurum + "' olarak güncellendi.");
    }

    // 4. Ek Hizmet Listesi
    @GetMapping("/ek-hizmetler")
    public List<Map<String, Object>> ekHizmetler() {
        return jdbc.queryForList("SELECT id, hizmet_adi, birim_fiyat, COALESCE(aciklama, '') AS aciklama FROM ekhizmet ORDER BY hizmet_adi");
    }

    // 4b. Yeni Ek Hizmet Seçeneği Tanımlama (Sadece Resepsiyon)
    @PostMapping("/ek-hizmet-tanimla")
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> yeniEkHizmetTanimla(@RequestBody Map<String, Object> body, Authentication auth) {
        requireReceptionRole(auth);
        String hizmetAdi = body.get("hizmetAdi") != null ? body.get("hizmetAdi").toString().trim() : "";
        if (hizmetAdi.isBlank()) {
            throw new IllegalArgumentException("Hizmet adı zorunludur.");
        }
        if (body.get("birimFiyat") == null) {
            throw new IllegalArgumentException("Birim fiyat zorunludur.");
        }
        BigDecimal birimFiyat = new BigDecimal(body.get("birimFiyat").toString());
        if (birimFiyat.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("Birim fiyat 0'dan büyük olmalıdır.");
        }
        String aciklama = body.get("aciklama") != null ? body.get("aciklama").toString().trim() : "";

        Integer varMi = jdbc.queryForObject(
                "SELECT COUNT(*) FROM ekhizmet WHERE LOWER(hizmet_adi) = LOWER(?)",
                Integer.class, hizmetAdi);
        if (varMi != null && varMi > 0) {
            throw new IllegalStateException("Bu isimde bir ek hizmet zaten mevcut: " + hizmetAdi);
        }

        Integer yeniId = jdbc.queryForObject(
                "INSERT INTO ekhizmet (hizmet_adi, birim_fiyat, aciklama) VALUES (?, ?, ?) RETURNING id",
                Integer.class, hizmetAdi, birimFiyat, aciklama);

        return Map.of("id", yeniId, "mesaj", "Yeni ek hizmet eklendi: " + hizmetAdi + " (" + birimFiyat + " ₺)");
    }

    // 5. Konaklamaya Ek Hizmet Ekleme (Sadece Resepsiyon)
    @PostMapping("/ek-hizmet-ekle")
    @Transactional
    public Map<String, Object> ekHizmetEkle(@RequestBody Map<String, Object> body, Authentication auth) {
        requireReceptionRole(auth);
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

    // 6. Toplam Borç Hesaplama (Stored Procedure + girişte alınan odeme kaydını düşerek)
    @GetMapping("/konaklama-tutar/{konaklamaId}")
    public Map<String, Object> konaklamaTutar(@PathVariable int konaklamaId) {
        Integer exists = jdbc.queryForObject("SELECT COUNT(*) FROM konaklama WHERE id = ?", Integer.class, konaklamaId);
        if (exists == null || exists == 0) {
            throw new IllegalArgumentException("Konaklama bulunamadı: #" + konaklamaId);
        }
        Map<String, Object> sonuc = new LinkedHashMap<>(
                jdbc.queryForMap("SELECT * FROM sp_konaklama_tutari_hesapla(?)", konaklamaId));
        BigDecimal girisOdeme = jdbc.queryForObject(
                "SELECT COALESCE(SUM(tutar), 0) FROM odeme WHERE konaklama_id = ?", BigDecimal.class, konaklamaId);
        if (girisOdeme == null) girisOdeme = BigDecimal.ZERO;
        BigDecimal genelToplam = toBigDecimal(sonuc.get("p_genel_toplam")).subtract(girisOdeme);
        if (genelToplam.compareTo(BigDecimal.ZERO) < 0) genelToplam = BigDecimal.ZERO;
        sonuc.put("p_giris_odeme", girisOdeme);
        sonuc.put("p_genel_toplam", genelToplam);
        return sonuc;
    }

    // 6b. Check-in & Giriş Ödemesi Öncesi Bilgi Sorgulama
    @GetMapping("/check-in-bilgi/{rezervasyonId}")
    public Map<String, Object> checkInBilgi(@PathVariable int rezervasyonId) {
        List<Map<String, Object>> rows = jdbc.queryForList("""
            SELECT r.id, r.durum,
                   TO_CHAR(r.giris_tarihi, 'YYYY-MM-DD') AS giris_tarihi,
                   TO_CHAR(r.cikis_tarihi, 'YYYY-MM-DD') AS cikis_tarihi,
                   r.kisi_sayisi, COALESCE(r.toplam_tutar, 0) AS toplam_tutar,
                   TRIM(m.ad || ' ' || COALESCE(m.soyad, '')) AS misafir_adi,
                   o.oda_numarasi, o.durum AS oda_durumu,
                   COALESCE((SELECT SUM(od.tutar) FROM odemeler od WHERE od.rezervasyon_id = r.id AND od.durum = 'odendi'), 0) AS on_odenen
            FROM rezervasyon r
            JOIN misafir m ON m.id = r.misafir_id
            JOIN oda o ON o.id = r.oda_id
            WHERE r.id = ?
        """, rezervasyonId);
        if (rows.isEmpty()) {
            throw new IllegalArgumentException("Rezervasyon bulunamadı: #" + rezervasyonId);
        }
        Map<String, Object> r = rows.get(0);
        String durum = String.valueOf(r.get("durum"));
        String odaDurumu = String.valueOf(r.get("oda_durumu"));
        String odaNo = String.valueOf(r.get("oda_numarasi"));
        LocalDate girisTarihi = LocalDate.parse(String.valueOf(r.get("giris_tarihi")));
        LocalDate bugun = LocalDate.now();
        BigDecimal toplamTutar = toBigDecimal(r.get("toplam_tutar"));
        BigDecimal onOdenen = toBigDecimal(r.get("on_odenen"));
        BigDecimal kalanTutar = toplamTutar.subtract(onOdenen);
        if (kalanTutar.compareTo(BigDecimal.ZERO) < 0) kalanTutar = BigDecimal.ZERO;

        Integer mevcutKonaklama = jdbc.queryForObject(
                "SELECT COUNT(*) FROM konaklama WHERE rezervasyon_id = ?", Integer.class, rezervasyonId);

        boolean uygun = true;
        String uyariMesaji = null;
        if ("iptal".equalsIgnoreCase(durum) || "tamamlandi".equalsIgnoreCase(durum)) {
            uygun = false;
            uyariMesaji = "Bu rezervasyon durumu check-in için uygun değil: " + durum;
        } else if (mevcutKonaklama != null && mevcutKonaklama > 0) {
            uygun = false;
            uyariMesaji = "Bu rezervasyon için zaten check-in yapılmış.";
        } else if (!"bos".equalsIgnoreCase(odaDurumu)) {
            uygun = false;
            uyariMesaji = "Oda " + odaNo + " şu anda '" + odaDurumu + "' durumunda olduğu için check-in yapılamaz. Önce odayı 'bos' durumuna alın.";
        } else if (bugun.isBefore(girisTarihi)) {
            uygun = false;
            uyariMesaji = "Otelde / kapıda ödeme ve check-in işlemi giriş tarihinden (" + girisTarihi + ") önce yapılamaz. Yalnızca otele giriş tarihinde ödeme alınabilir.";
        } else if (kalanTutar.compareTo(BigDecimal.ZERO) > 0 && !bugun.equals(girisTarihi)) {
            uygun = false;
            uyariMesaji = "Kapıda / otelde ödeme yalnızca otele giriş tarihinde (" + girisTarihi + ") yapılabilir.";
        }

        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("rezervasyonId", rezervasyonId);
        resp.put("misafirAdi", r.get("misafir_adi"));
        resp.put("odaNumarasi", odaNo);
        resp.put("odaDurumu", odaDurumu);
        resp.put("durum", durum);
        resp.put("girisTarihi", girisTarihi.toString());
        resp.put("cikisTarihi", String.valueOf(r.get("cikis_tarihi")));
        resp.put("kisiSayisi", r.get("kisi_sayisi"));
        resp.put("rezervasyonTutari", toplamTutar);
        resp.put("onOdenenTutar", onOdenen);
        resp.put("kalanTutar", kalanTutar);
        resp.put("bugun", bugun.toString());
        resp.put("girisTarihiUygunMu", uygun);
        resp.put("uyariMesaji", uyariMesaji);
        return resp;
    }

    // 7. Check-in + Girişte Ödeme (TEK TRANSACTION; kapıda ödeme yalnızca giriş tarihinde alınır)
    @PostMapping("/check-in/{rezervasyonId}")
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> checkIn(
            @PathVariable int rezervasyonId,
            @RequestBody(required = false) Map<String, Object> body,
            Authentication auth) {
        List<Map<String, Object>> rezList = jdbc.queryForList("""
                SELECT r.id, r.durum, r.misafir_id, r.oda_id,
                       TO_CHAR(r.giris_tarihi, 'YYYY-MM-DD') AS giris_tarihi,
                       COALESCE(r.toplam_tutar, 0) AS toplam_tutar,
                       o.oda_numarasi, o.durum AS oda_durumu
                FROM rezervasyon r
                JOIN oda o ON o.id = r.oda_id
                WHERE r.id = ?
                FOR UPDATE OF o
            """, rezervasyonId);
        if (rezList.isEmpty()) {
            throw new IllegalArgumentException("Rezervasyon bulunamadı: #" + rezervasyonId);
        }
        Map<String, Object> rez = rezList.get(0);
        String durum = String.valueOf(rez.get("durum"));
        if ("iptal".equalsIgnoreCase(durum) || "tamamlandi".equalsIgnoreCase(durum)) {
            throw new IllegalStateException("Bu rezervasyon durumu check-in için uygun değil: " + durum);
        }
        String odaDurumu = rez.get("oda_durumu") != null ? String.valueOf(rez.get("oda_durumu")) : "bos";
        String odaNo = rez.get("oda_numarasi") != null ? String.valueOf(rez.get("oda_numarasi")) : "";
        if (!"bos".equalsIgnoreCase(odaDurumu)) {
            throw new IllegalStateException("Oda " + odaNo + " şu anda '" + odaDurumu + "' durumunda olduğu için check-in yapılamaz. Önce odayı 'bos' durumuna alın.");
        }

        Integer mevcutKonaklama = jdbc.queryForObject(
                "SELECT COUNT(*) FROM konaklama WHERE rezervasyon_id = ?", Integer.class, rezervasyonId);
        if (mevcutKonaklama != null && mevcutKonaklama > 0) {
            throw new IllegalStateException("Bu rezervasyon için zaten check-in yapılmış.");
        }

        LocalDate girisTarihi = LocalDate.parse(String.valueOf(rez.get("giris_tarihi")));
        LocalDate bugun = LocalDate.now();
        if (bugun.isBefore(girisTarihi)) {
            throw new IllegalStateException("Otelde / kapıda ödeme ve check-in işlemi giriş tarihinden (" + girisTarihi + ") önce yapılamaz. Yalnızca otele giriş tarihinde ödeme alınabilir.");
        }

        BigDecimal rezToplam = toBigDecimal(rez.get("toplam_tutar"));
        BigDecimal onOdenen = jdbc.queryForObject(
                "SELECT COALESCE(SUM(tutar), 0) FROM odemeler WHERE rezervasyon_id = ? AND durum = 'odendi'",
                BigDecimal.class, rezervasyonId);
        if (onOdenen == null) onOdenen = BigDecimal.ZERO;
        BigDecimal kalanTutar = rezToplam.subtract(onOdenen);
        if (kalanTutar.compareTo(BigDecimal.ZERO) < 0) kalanTutar = BigDecimal.ZERO;

        if (kalanTutar.compareTo(BigDecimal.ZERO) > 0 && !bugun.equals(girisTarihi)) {
            throw new IllegalStateException("Kapıda / otelde ödeme yalnızca otele giriş tarihinde (" + girisTarihi + ") yapılabilir.");
        }

        Integer personelId = resolvePersonelId(auth);
        if (personelId == null) {
            throw new IllegalStateException("Check-in için geçerli personel kaydı bulunamadı.");
        }

        Integer konaklamaId = jdbc.queryForObject("""
            INSERT INTO konaklama (rezervasyon_id, gercek_giris, giris_yapan_personel_id)
            VALUES (?, CURRENT_TIMESTAMP, ?) RETURNING id
        """, Integer.class, rezervasyonId, personelId);

        String odemeBilgiNotu = "";
        if (kalanTutar.compareTo(BigDecimal.ZERO) > 0) {
            String odemeTuru = (body != null && body.get("odemeTuru") != null)
                    ? body.get("odemeTuru").toString().trim().toLowerCase(Locale.ENGLISH)
                    : "";
            if (!GECERLI_ODEME_TURLERI.contains(odemeTuru)) {
                throw new IllegalArgumentException("Giriş ödemesi için geçerli bir ödeme türü seçin (nakit veya kart).");
            }
            BigDecimal alinanTutar = (body != null && body.get("tutar") != null && !body.get("tutar").toString().isBlank())
                    ? new BigDecimal(body.get("tutar").toString())
                    : kalanTutar;
            if (alinanTutar.compareTo(BigDecimal.ZERO) <= 0) {
                throw new IllegalArgumentException("Ödeme tutarı 0'dan büyük olmalıdır.");
            }

            jdbc.update("""
                INSERT INTO odeme (konaklama_id, tutar, odeme_turu, tarih)
                VALUES (?, ?, ?, CURRENT_TIMESTAMP)
            """, konaklamaId, alinanTutar, odemeTuru);

            jdbc.update("UPDATE odemeler SET durum = 'odendi' WHERE rezervasyon_id = ? AND durum = 'bekliyor'", rezervasyonId);

            List<Map<String, Object>> acikVardiya = jdbc.queryForList(
                    "SELECT id FROM vardiya_kaydi WHERE durum = 'ACIK' ORDER BY id DESC LIMIT 1");
            if (!acikVardiya.isEmpty()) {
                int vardiyaId = ((Number) acikVardiya.get(0).get("id")).intValue();
                if ("nakit".equals(odemeTuru)) {
                    jdbc.update("UPDATE vardiya_kaydi SET nakit_toplam = COALESCE(nakit_toplam, 0) + ? WHERE id = ?", alinanTutar, vardiyaId);
                } else if ("kart".equals(odemeTuru)) {
                    jdbc.update("UPDATE vardiya_kaydi SET kart_toplam = COALESCE(kart_toplam, 0) + ? WHERE id = ?", alinanTutar, vardiyaId);
                }
            }

            if (onOdenen.compareTo(BigDecimal.ZERO) == 0 && rez.get("misafir_id") != null) {
                jdbc.update("UPDATE misafir SET sadakat_puani = COALESCE(sadakat_puani, 0) + 50 WHERE id = ?",
                        ((Number) rez.get("misafir_id")).longValue());
            }
            odemeBilgiNotu = " Tahsil edilen ödeme: " + alinanTutar + " TL (" + odemeTuru + ").";
        }

        jdbc.update("UPDATE rezervasyon SET durum = 'aktif' WHERE id = ?", rezervasyonId);
        String kim = resolveActor(auth);
        String islemTuru = isAdminOnly(auth) ? "ACIL_CHECK_IN" : "CHECK_IN";
        auditKaydet(auth, islemTuru, "islem_yapan = " + kim + " | Rezervasyon #" + rezervasyonId + " check-in yapıldı." + odemeBilgiNotu);

        emailBildirimService.rezervasyonBildirimiGonder(
                (long) rezervasyonId, "Check-in İşleminiz Tamamlandı",
                "Otelimize hoş geldiniz!" + odemeBilgiNotu);
        return Map.of("mesaj", "Check-in tamamlandı, oda durumu güncellendi." + odemeBilgiNotu + " (İşlem yapan: " + kim + ")");
    }

    // 8. Check-out (Ödeme girişte alınır; burada yalnızca varsa konaklama içi ek harcama farkı tahsil edilir)
    @PostMapping("/check-out")
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> checkOut(@RequestBody Map<String, Object> body, Authentication auth) {
        if (body.get("konaklamaId") == null) {
            throw new IllegalArgumentException("Konaklama ID zorunludur.");
        }
        int konaklamaId = Integer.parseInt(body.get("konaklamaId").toString());
        BigDecimal tutar = BigDecimal.ZERO;
        if (body.get("tutar") != null && !body.get("tutar").toString().isBlank()) {
            tutar = new BigDecimal(body.get("tutar").toString());
        }
        String odemeTuru = body.getOrDefault("odemeTuru", "kart").toString().trim().toLowerCase(Locale.ENGLISH);

        if (tutar.compareTo(BigDecimal.ZERO) < 0) {
            throw new IllegalArgumentException("Ödeme tutarı negatif olamaz.");
        }
        if (tutar.compareTo(BigDecimal.ZERO) > 0 && !GECERLI_ODEME_TURLERI.contains(odemeTuru)) {
            throw new IllegalArgumentException("Geçersiz ödeme türü. İzin verilenler: nakit, kart.");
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

        List<Map<String, Object>> konaklamaBilgi = jdbc.queryForList("""
            SELECT k.rezervasyon_id, r.oda_id
            FROM konaklama k
            JOIN rezervasyon r ON r.id = k.rezervasyon_id
            WHERE k.id = ?
        """, konaklamaId);

        // 1) Konaklamayı kapat
        jdbc.update("""
            UPDATE konaklama SET gercek_cikis = CURRENT_TIMESTAMP, cikis_yapan_personel_id = ?
            WHERE id = ?
        """, personelId, konaklamaId);

        // 2) Kalan ek harcama varsa ödemeyi kaydet (Hata olursa 1. adım dahil TÜM işlem ROLLBACK olur)
        if (tutar.compareTo(BigDecimal.ZERO) > 0) {
            jdbc.update("""
                INSERT INTO odeme (konaklama_id, tutar, odeme_turu, tarih)
                VALUES (?, ?, ?, CURRENT_TIMESTAMP)
            """, konaklamaId, tutar, odemeTuru);

            List<Map<String, Object>> acikVardiya = jdbc.queryForList(
                    "SELECT id FROM vardiya_kaydi WHERE durum = 'ACIK' ORDER BY id DESC LIMIT 1");
            if (!acikVardiya.isEmpty()) {
                int vardiyaId = ((Number) acikVardiya.get(0).get("id")).intValue();
                if ("nakit".equals(odemeTuru)) {
                    jdbc.update("UPDATE vardiya_kaydi SET nakit_toplam = COALESCE(nakit_toplam, 0) + ? WHERE id = ?", tutar, vardiyaId);
                } else if ("kart".equals(odemeTuru)) {
                    jdbc.update("UPDATE vardiya_kaydi SET kart_toplam = COALESCE(kart_toplam, 0) + ? WHERE id = ?", tutar, vardiyaId);
                }
            }
        }

        // 3) Oda durumunu 'temizlikte' ve rezervasyonu 'tamamlandi' yap
        if (!konaklamaBilgi.isEmpty()) {
            Long rezId = ((Number) konaklamaBilgi.get(0).get("rezervasyon_id")).longValue();
            Long odaId = ((Number) konaklamaBilgi.get(0).get("oda_id")).longValue();
            jdbc.update("UPDATE oda SET durum = 'temizlikte' WHERE id = ?", odaId);
            jdbc.update("UPDATE rezervasyon SET durum = 'tamamlandi' WHERE id = ?", rezId);
        }

        // 4) Denetim kaydı, otomatik temizlik personeli atama & müşteriye e-posta gönderimi
        String kim = resolveActor(auth);
        String islemTuru = isAdminOnly(auth) ? "ACIL_CHECK_OUT" : "CHECK_OUT";
        String odemeLog = tutar.compareTo(BigDecimal.ZERO) > 0
                ? " | ek ödeme: " + tutar + " TL (" + odemeTuru + ")"
                : " | ödeme girişte tamamlandı";
        auditKaydet(auth, islemTuru,
                "islem_yapan = " + kim + " | Konaklama #" + konaklamaId + " check-out" + odemeLog);

        String atananPersonel = null;
        if (!konaklamaBilgi.isEmpty()) {
            Long rezId = ((Number) konaklamaBilgi.get(0).get("rezervasyon_id")).longValue();
            Long odaId = ((Number) konaklamaBilgi.get(0).get("oda_id")).longValue();
            atananPersonel = temizlikOtomasyonService.cikisSonrasiOtomatikPersonelAta(odaId, kim);
            String mailEk = tutar.compareTo(BigDecimal.ZERO) > 0
                    ? "Çıkışta ödenen ek tutar: " + tutar + " TL (" + odemeTuru + "). Bizi tercih ettiğiniz için teşekkür ederiz."
                    : "Bizi tercih ettiğiniz için teşekkür ederiz.";
            emailBildirimService.rezervasyonBildirimiGonder(rezId, "Check-out İşleminiz Tamamlandı", mailEk);
        }

        String mesaj = (tutar.compareTo(BigDecimal.ZERO) > 0
                ? "Check-out ve ek ödeme (" + tutar + " ₺) başarıyla tamamlandı"
                : "Check-out başarıyla tamamlandı") +
                " (İşlem yapan: " + kim + ")." +
                (atananPersonel != null ? " Oda temizliği için " + atananPersonel + " otomatik atandı." : "");
        return Map.of("mesaj", mesaj);
    }

    // 9. Misafir Arama & Listeleme (KVKK: liste çıktısı maskeli, arama gerçek değerlerde çalışır)
    @GetMapping("/misafirler")
    public List<Map<String, Object>> misafirleriAra(@RequestParam(required = false, defaultValue = "") String q) {
        String arama = "%" + q.trim().toLowerCase(Locale.ENGLISH) + "%";
        List<Map<String, Object>> rows = jdbc.queryForList("""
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
        for (Map<String, Object> row : rows) {
            row.put("kimlik_no", KisiselVeriMaskeleme.maskTc(row.get("kimlik_no")));
            row.put("telefon", KisiselVeriMaskeleme.maskTelefon(row.get("telefon")));
            row.put("eposta", KisiselVeriMaskeleme.maskEposta(row.get("eposta")));
        }
        return rows;
    }

    // 9b. Misafir Detayı, Konaklama Geçmişi, Ekstra Harcamalar ve Faturalar (KVKK maskeli / denetimli açık erişim)
    @GetMapping("/misafirler/{id}/detay")
    public Map<String, Object> misafirDetay(
            @PathVariable int id,
            @RequestParam(defaultValue = "false") boolean acikPii,
            Authentication auth) {
        List<Map<String, Object>> mRows = jdbc.queryForList("""
            SELECT m.id, m.ad, m.soyad, m.kimlik_no, m.telefon, m.eposta,
                   m.dogum_tarihi, COALESCE(m.adres, '') AS adres,
                   COALESCE(m.sadakat_puani, 0) AS sadakat_puani,
                   COALESCE(m.crm_notu, '') AS crm_notu,
                   COALESCE(m.kara_liste, false) AS kara_liste
            FROM misafir m
            WHERE m.id = ?
        """, id);
        if (mRows.isEmpty()) {
            throw new IllegalArgumentException("Misafir bulunamadı: #" + id);
        }
        Map<String, Object> misafirMap = new LinkedHashMap<>(mRows.get(0));
        if (acikPii) {
            auditKaydet(auth, "KVKK_PII_ERISIM",
                    "islem_yapan = " + resolveActor(auth) + " | Misafir #" + id + " açık kimlik/iletişim verisi görüntülendi");
        } else {
            misafirMap.put("kimlik_no", KisiselVeriMaskeleme.maskTc(misafirMap.get("kimlik_no")));
            misafirMap.put("telefon", KisiselVeriMaskeleme.maskTelefon(misafirMap.get("telefon")));
            misafirMap.put("eposta", KisiselVeriMaskeleme.maskEposta(misafirMap.get("eposta")));
        }

        List<Map<String, Object>> konaklamalar = jdbc.queryForList("""
            SELECT r.id AS rezervasyon_id, o.oda_numarasi, ot.tip_adi AS oda_tipi,
                   TO_CHAR(r.giris_tarihi, 'YYYY-MM-DD') AS giris_tarihi,
                   TO_CHAR(r.cikis_tarihi, 'YYYY-MM-DD') AS cikis_tarihi,
                   r.kisi_sayisi,
                   COALESCE(r.toplam_tutar, 0) AS toplam_tutar, r.durum,
                   k.id AS konaklama_id, k.gercek_giris, k.gercek_cikis
            FROM rezervasyon r
            JOIN oda o ON o.id = r.oda_id
            JOIN odatipi ot ON ot.id = o.oda_tipi_id
            LEFT JOIN konaklama k ON k.rezervasyon_id = r.id
            WHERE r.misafir_id = ?
            ORDER BY r.id DESC
        """, id);

        List<Map<String, Object>> ekHizmetler = jdbc.queryForList("""
            SELECT 'Rezervasyon' AS kaynak, r.id AS rezervasyon_id, o.oda_numarasi,
                   e.hizmet_adi, reh.adet, e.birim_fiyat, reh.toplam_tutar,
                   r.giris_tarihi::TEXT AS tarih
            FROM rezervasyon_ek_hizmet reh
            JOIN rezervasyon r ON r.id = reh.rezervasyon_id
            JOIN oda o ON o.id = r.oda_id
            JOIN ekhizmet e ON e.id = reh.ek_hizmet_id
            WHERE r.misafir_id = ?
            UNION ALL
            SELECT 'Konaklama' AS kaynak, r.id AS rezervasyon_id, o.oda_numarasi,
                   e.hizmet_adi, kh.adet, e.birim_fiyat, (kh.adet * e.birim_fiyat) AS toplam_tutar,
                   TO_CHAR(kh.tarih, 'YYYY-MM-DD HH24:MI') AS tarih
            FROM konaklamahizmeti kh
            JOIN konaklama k ON k.id = kh.konaklama_id
            JOIN rezervasyon r ON r.id = k.rezervasyon_id
            JOIN oda o ON o.id = r.oda_id
            JOIN ekhizmet e ON e.id = kh.ek_hizmet_id
            WHERE r.misafir_id = ?
            ORDER BY rezervasyon_id DESC
        """, id, id);

        List<Map<String, Object>> odemeler = jdbc.queryForList("""
            SELECT 'Online / Fatura' AS kaynak, o.rezervasyon_id, o.fatura_no, o.yontem, o.durum,
                   o.tutar, TO_CHAR(o.odeme_tarihi, 'YYYY-MM-DD HH24:MI') AS tarih
            FROM odemeler o
            JOIN rezervasyon r ON r.id = o.rezervasyon_id
            WHERE r.misafir_id = ?
            UNION ALL
            SELECT 'Resepsiyon Ödeme' AS kaynak, k.rezervasyon_id, ('CHK-' || od.id) AS fatura_no,
                   od.odeme_turu AS yontem, 'odendi' AS durum,
                   od.tutar, TO_CHAR(od.tarih, 'YYYY-MM-DD HH24:MI') AS tarih
            FROM odeme od
            JOIN konaklama k ON k.id = od.konaklama_id
            JOIN rezervasyon r ON r.id = k.rezervasyon_id
            WHERE r.misafir_id = ?
            ORDER BY tarih DESC
        """, id, id);

        BigDecimal rezToplam = BigDecimal.ZERO;
        for (Map<String, Object> r : konaklamalar) {
            if (!"iptal".equalsIgnoreCase(String.valueOf(r.get("durum")))) {
                rezToplam = rezToplam.add(toBigDecimal(r.get("toplam_tutar")));
            }
        }
        BigDecimal ekToplam = BigDecimal.ZERO;
        for (Map<String, Object> h : ekHizmetler) {
            ekToplam = ekToplam.add(toBigDecimal(h.get("toplam_tutar")));
        }
        BigDecimal odenenToplam = BigDecimal.ZERO;
        BigDecimal bekleyenToplam = BigDecimal.ZERO;
        for (Map<String, Object> o : odemeler) {
            BigDecimal t = toBigDecimal(o.get("tutar"));
            if ("bekliyor".equalsIgnoreCase(String.valueOf(o.get("durum")))) {
                bekleyenToplam = bekleyenToplam.add(t);
            } else {
                odenenToplam = odenenToplam.add(t);
            }
        }

        Map<String, Object> ozet = new LinkedHashMap<>();
        ozet.put("rezervasyonSayisi", konaklamalar.size());
        ozet.put("odaVeRezToplam", rezToplam);
        ozet.put("ekHizmetToplam", ekToplam);
        ozet.put("odenenToplam", odenenToplam);
        ozet.put("bekleyenOdemeToplam", bekleyenToplam);

        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("misafir", misafirMap);
        resp.put("piiMaskeli", !acikPii);
        resp.put("konaklamalar", konaklamalar);
        resp.put("ekHizmetler", ekHizmetler);
        resp.put("odemeler", odemeler);
        resp.put("ozet", ozet);
        return resp;
    }

    // 10. Rezervasyon Listesi, Arama & Detay
    @GetMapping("/rezervasyonlar")
    public List<Map<String, Object>> rezervasyonlar(
            @RequestParam(required = false, defaultValue = "ALL") String durum,
            @RequestParam(required = false, defaultValue = "") String q,
            @RequestParam(required = false, defaultValue = "") String tarih,
            @RequestParam(required = false, defaultValue = "") String oda) {
        StringBuilder sql = new StringBuilder("""
            SELECT r.id, r.misafir_id, TRIM(m.ad || ' ' || COALESCE(m.soyad, '')) AS misafir_adi,
                   o.oda_numarasi,
                   TO_CHAR(r.giris_tarihi, 'YYYY-MM-DD') AS giris_tarihi,
                   TO_CHAR(r.cikis_tarihi, 'YYYY-MM-DD') AS cikis_tarihi,
                   r.kisi_sayisi,
                   COALESCE(r.toplam_tutar, 0) AS toplam_tutar, r.durum,
                   TO_CHAR(r.olusturma_tarihi, 'YYYY-MM-DD HH24:MI') AS olusturma_tarihi
            FROM rezervasyon r
            JOIN misafir m ON m.id = r.misafir_id
            JOIN oda o ON o.id = r.oda_id
            WHERE 1=1
        """);
        List<Object> params = new ArrayList<>();

        if (durum != null && !durum.isBlank() && !"ALL".equalsIgnoreCase(durum)) {
            sql.append(" AND r.durum = ?");
            params.add(durum.trim().toLowerCase(Locale.ENGLISH));
        }
        if (q != null && !q.isBlank()) {
            String like = "%" + q.trim().toLowerCase(Locale.ENGLISH) + "%";
            sql.append(" AND (LOWER(m.ad || ' ' || m.soyad) LIKE ? OR LOWER(o.oda_numarasi) LIKE ? OR LOWER(COALESCE(m.telefon, '')) LIKE ? OR LOWER(COALESCE(m.kimlik_no, '')) LIKE ? OR CAST(r.id AS TEXT) LIKE ?)");
            params.add(like);
            params.add(like);
            params.add(like);
            params.add(like);
            params.add(like);
        }
        if (oda != null && !oda.isBlank()) {
            sql.append(" AND LOWER(o.oda_numarasi) LIKE ?");
            params.add("%" + oda.trim().toLowerCase(Locale.ENGLISH) + "%");
        }
        if (tarih != null && !tarih.isBlank()) {
            LocalDate arananTarih = LocalDate.parse(tarih.trim());
            sql.append(" AND r.giris_tarihi <= ? AND r.cikis_tarihi >= ?");
            params.add(arananTarih);
            params.add(arananTarih);
        }

        sql.append(" ORDER BY r.id DESC LIMIT 80");
        return jdbc.queryForList(sql.toString(), params.toArray());
    }

    @GetMapping("/rezervasyonlar/{id}/detay")
    public Map<String, Object> rezervasyonDetay(
            @PathVariable int id,
            @RequestParam(defaultValue = "false") boolean acikPii,
            Authentication auth) {
        List<Map<String, Object>> rows = jdbc.queryForList("""
            SELECT r.id,
                   TO_CHAR(r.giris_tarihi, 'YYYY-MM-DD') AS giris_tarihi,
                   TO_CHAR(r.cikis_tarihi, 'YYYY-MM-DD') AS cikis_tarihi,
                   r.kisi_sayisi,
                   COALESCE(r.toplam_tutar, 0) AS toplam_tutar, r.durum,
                   TO_CHAR(r.olusturma_tarihi, 'YYYY-MM-DD HH24:MI') AS olusturma_tarihi,
                   m.id AS misafir_id, m.ad || ' ' || m.soyad AS misafir_adi,
                   m.kimlik_no, m.telefon, m.eposta, COALESCE(m.adres, '') AS adres,
                   COALESCE(m.sadakat_puani, 0) AS sadakat_puani,
                   COALESCE(m.kara_liste, false) AS kara_liste,
                   o.id AS oda_id, o.oda_numarasi, o.kat, o.durum AS oda_durumu,
                   ot.tip_adi AS oda_tipi, ot.temel_fiyat,
                   k.id AS konaklama_id, k.gercek_giris, k.gercek_cikis,
                   COALESCE(pg.ad || ' ' || pg.soyad, '') AS giris_personel,
                   COALESCE(pc.ad || ' ' || pc.soyad, '') AS cikis_personel
            FROM rezervasyon r
            JOIN misafir m ON m.id = r.misafir_id
            JOIN oda o ON o.id = r.oda_id
            JOIN odatipi ot ON ot.id = o.oda_tipi_id
            LEFT JOIN konaklama k ON k.rezervasyon_id = r.id
            LEFT JOIN personel pg ON pg.id = k.giris_yapan_personel_id
            LEFT JOIN personel pc ON pc.id = k.cikis_yapan_personel_id
            WHERE r.id = ?
        """, id);
        if (rows.isEmpty()) {
            throw new IllegalArgumentException("Rezervasyon bulunamadı: #" + id);
        }
        Map<String, Object> rezMap = new LinkedHashMap<>(rows.get(0));
        if (acikPii) {
            auditKaydet(auth, "KVKK_PII_ERISIM",
                    "islem_yapan = " + resolveActor(auth) + " | Rez #" + id + " açık kimlik/iletişim verisi görüntülendi");
        } else {
            rezMap.put("kimlik_no", KisiselVeriMaskeleme.maskTc(rezMap.get("kimlik_no")));
            rezMap.put("telefon", KisiselVeriMaskeleme.maskTelefon(rezMap.get("telefon")));
            rezMap.put("eposta", KisiselVeriMaskeleme.maskEposta(rezMap.get("eposta")));
        }

        List<Map<String, Object>> ekHizmetler = jdbc.queryForList("""
            SELECT 'Rezervasyon' AS kaynak, e.hizmet_adi, reh.adet, e.birim_fiyat, reh.toplam_tutar
            FROM rezervasyon_ek_hizmet reh
            JOIN ekhizmet e ON e.id = reh.ek_hizmet_id
            WHERE reh.rezervasyon_id = ?
            UNION ALL
            SELECT 'Konaklama' AS kaynak, e.hizmet_adi, kh.adet, e.birim_fiyat, (kh.adet * e.birim_fiyat) AS toplam_tutar
            FROM konaklamahizmeti kh
            JOIN konaklama k ON k.id = kh.konaklama_id
            JOIN ekhizmet e ON e.id = kh.ek_hizmet_id
            WHERE k.rezervasyon_id = ?
        """, id, id);

        List<Map<String, Object>> odemeler = jdbc.queryForList("""
            SELECT 'Online / Fatura' AS kaynak, fatura_no, yontem, durum, tutar,
                   TO_CHAR(odeme_tarihi, 'YYYY-MM-DD HH24:MI') AS tarih
            FROM odemeler
            WHERE rezervasyon_id = ?
            UNION ALL
            SELECT 'Resepsiyon Ödeme' AS kaynak, ('CHK-' || od.id) AS fatura_no,
                   od.odeme_turu AS yontem, 'odendi' AS durum, od.tutar,
                   TO_CHAR(od.tarih, 'YYYY-MM-DD HH24:MI') AS tarih
            FROM odeme od
            JOIN konaklama k ON k.id = od.konaklama_id
            WHERE k.rezervasyon_id = ?
            ORDER BY tarih DESC
        """, id, id);

        BigDecimal ekToplam = BigDecimal.ZERO;
        for (Map<String, Object> h : ekHizmetler) {
            ekToplam = ekToplam.add(toBigDecimal(h.get("toplam_tutar")));
        }
        BigDecimal odenenToplam = BigDecimal.ZERO;
        BigDecimal bekleyenToplam = BigDecimal.ZERO;
        for (Map<String, Object> o : odemeler) {
            BigDecimal t = toBigDecimal(o.get("tutar"));
            if ("bekliyor".equalsIgnoreCase(String.valueOf(o.get("durum")))) {
                bekleyenToplam = bekleyenToplam.add(t);
            } else {
                odenenToplam = odenenToplam.add(t);
            }
        }

        Map<String, Object> ozet = new LinkedHashMap<>();
        ozet.put("rezervasyonTutari", toBigDecimal(rows.get(0).get("toplam_tutar")));
        ozet.put("ekHizmetToplam", ekToplam);
        ozet.put("odenenToplam", odenenToplam);
        ozet.put("bekleyenOdemeToplam", bekleyenToplam);

        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("rezervasyon", rezMap);
        resp.put("piiMaskeli", !acikPii);
        resp.put("ekHizmetler", ekHizmetler);
        resp.put("odemeler", odemeler);
        resp.put("ozet", ozet);
        return resp;
    }

    @PutMapping("/rezervasyonlar/{id}/durum")
    @Transactional
    public Map<String, Object> rezervasyonDurumuGuncelle(@PathVariable int id, @RequestBody Map<String, String> body, Authentication auth) {
        String yeniDurum = body.get("durum") != null ? body.get("durum").trim().toLowerCase(Locale.ENGLISH) : "";
        if ("aktif".equals(yeniDurum) || "tamamlandi".equals(yeniDurum)) {
            throw new IllegalStateException("Check-in ve Check-out işlemleri ilgili Check-in / Check-out ekranından yapılmalıdır.");
        }
        if (!GECERLI_REZ_DURUMLARI.contains(yeniDurum)) {
            throw new IllegalArgumentException("Geçersiz rezervasyon durumu: " + yeniDurum);
        }

        List<Map<String, Object>> mevcut = jdbc.queryForList(
                "SELECT durum, misafir_id FROM rezervasyon WHERE id = ?", id);
        if (mevcut.isEmpty()) {
            throw new java.util.NoSuchElementException("Rezervasyon bulunamadı: #" + id);
        }
        String mevcutDurum = String.valueOf(mevcut.get(0).get("durum"));
        if ("aktif".equalsIgnoreCase(mevcutDurum) || "tamamlandi".equalsIgnoreCase(mevcutDurum)) {
            throw new IllegalStateException("Aktif veya tamamlanmış bir konaklamanın rezervasyon durumu değiştirilemez.");
        }
        if ("iptal".equalsIgnoreCase(mevcutDurum) && !"iptal".equals(yeniDurum)) {
            throw new IllegalStateException("İptal edilmiş bir rezervasyon yeniden aktifleştirilemez.");
        }

        jdbc.update("UPDATE rezervasyon SET durum = ? WHERE id = ?", yeniDurum, id);

        String kim = resolveActor(auth);
        auditKaydet(auth, "REZERVASYON_DURUM", "islem_yapan = " + kim + " | Rezervasyon #" + id + ": " + mevcutDurum + " -> " + yeniDurum);

        if ("onayli".equals(yeniDurum)) {
            emailBildirimService.rezervasyonBildirimiGonder((long) id, "Rezervasyonunuz Onaylandı", "Konaklamanız için sabırsızlanıyoruz.");
        } else if ("iptal".equals(yeniDurum)) {
            int iade = jdbc.update("UPDATE odemeler SET durum = 'iade_edildi' WHERE rezervasyon_id = ? AND durum = 'odendi'", id);
            jdbc.update("UPDATE odemeler SET durum = 'iptal' WHERE rezervasyon_id = ? AND durum = 'bekliyor'", id);
            if (iade > 0 && mevcut.get(0).get("misafir_id") != null) {
                jdbc.update(
                        "UPDATE misafir SET sadakat_puani = GREATEST(COALESCE(sadakat_puani, 0) - 50, 0) WHERE id = ?",
                        ((Number) mevcut.get(0).get("misafir_id")).longValue());
            }
            emailBildirimService.rezervasyonBildirimiGonder((long) id, "Rezervasyonunuz İptal Edildi", null);
        }
        return Map.of("mesaj", "Rezervasyon #" + id + " durumu '" + yeniDurum + "' olarak güncellendi.");
    }

    // 10b. Resepsiyon Doğrudan Yeni Rezervasyon Oluşturma (Sadece Resepsiyon — FOR UPDATE + FiyatlamaServisi + Kara Liste)
    @PostMapping("/rezervasyon-olustur")
    @Transactional
    public Map<String, Object> resepsiyonRezervasyonOlustur(@RequestBody Map<String, Object> body, Authentication auth) {
        requireReceptionRole(auth);
        if (body.get("odaId") == null || body.get("girisTarihi") == null || body.get("cikisTarihi") == null) {
            throw new IllegalArgumentException("Oda, giriş tarihi ve çıkış tarihi zorunludur.");
        }

        int odaId = Integer.parseInt(body.get("odaId").toString());
        LocalDate giris = LocalDate.parse(body.get("girisTarihi").toString());
        LocalDate cikis = LocalDate.parse(body.get("cikisTarihi").toString());
        int kisiSayisi = body.get("kisiSayisi") != null ? Integer.parseInt(body.get("kisiSayisi").toString()) : 1;
        String kuponKodu = body.get("kuponKodu") != null ? body.get("kuponKodu").toString().trim() : null;

        if (giris.isBefore(LocalDate.now())) {
            throw new IllegalArgumentException("Giriş tarihi bugünden önce olamaz.");
        }
        if (!cikis.isAfter(giris)) {
            throw new IllegalArgumentException("Çıkış tarihi giriş tarihinden sonra olmalıdır.");
        }
        if (ChronoUnit.DAYS.between(giris, cikis) > FiyatlamaServisi.MAX_KONAKLAMA_GUN) {
            throw new IllegalArgumentException("Tek rezervasyonda en fazla " + FiyatlamaServisi.MAX_KONAKLAMA_GUN + " gece seçilebilir.");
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
            List<Map<String, Object>> mRows = jdbc.queryForList(
                    "SELECT COALESCE(kara_liste, false) AS kara_liste FROM misafir WHERE id = ?", misafirId);
            if (mRows.isEmpty()) {
                throw new java.util.NoSuchElementException("Seçilen misafir bulunamadı: #" + misafirId);
            }
            if (Boolean.TRUE.equals(mRows.get(0).get("kara_liste"))) {
                throw new AccessDeniedException("Kara listedeki misafir adına yeni rezervasyon oluşturulamaz.");
            }
        }

        // Satır kilidi (FOR UPDATE) ile eşzamanlı overbooking engelleme
        List<Map<String, Object>> odaRows = jdbc.queryForList("""
            SELECT o.id, o.durum, o.oda_tipi_id, o.kat, COALESCE(o.manzara, '') AS manzara, ot.temel_fiyat, ot.kapasite
            FROM oda o JOIN odatipi ot ON ot.id = o.oda_tipi_id
            WHERE o.id = ?
            FOR UPDATE OF o
        """, odaId);
        if (odaRows.isEmpty()) {
            throw new java.util.NoSuchElementException("Seçilen oda bulunamadı.");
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

        Long odaTipiId = ((Number) odaRows.get(0).get("oda_tipi_id")).longValue();
        Integer odaKat = odaRows.get(0).get("kat") != null ? ((Number) odaRows.get(0).get("kat")).intValue() : 1;
        String odaManzara = odaRows.get(0).get("manzara") != null ? String.valueOf(odaRows.get(0).get("manzara")) : "";
        BigDecimal gecelik = new BigDecimal(odaRows.get(0).get("temel_fiyat").toString());
        BigDecimal toplamTutar = fiyatlamaService.hesapla(odaTipiId, gecelik, odaKat, odaManzara, giris, cikis, kuponKodu).dinamikToplam();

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

        String kim = resolveActor(auth);
        auditKaydet(auth, "REZERVASYON_OLUSTURMA",
                "islem_yapan = " + kim + " | Rez #" + yeniRezId + " - Oda #" + odaId + " (" + giris + " / " + cikis + ")");

        emailBildirimService.rezervasyonBildirimiGonder(
                yeniRezId.longValue(), "Rezervasyonunuz Onaylandı",
                "Resepsiyon tarafından oluşturuldu (" + kim + ").");

        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("id", yeniRezId);
        resp.put("toplamTutar", toplamTutar);
        resp.put("mesaj", "Rezervasyon #" + yeniRezId + " başarıyla oluşturuldu (Toplam: " + toplamTutar + " ₺).");
        return resp;
    }

    // 11. Vardiya & Kasa Takibi (Sadece Resepsiyon)
    @GetMapping("/vardiya")
    public Map<String, Object> vardiyaOzeti(Authentication auth) {
        requireReceptionRole(auth);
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
        requireReceptionRole(auth);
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
    public Map<String, Object> vardiyaKapat(@RequestBody(required = false) Map<String, String> body, Authentication auth) {
        requireReceptionRole(auth);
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

    private boolean isAdminOnly(Authentication auth) {
        if (auth == null || auth.getAuthorities() == null) {
            return false;
        }
        boolean hasYonetici = auth.getAuthorities().stream()
                .anyMatch(a -> "ROLE_YONETICI".equalsIgnoreCase(a.getAuthority()));
        boolean hasResepsiyon = auth.getAuthorities().stream()
                .anyMatch(a -> "ROLE_RESEPSIYON".equalsIgnoreCase(a.getAuthority()));
        return hasYonetici && !hasResepsiyon;
    }

    private void requireReceptionRole(Authentication auth) {
        if (isAdminOnly(auth)) {
            throw new AccessDeniedException("Bu işlem yalnızca Resepsiyon personeline aittir. Yönetici hesabı bu işlemi yapamaz.");
        }
    }

    private String resolveActor(Authentication auth) {
        return (auth != null && auth.getName() != null && !auth.getName().isBlank()) ? auth.getName() : "resepsiyon";
    }

    private void auditKaydet(Authentication auth, String neYapti, String detay) {
        jdbc.update("INSERT INTO audit_logs (kim, ne_yapti, detay) VALUES (?, ?, ?)",
                resolveActor(auth), neYapti, detay);
    }

    private BigDecimal toBigDecimal(Object val) {
        if (val == null) return BigDecimal.ZERO;
        if (val instanceof BigDecimal bd) return bd;
        return new BigDecimal(val.toString());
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
