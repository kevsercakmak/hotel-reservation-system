package com.hotel.reservation.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;

@Service
public class TemizlikOtomasyonServisi {

    private static final Logger log = LoggerFactory.getLogger(TemizlikOtomasyonServisi.class);

    private final JdbcTemplate jdbcTemplate;

    public TemizlikOtomasyonServisi(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    /**
     * Check-out yapılan oda için en az aktif görevi olan uygun kat/temizlik personelini
     * otomatik olarak seçer, temizlik görevi ve temizlik kaydı oluşturur.
     *
     * @return Atanan personelin ad soyadı (uygun personel yoksa null)
     */
    public String cikisSonrasiOtomatikPersonelAta(Long odaId, String tetikleyenKullanici) {
        if (odaId == null || jdbcTemplate == null) {
            return null;
        }
        try {
            // Önce aktif kat_gorevlisi / temizlik personellerini aktif görev sayısına göre sırala
            List<Map<String, Object>> adaylar = jdbcTemplate.queryForList("""
                SELECT p.id, p.ad || ' ' || p.soyad AS ad_soyad
                FROM personel p
                WHERE p.gorev IN ('kat_gorevlisi', 'temizlik')
                  AND COALESCE(p.aktif, true) = true
                ORDER BY (
                    SELECT COUNT(*) FROM temizlik_gorevleri tg
                    WHERE tg.personel_id = p.id AND tg.durum IN ('devam_ediyor', 'bekliyor')
                ) ASC, p.id ASC
                LIMIT 1
            """);

            // Kat görevlisi yoksa herhangi bir aktif personeli fallback olarak seç
            if (adaylar.isEmpty()) {
                adaylar = jdbcTemplate.queryForList("""
                    SELECT p.id, p.ad || ' ' || p.soyad AS ad_soyad
                    FROM personel p
                    WHERE COALESCE(p.aktif, true) = true
                    ORDER BY p.id ASC
                    LIMIT 1
                """);
            }

            if (adaylar.isEmpty()) {
                log.warn("Oda #{} için otomatik temizlik ataması yapılamadı: aktif personel bulunamadı.", odaId);
                return null;
            }

            Long personelId = ((Number) adaylar.get(0).get("id")).longValue();
            String personelAdSoyad = String.valueOf(adaylar.get(0).get("ad_soyad"));

            jdbcTemplate.update("UPDATE oda SET durum = 'temizlikte' WHERE id = ?", odaId);

            jdbcTemplate.update("""
                INSERT INTO temizlik_gorevleri (oda_id, personel_id, durum, notlar)
                VALUES (?, ?, 'devam_ediyor', 'Check-out sonrası otomatik temizlik ataması')
            """, odaId, personelId);

            jdbcTemplate.update("""
                INSERT INTO temizlikkaydi (oda_id, personel_id, tarih, durum)
                VALUES (?, ?, CURRENT_TIMESTAMP, 'basladi')
            """, odaId, personelId);

            jdbcTemplate.update("""
                INSERT INTO audit_logs (kim, ne_yapti, detay)
                VALUES (?, 'OTOMATIK_TEMIZLIK_ATAMA', ?)
            """, tetikleyenKullanici != null ? tetikleyenKullanici : "sistem",
                    "Oda ID #" + odaId + " check-out sonrası otomatik olarak " + personelAdSoyad + " (Personel #" + personelId + ") üzerine atandı.");

            log.info("Oda #{} için otomatik temizlik personeli atandı: {}", odaId, personelAdSoyad);
            return personelAdSoyad;
        } catch (Exception ex) {
            log.warn("Otomatik temizlik ataması sırasında hata oluştu (Oda #{}): {}", odaId, ex.getMessage());
            return null;
        }
    }
}
