package com.hotel.reservation.controller;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

@RestController
@CrossOrigin(origins = "*")
public class DegerlendirmeController {

    private static final Pattern SQLI_VE_XSS_PATTERN = Pattern.compile(
            "(?i)(\\b(select|insert|update|delete|drop|truncate|alter|union|exec|execute|xp_|information_schema|pg_sleep|waitfor)\\b" +
            "|--|/\\*|\\*/|;\\s*\\w|'\\s*(or|and)\\s*['0-9]|<\\s*script|javascript:|on\\w+\\s*=)"
    );

    @PersistenceContext
    private EntityManager entityManager;

    @SuppressWarnings("unchecked")
    @GetMapping("/api/degerlendirmeler")
    public ResponseEntity<List<Object>> gorunurYorumlar() {
        List<Object[]> rows = entityManager.createNativeQuery(
                "SELECT id, kullanici_adi, oda_numarasi, puan, yorum, yonetici_yaniti, tarih " +
                "FROM degerlendirmeler WHERE COALESCE(gorunur, true) = true ORDER BY tarih DESC")
                .getResultList();

        return ResponseEntity.ok(mapRows(rows, false));
    }

    @SuppressWarnings("unchecked")
    @GetMapping("/api/yonetici/degerlendirmeler")
    public ResponseEntity<List<Object>> tumYorumlarAdmin() {
        List<Object[]> rows = entityManager.createNativeQuery(
                "SELECT id, kullanici_adi, oda_numarasi, puan, yorum, yonetici_yaniti, tarih, COALESCE(gorunur, true) " +
                "FROM degerlendirmeler ORDER BY tarih DESC")
                .getResultList();

        return ResponseEntity.ok(mapRows(rows, true));
    }

    @SuppressWarnings("unchecked")
    @PostMapping("/api/degerlendirmeler")
    @Transactional
    public ResponseEntity<Object> yorumEkle(@RequestBody Map<String, Object> req, Authentication auth) {
        if (auth == null) {
            throw new RuntimeException("Yorum yapmak için giriş yapmalısınız.");
        }

        if (req.get("puan") == null) {
            throw new IllegalArgumentException("Puan alanı zorunludur.");
        }
        int puan;
        try {
            puan = Integer.parseInt(req.get("puan").toString());
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException("Geçersiz puan değeri.");
        }
        String yorum = req.get("yorum") != null ? req.get("yorum").toString().trim() : "";
        String odaNo = req.get("odaNumarasi") != null ? req.get("odaNumarasi").toString().trim() : "";

        if (puan < 1 || puan > 5) throw new IllegalArgumentException("Puan 1 ile 5 arasında olmalıdır.");
        if (yorum.isBlank()) throw new IllegalArgumentException("Yorum alanı boş bırakılamaz.");
        if (yorum.length() > 1000) throw new IllegalArgumentException("Yorum en fazla 1000 karakter olabilir.");

        // SQL Injection & XSS güvenlik kontrolü (parametreli sorguya ek ikinci savunma katmanı)
        if (tehlikeliGirdiVarMi(yorum) || tehlikeliGirdiVarMi(odaNo)) {
            entityManager.createNativeQuery(
                    "INSERT INTO audit_logs (kim, ne_yapti, detay) VALUES (:kim, 'SQL_INJECTION_ENGELLENDI', :detay)")
                    .setParameter("kim", auth.getName())
                    .setParameter("detay", "Yorum alanında şüpheli SQL/XSS ifadesi engellendi.")
                    .executeUpdate();
            throw new IllegalArgumentException(
                    "Güvenlik uyarısı: Yorum alanında geçersiz veya tehlikeli SQL/komut ifadesi tespit edildi ve engellendi.");
        }

        String kullaniciAdi = auth.getName();

        List<Object> userRows = entityManager.createNativeQuery(
                "SELECT misafir_id FROM kullanici WHERE kullanici_adi = :k")
                .setParameter("k", kullaniciAdi)
                .getResultList();

        Long misafirId = (!userRows.isEmpty() && userRows.get(0) != null)
                ? ((Number) userRows.get(0)).longValue()
                : null;

        Long odaId = null;
        Long rezId = null;

        if (!odaNo.isBlank()) {
            List<Object> odaRows = entityManager.createNativeQuery(
                    "SELECT id FROM oda WHERE oda_numarasi = :no")
                    .setParameter("no", odaNo)
                    .getResultList();
            if (odaRows.isEmpty()) {
                throw new IllegalArgumentException("Belirtilen oda numarası bulunamadı.");
            }
            odaId = ((Number) odaRows.get(0)).longValue();

            if (misafirId != null) {
                List<Object> rezCheck = entityManager.createNativeQuery(
                        "SELECT r.id FROM rezervasyon r " +
                        "WHERE r.misafir_id = :mid AND r.oda_id = :oid " +
                        "AND (r.durum IN ('aktif', 'tamamlandi') OR EXISTS (SELECT 1 FROM konaklama k WHERE k.rezervasyon_id = r.id)) " +
                        "ORDER BY r.id DESC LIMIT 1")
                        .setParameter("mid", misafirId)
                        .setParameter("oid", odaId)
                        .getResultList();

                if (rezCheck.isEmpty()) {
                    throw new IllegalStateException("Yalnızca konakladığınız oda hakkında yorum yapabilirsiniz.");
                }
                rezId = ((Number) rezCheck.get(0)).longValue();
            }
        } else if (misafirId != null) {
            List<Object> genelKonaklamaCheck = entityManager.createNativeQuery(
                    "SELECT r.id FROM rezervasyon r " +
                    "WHERE r.misafir_id = :mid " +
                    "AND (r.durum IN ('aktif', 'tamamlandi') OR EXISTS (SELECT 1 FROM konaklama k WHERE k.rezervasyon_id = r.id)) " +
                    "ORDER BY r.id DESC LIMIT 1")
                    .setParameter("mid", misafirId)
                    .getResultList();
            if (genelKonaklamaCheck.isEmpty()) {
                throw new IllegalStateException("Yalnızca otelimizde konaklamış misafirler yorum yapabilir.");
            }
            rezId = ((Number) genelKonaklamaCheck.get(0)).longValue();
        }

        Number yeniId = (Number) entityManager.createNativeQuery(
                "INSERT INTO degerlendirmeler (kullanici_adi, oda_numarasi, oda_id, rezervasyon_id, puan, yorum, gorunur) " +
                "VALUES (:k, :odaNo, :odaId, :rezId, :puan, :yorum, true) RETURNING id")
                .setParameter("k", kullaniciAdi)
                .setParameter("odaNo", odaNo.isBlank() ? null : odaNo)
                .setParameter("odaId", odaId)
                .setParameter("rezId", rezId)
                .setParameter("puan", puan)
                .setParameter("yorum", yorum)
                .getSingleResult();

        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("id", yeniId);
        resp.put("mesaj", "Doğrulanmış konaklama yorumunuz yayınlandı.");
        return new ResponseEntity<>(resp, HttpStatus.CREATED);
    }

    @PutMapping("/api/yonetici/degerlendirmeler/{id}/yanit")
    @Transactional
    public ResponseEntity<Object> yoneticiYanitla(@PathVariable Long id, @RequestBody Map<String, String> body, Authentication auth) {
        String yanit = body.get("yanit") != null ? body.get("yanit").trim() : "";
        if (yanit.isBlank()) {
            throw new IllegalArgumentException("Yanıt metni boş olamaz.");
        }
        entityManager.createNativeQuery(
                "UPDATE degerlendirmeler SET yonetici_yaniti = :yanit WHERE id = :id")
                .setParameter("yanit", yanit)
                .setParameter("id", id)
                .executeUpdate();

        entityManager.createNativeQuery(
                "INSERT INTO audit_logs (kim, ne_yapti, detay) VALUES (:kim, 'YORUM_YANITLAMA', :detay)")
                .setParameter("kim", auth != null ? auth.getName() : "admin")
                .setParameter("detay", "Yorum #" + id + " yanıtlandı")
                .executeUpdate();

        return ResponseEntity.ok(Map.of("mesaj", "Yönetici yanıtı kaydedildi."));
    }

    @PutMapping("/api/yonetici/degerlendirmeler/{id}/gorunurluk")
    @Transactional
    public ResponseEntity<Object> gorunurlukDegistir(@PathVariable Long id, Authentication auth) {
        entityManager.createNativeQuery(
                "UPDATE degerlendirmeler SET gorunur = NOT COALESCE(gorunur, true) WHERE id = :id")
                .setParameter("id", id)
                .executeUpdate();

        entityManager.createNativeQuery(
                "INSERT INTO audit_logs (kim, ne_yapti, detay) VALUES (:kim, 'YORUM_GORUNURLUK', :detay)")
                .setParameter("kim", auth.getName())
                .setParameter("detay", "Yorum #" + id + " görünürlük durumu değiştirildi")
                .executeUpdate();

        return ResponseEntity.ok(Map.of("mesaj", "Yorum görünürlüğü güncellendi."));
    }

    @DeleteMapping("/api/yonetici/degerlendirmeler/{id}")
    @Transactional
    public ResponseEntity<Object> yorumSil(@PathVariable Long id, Authentication auth) {
        entityManager.createNativeQuery("DELETE FROM degerlendirmeler WHERE id = :id")
                .setParameter("id", id)
                .executeUpdate();

        entityManager.createNativeQuery(
                "INSERT INTO audit_logs (kim, ne_yapti, detay) VALUES (:kim, 'YORUM_SILME', :detay)")
                .setParameter("kim", auth.getName())
                .setParameter("detay", "Yorum #" + id + " silindi")
                .executeUpdate();

        return ResponseEntity.ok(Map.of("mesaj", "Yorum kalıcı olarak silindi."));
    }

    private boolean tehlikeliGirdiVarMi(String metin) {
        return metin != null && !metin.isBlank() && SQLI_VE_XSS_PATTERN.matcher(metin).find();
    }

    private List<Object> mapRows(List<Object[]> rows, boolean adminMi) {
        List<Object> list = new ArrayList<>();
        for (Object[] r : rows) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", r[0]);
            m.put("kullaniciAdi", r[1]);
            m.put("odaNumarasi", r[2]);
            m.put("puan", r[3]);
            m.put("yorum", r[4]);
            m.put("yoneticiYaniti", r[5]);
            m.put("tarih", r[6] != null ? r[6].toString() : "");
            if (adminMi && r.length > 7) {
                m.put("gorunur", r[7]);
            }
            list.add(m);
        }
        return list;
    }
}
