package com.hotel.reservation.service;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Date;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;

@Service
public class FiyatlamaServisi {

    public static final int MAX_KONAKLAMA_GUN = 90;
    public static final BigDecimal KAT_BASINA_FARK = new BigDecimal("200.00");
    public static final BigDecimal DENIZ_MANZARA_FARKI = new BigDecimal("300.00");
    public static final String MANZARA_ON_DENIZ = "Ön Cephe — Deniz Manzarası";
    public static final String MANZARA_ARKA_ORMAN = "Arka Cephe — Orman Manzarası";

    private static final BigDecimal YAZ_CARPANI = new BigDecimal("1.20");
    private static final BigDecimal HAFTA_SONU_CARPANI = new BigDecimal("1.15");

    public static String otomatikManzaraBelirle(String odaNumarasi) {
        if (odaNumarasi == null) {
            return MANZARA_ON_DENIZ;
        }
        String rakamlar = odaNumarasi.replaceAll("[^0-9]", "");
        if (rakamlar.isEmpty()) {
            return MANZARA_ON_DENIZ;
        }
        int sira = Integer.parseInt(rakamlar) % 100;
        return (sira >= 1 && sira <= 4) ? MANZARA_ON_DENIZ : MANZARA_ARKA_ORMAN;
    }

    public static BigDecimal katFarkiHesapla(Integer kat) {
        if (kat == null || kat <= 1) {
            return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        }
        return KAT_BASINA_FARK.multiply(BigDecimal.valueOf(kat - 1L)).setScale(2, RoundingMode.HALF_UP);
    }

    public static BigDecimal manzaraFarkiHesapla(String manzara) {
        if (manzara == null) {
            return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        }
        String lower = manzara.toLowerCase(java.util.Locale.forLanguageTag("tr"));
        if (lower.contains("deniz") || lower.contains("ön cephe") || lower.contains("on cephe")) {
            return DENIZ_MANZARA_FARKI;
        }
        return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
    }

    public static BigDecimal odaGecelikFiyatHesapla(BigDecimal temelFiyat, Integer kat, String manzara) {
        BigDecimal baz = temelFiyat != null ? temelFiyat : BigDecimal.ZERO;
        return baz.add(katFarkiHesapla(kat)).add(manzaraFarkiHesapla(manzara)).setScale(2, RoundingMode.HALF_UP);
    }

    private final JdbcTemplate jdbcTemplate;

    public FiyatlamaServisi(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public record FiyatSonucu(
            BigDecimal bazFiyat,
            long geceSayisi,
            BigDecimal hamToplam,
            int indirimOrani,
            BigDecimal indirimTutari,
            BigDecimal dinamikToplam
    ) {}

    public FiyatSonucu hesapla(Long odaTipiId, BigDecimal bazFiyat, LocalDate giris, LocalDate cikis, String kuponKodu) {
        return hesapla(odaTipiId, bazFiyat, 1, null, giris, cikis, kuponKodu);
    }

    public FiyatSonucu hesapla(Long odaTipiId, BigDecimal bazFiyat, Integer kat, String manzara,
                               LocalDate giris, LocalDate cikis, String kuponKodu) {
        if (giris == null || cikis == null) {
            throw new IllegalArgumentException("Giriş ve çıkış tarihleri zorunludur.");
        }
        if (giris.isBefore(LocalDate.now())) {
            throw new IllegalArgumentException("Giriş tarihi bugünden önce olamaz.");
        }
        if (!cikis.isAfter(giris)) {
            throw new IllegalArgumentException("Çıkış tarihi giriş tarihinden sonra olmalıdır.");
        }
        long geceSayisi = ChronoUnit.DAYS.between(giris, cikis);
        if (geceSayisi > MAX_KONAKLAMA_GUN) {
            throw new IllegalArgumentException("Tek rezervasyonda en fazla " + MAX_KONAKLAMA_GUN + " gece seçilebilir.");
        }
        BigDecimal guvenliBaz = (bazFiyat != null && bazFiyat.compareTo(BigDecimal.ZERO) > 0)
                ? bazFiyat
                : BigDecimal.ZERO;
        BigDecimal ekKatVeManzara = katFarkiHesapla(kat).add(manzaraFarkiHesapla(manzara));

        List<Map<String, Object>> sezonlar = (odaTipiId != null && jdbcTemplate != null)
                ? jdbcTemplate.queryForList("""
                    SELECT baslangic_tarihi, bitis_tarihi, gecelik_fiyat
                    FROM sezonfiyati
                    WHERE oda_tipi_id = ?
                      AND baslangic_tarihi < ?
                      AND bitis_tarihi >= ?
                    ORDER BY baslangic_tarihi ASC
                """, odaTipiId, cikis, giris)
                : List.of();

        BigDecimal hamToplam = BigDecimal.ZERO;
        LocalDate cur = giris;
        while (cur.isBefore(cikis)) {
            BigDecimal sezonFiyati = bulSezonFiyati(sezonlar, cur);
            BigDecimal gunluk;
            if (sezonFiyati != null) {
                gunluk = sezonFiyati;
            } else {
                gunluk = guvenliBaz;
                int ay = cur.getMonthValue();
                if (ay >= 6 && ay <= 8) {
                    gunluk = gunluk.multiply(YAZ_CARPANI);
                }
            }
            gunluk = gunluk.add(ekKatVeManzara);

            DayOfWeek dow = cur.getDayOfWeek();
            if (dow == DayOfWeek.FRIDAY || dow == DayOfWeek.SATURDAY) {
                gunluk = gunluk.multiply(HAFTA_SONU_CARPANI);
            }
            hamToplam = hamToplam.add(gunluk);
            cur = cur.plusDays(1);
        }

        hamToplam = hamToplam.setScale(2, RoundingMode.HALF_UP);

        int indirimOrani = 0;
        BigDecimal indirimTutari = BigDecimal.ZERO;
        BigDecimal dinamikToplam = hamToplam;

        if (kuponKodu != null && !kuponKodu.isBlank()) {
            if (jdbcTemplate == null) {
                throw new IllegalArgumentException("Kampanya doğrulama servisi kullanılamıyor.");
            }
            List<Map<String, Object>> kRows = jdbcTemplate.queryForList(
                    "SELECT indirim_orani, COALESCE(aktif, true) AS aktif FROM kampanyalar WHERE UPPER(kod) = UPPER(?)",
                    kuponKodu.trim());
            if (kRows.isEmpty()) {
                throw new IllegalArgumentException("Geçersiz indirim kodu.");
            }
            if (!Boolean.TRUE.equals(kRows.get(0).get("aktif"))) {
                throw new IllegalArgumentException("Bu kampanya kodu şu anda pasif durumdadır.");
            }
            indirimOrani = ((Number) kRows.get(0).get("indirim_orani")).intValue();
            indirimTutari = hamToplam.multiply(BigDecimal.valueOf(indirimOrani))
                    .divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
            dinamikToplam = hamToplam.subtract(indirimTutari).max(BigDecimal.ZERO);
        }

        return new FiyatSonucu(guvenliBaz, geceSayisi, hamToplam, indirimOrani, indirimTutari, dinamikToplam);
    }

    private BigDecimal bulSezonFiyati(List<Map<String, Object>> sezonlar, LocalDate gun) {
        for (Map<String, Object> s : sezonlar) {
            LocalDate bas = toLocalDate(s.get("baslangic_tarihi"));
            LocalDate bit = toLocalDate(s.get("bitis_tarihi"));
            if (bas != null && bit != null && !gun.isBefore(bas) && !gun.isAfter(bit) && s.get("gecelik_fiyat") != null) {
                return new BigDecimal(s.get("gecelik_fiyat").toString());
            }
        }
        return null;
    }

    private LocalDate toLocalDate(Object val) {
        if (val == null) return null;
        if (val instanceof LocalDate ld) return ld;
        if (val instanceof Date d) return d.toLocalDate();
        return LocalDate.parse(val.toString());
    }
}
