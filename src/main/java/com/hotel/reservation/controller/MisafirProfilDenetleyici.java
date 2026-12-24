package com.hotel.reservation.controller;

import com.hotel.reservation.dto.ProfilGuncelleIstegi;
import com.hotel.reservation.entity.Kullanici;
import com.hotel.reservation.entity.Misafir;
import com.hotel.reservation.repository.KullaniciDeposu;
import com.hotel.reservation.repository.MisafirDeposu;
import com.hotel.reservation.security.KisiselVeriMaskeleme;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.*;
import java.util.regex.Pattern;

@RestController
@RequestMapping("/api/misafir")
public class MisafirProfilDenetleyici {

    private static final Pattern EMAIL_PATTERN = Pattern.compile("^[^\\s@\\r\\n]+@[^\\s@\\r\\n]+\\.[^\\s@\\r\\n]{2,}$");

    private final KullaniciDeposu kullaniciRepository;
    private final MisafirDeposu misafirRepository;
    private final JdbcTemplate jdbcTemplate;
    private final PasswordEncoder passwordEncoder;

    public MisafirProfilDenetleyici(KullaniciDeposu kullaniciRepository, MisafirDeposu misafirRepository) {
        this(kullaniciRepository, misafirRepository, null, null);
    }

    @Autowired
    public MisafirProfilDenetleyici(KullaniciDeposu kullaniciRepository,
                                   MisafirDeposu misafirRepository,
                                   JdbcTemplate jdbcTemplate,
                                   PasswordEncoder passwordEncoder) {
        this.kullaniciRepository = kullaniciRepository;
        this.misafirRepository = misafirRepository;
        this.jdbcTemplate = jdbcTemplate;
        this.passwordEncoder = passwordEncoder;
    }

    @GetMapping("/profil")
    public ResponseEntity<Object> profilGetir(Authentication auth) {
        Kullanici kullanici = resolveKullanici(auth);
        Misafir misafir = kullanici.getMisafir();
        if (misafir == null) {
            return ResponseEntity.ok(Map.of(
                    "kullaniciAdi", kullanici.getKullaniciAdi(),
                    "rol", kullanici.getRol()
            ));
        }

        Integer sadakatPuani = 0;
        if (jdbcTemplate != null) {
            List<Map<String, Object>> sRows = jdbcTemplate.queryForList(
                    "SELECT COALESCE(sadakat_puani, 0) AS sadakat_puani FROM misafir WHERE id = ?", misafir.getId());
            if (!sRows.isEmpty() && sRows.get(0).get("sadakat_puani") != null) {
                sadakatPuani = ((Number) sRows.get(0).get("sadakat_puani")).intValue();
            }
        }

        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("misafirId", misafir.getId());
        resp.put("kullaniciAdi", kullanici.getKullaniciAdi());
        resp.put("ad", misafir.getAd());
        resp.put("soyad", misafir.getSoyad());
        resp.put("kimlikNoMaskeli", KisiselVeriMaskeleme.maskTc(misafir.getKimlikNo()));
        resp.put("telefon", misafir.getTelefon() != null ? misafir.getTelefon() : "");
        resp.put("eposta", misafir.getEposta() != null ? misafir.getEposta() : "");
        resp.put("adres", misafir.getAdres() != null ? misafir.getAdres() : "");
        resp.put("dogumTarihi", misafir.getDogumTarihi() != null ? misafir.getDogumTarihi().toString() : "");
        resp.put("sadakatPuani", sadakatPuani);
        resp.put("kvkkOnay", Boolean.TRUE.equals(misafir.getKvkkOnay()));
        resp.put("kvkkOnayTarihi", misafir.getKvkkOnayTarihi() != null ? misafir.getKvkkOnayTarihi().toString() : "");
        resp.put("kvkkVersiyon", misafir.getKvkkVersiyon() != null ? misafir.getKvkkVersiyon() : "");
        return ResponseEntity.ok(resp);
    }

    @PutMapping("/profil")
    @Transactional
    public ResponseEntity<Object> profilGuncelle(@Valid @RequestBody ProfilGuncelleIstegi body, Authentication auth) {
        Kullanici kullanici = resolveKullanici(auth);
        Misafir misafir = kullanici.getMisafir();
        if (misafir == null) {
            throw new IllegalArgumentException("Hesabınıza bağlı bir misafir profili bulunamadı.");
        }

        if (body.getTelefon() != null && !body.getTelefon().isBlank()) {
            String tel = body.getTelefon().trim();
            if (tel.length() < 10) {
                throw new IllegalArgumentException("Geçerli bir telefon numarası girin (en az 10 karakter).");
            }
            misafir.setTelefon(tel);
        }
        if (body.getEposta() != null && !body.getEposta().isBlank()) {
            String yeniEposta = body.getEposta().trim();
            if (!EMAIL_PATTERN.matcher(yeniEposta).matches()) {
                throw new IllegalArgumentException("Geçerli bir e-posta adresi girin.");
            }
            misafirRepository.findByEposta(yeniEposta)
                    .filter(existing -> !existing.getId().equals(misafir.getId()))
                    .ifPresent(existing -> {
                        throw new IllegalStateException("Bu e-posta adresi başka bir misafir tarafından kullanılıyor.");
                    });
            misafir.setEposta(yeniEposta);
        }
        if (body.getAdres() != null) {
            misafir.setAdres(body.getAdres().trim());
        }

        misafirRepository.save(misafir);
        auditKaydet(auth, "PROFIL_GUNCELLEME", "Misafir #" + misafir.getId() + " iletişim bilgilerini güncelledi.");
        return ResponseEntity.ok(Map.of("mesaj", "İletişim bilgileriniz güncellendi."));
    }

    @GetMapping("/kvkk-veri-indir")
    public ResponseEntity<Object> kvkkVeriIndir(Authentication auth) {
        Kullanici kullanici = resolveKullanici(auth);
        Misafir misafir = kullanici.getMisafir();
        if (misafir == null) {
            throw new IllegalArgumentException("Hesabınıza bağlı bir misafir profili bulunamadı.");
        }

        Long mId = misafir.getId();
        Map<String, Object> profil = new LinkedHashMap<>();
        profil.put("id", mId);
        profil.put("kullaniciAdi", kullanici.getKullaniciAdi());
        profil.put("ad", misafir.getAd());
        profil.put("soyad", misafir.getSoyad());
        profil.put("kimlikNo", misafir.getKimlikNo());
        profil.put("telefon", misafir.getTelefon());
        profil.put("eposta", misafir.getEposta());
        profil.put("dogumTarihi", misafir.getDogumTarihi() != null ? misafir.getDogumTarihi().toString() : null);
        profil.put("adres", misafir.getAdres());
        profil.put("kvkkOnay", Boolean.TRUE.equals(misafir.getKvkkOnay()));
        profil.put("kvkkOnayTarihi", misafir.getKvkkOnayTarihi() != null ? misafir.getKvkkOnayTarihi().toString() : null);
        profil.put("kvkkVersiyon", misafir.getKvkkVersiyon());

        List<Map<String, Object>> rezervasyonlar = List.of();
        List<Map<String, Object>> ekHizmetler = List.of();
        List<Map<String, Object>> odemeler = List.of();

        if (jdbcTemplate != null) {
            rezervasyonlar = jdbcTemplate.queryForList("""
                SELECT r.id, o.oda_numarasi, r.giris_tarihi, r.cikis_tarihi, r.kisi_sayisi,
                       COALESCE(r.toplam_tutar, 0) AS toplam_tutar, r.durum, r.olusturma_tarihi
                FROM rezervasyon r
                JOIN oda o ON o.id = r.oda_id
                WHERE r.misafir_id = ?
                ORDER BY r.id DESC
            """, mId);

            ekHizmetler = jdbcTemplate.queryForList("""
                SELECT reh.rezervasyon_id, e.hizmet_adi, reh.adet, reh.toplam_tutar
                FROM rezervasyon_ek_hizmet reh
                JOIN rezervasyon r ON r.id = reh.rezervasyon_id
                JOIN ekhizmet e ON e.id = reh.ek_hizmet_id
                WHERE r.misafir_id = ?
                ORDER BY reh.rezervasyon_id DESC
            """, mId);

            odemeler = jdbcTemplate.queryForList("""
                SELECT o.rezervasyon_id, o.fatura_no, o.tutar, o.yontem, o.durum, o.odeme_tarihi
                FROM odemeler o
                JOIN rezervasyon r ON r.id = o.rezervasyon_id
                WHERE r.misafir_id = ?
                ORDER BY o.odeme_tarihi DESC
            """, mId);
        }

        auditKaydet(auth, "KVKK_VERI_INDIRME", "Misafir #" + mId + " kendi kişisel veri dışa aktarımını indirdi.");

        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("olusturmaZamani", LocalDateTime.now().toString());
        resp.put("kvkkBilgisi", "6698 sayılı KVKK Madde 11 kapsamında kişisel veri dışa aktarımı");
        resp.put("profil", profil);
        resp.put("rezervasyonlar", rezervasyonlar);
        resp.put("ekHizmetler", ekHizmetler);
        resp.put("odemeler", odemeler);
        return ResponseEntity.ok(resp);
    }

    @PostMapping("/kvkk-anonimlestir")
    @Transactional
    public ResponseEntity<Object> kvkkAnonimlestir(Authentication auth) {
        Kullanici kullanici = resolveKullanici(auth);
        Misafir misafir = kullanici.getMisafir();
        if (misafir == null) {
            throw new IllegalArgumentException("Hesabınıza bağlı bir misafir profili bulunamadı.");
        }
        if (Boolean.TRUE.equals(misafir.getAnonimlestirildi())) {
            throw new IllegalStateException("Bu hesap zaten anonimleştirilmiştir.");
        }

        Long mId = misafir.getId();
        if (jdbcTemplate != null) {
            Integer aktifRez = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM rezervasyon WHERE misafir_id = ? AND durum IN ('beklemede', 'onayli', 'aktif')",
                    Integer.class, mId);
            if (aktifRez != null && aktifRez > 0) {
                throw new IllegalStateException("Aktif veya bekleyen rezervasyonunuz varken hesabınız anonimleştirilemez. Önce rezervasyonlarınızı iptal edin.");
            }
        }

        String hex = UUID.randomUUID().toString().replace("-", "").substring(0, 6).toUpperCase(Locale.ENGLISH);
        misafir.setAd("Anonim");
        misafir.setSoyad("Misafir");
        misafir.setKimlikNo("ANON" + mId + "_" + hex);
        misafir.setTelefon("0000000000");
        misafir.setEposta("anon_" + mId + "@anonim.local");
        misafir.setAdres("");
        misafir.setAnonimlestirildi(Boolean.TRUE);
        misafirRepository.save(misafir);

        if (jdbcTemplate != null) {
            jdbcTemplate.update("UPDATE misafir SET crm_notu = '' WHERE id = ?", mId);
        }

        if (passwordEncoder != null) {
            kullanici.setSifre(passwordEncoder.encode(UUID.randomUUID().toString()));
            kullaniciRepository.save(kullanici);
        }

        auditKaydet(auth, "KVKK_ANONIMLESTIRME", "Misafir #" + mId + " kişisel verileri anonimleştirildi.");
        return ResponseEntity.ok(Map.of("mesaj", "Kişisel verileriniz 6698 sayılı KVKK kapsamında başarıyla anonimleştirildi. Oturumunuz sonlandırılacaktır."));
    }

    private Kullanici resolveKullanici(Authentication auth) {
        if (auth == null || auth.getName() == null) {
            throw new AccessDeniedException("Bu işlem için giriş yapmalısınız.");
        }
        return kullaniciRepository.findByKullaniciAdi(auth.getName())
                .orElseThrow(() -> new NoSuchElementException("Kullanıcı bulunamadı."));
    }

    private void auditKaydet(Authentication auth, String neYapti, String detay) {
        if (jdbcTemplate != null && auth != null && auth.getName() != null) {
            jdbcTemplate.update(
                    "INSERT INTO audit_logs (kim, ne_yapti, detay) VALUES (?, ?, ?)",
                    auth.getName(), neYapti, detay);
        }
    }
}
