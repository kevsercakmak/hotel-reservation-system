package com.hotel.reservation.service;

import com.hotel.reservation.dto.RezervasyonOlusturIstegi;
import com.hotel.reservation.dto.RezervasyonYaniti;
import com.hotel.reservation.entity.EkHizmet;
import com.hotel.reservation.entity.Kullanici;
import com.hotel.reservation.entity.Misafir;
import com.hotel.reservation.entity.Oda;
import com.hotel.reservation.entity.Rezervasyon;
import com.hotel.reservation.repository.EkHizmetDeposu;
import com.hotel.reservation.repository.KullaniciDeposu;
import com.hotel.reservation.repository.MisafirDeposu;
import com.hotel.reservation.repository.OdaDeposu;
import com.hotel.reservation.repository.RezervasyonDeposu;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class RezervasyonServisi {

    private final RezervasyonDeposu rezervasyonRepository;
    private final MisafirDeposu misafirRepository;
    private final OdaDeposu odaRepository;
    private final KullaniciDeposu kullaniciRepository;

    @Autowired(required = false)
    private EpostaBildirimServisi emailBildirimService;

    @Autowired(required = false)
    private EkHizmetDeposu ekHizmetRepository;

    @Autowired(required = false)
    private JdbcTemplate jdbcTemplate;

    @Autowired(required = false)
    private FiyatlamaServisi fiyatlamaService;

    @Transactional
    public RezervasyonYaniti rezervasyonOlustur(RezervasyonOlusturIstegi request) {
        return rezervasyonOlustur(request, null);
    }

    @Transactional
    public RezervasyonYaniti rezervasyonOlustur(RezervasyonOlusturIstegi request, Authentication auth) {
        if (request.getGirisTarihi().isBefore(LocalDate.now())) {
            throw new IllegalArgumentException("Giriş tarihi bugünden önce olamaz.");
        }
        if (!request.getCikisTarihi().isAfter(request.getGirisTarihi())) {
            throw new IllegalArgumentException("Çıkış tarihi giriş tarihinden sonra olmalıdır.");
        }
        long geceSayisi = ChronoUnit.DAYS.between(request.getGirisTarihi(), request.getCikisTarihi());
        if (geceSayisi > FiyatlamaServisi.MAX_KONAKLAMA_GUN) {
            throw new IllegalArgumentException("Tek rezervasyonda en fazla " + FiyatlamaServisi.MAX_KONAKLAMA_GUN + " gece seçilebilir.");
        }

        Long hedefMisafirId = resolveAuthorizedMisafirId(request.getMisafirId(), auth);

        Misafir misafir = misafirRepository.findById(hedefMisafirId)
                .orElseThrow(() -> new java.util.NoSuchElementException("Misafir bulunamadı: " + hedefMisafirId));

        if (Boolean.TRUE.equals(misafir.getKaraListe())) {
            throw new AccessDeniedException("Kara listedeki misafir adına yeni rezervasyon oluşturulamaz.");
        }

        // Müşterinin rezervasyon sırasında girdiği iletişim bilgilerini güncelle
        boolean misafirDegisti = false;
        if (request.getTelefon() != null && !request.getTelefon().isBlank()) {
            misafir.setTelefon(request.getTelefon().trim());
            misafirDegisti = true;
        }
        if (request.getEposta() != null && !request.getEposta().isBlank()) {
            String yeniEposta = request.getEposta().trim();
            if (!yeniEposta.contains("@")) {
                throw new IllegalArgumentException("Lütfen geçerli bir e-posta adresi girin.");
            }
            misafirRepository.findByEposta(yeniEposta)
                    .filter(m -> !m.getId().equals(misafir.getId()))
                    .ifPresent(m -> {
                        throw new IllegalArgumentException("Bu e-posta adresi başka bir misafir hesabına kayıtlı.");
                    });
            misafir.setEposta(yeniEposta);
            misafirDegisti = true;
        }
        if (request.getAdres() != null && !request.getAdres().isBlank()) {
            misafir.setAdres(request.getAdres().trim());
            misafirDegisti = true;
        }
        if (misafirDegisti) {
            misafirRepository.save(misafir);
        }

        // Eşzamanlı çifte rezervasyonu önlemek için oda satırını PESSIMISTIC_WRITE ile kilitle
        Oda oda = odaRepository.findByIdForUpdate(request.getOdaId())
                .or(() -> odaRepository.findById(request.getOdaId()))
                .orElseThrow(() -> new java.util.NoSuchElementException("Oda bulunamadı: " + request.getOdaId()));

        if ("bakimda".equalsIgnoreCase(oda.getDurum())) {
            throw new IllegalStateException("Bakımda olan bir odaya rezervasyon yapılamaz.");
        }

        if (oda.getOdaTipi() != null && request.getKisiSayisi() > oda.getOdaTipi().getKapasite()) {
            throw new IllegalArgumentException("Kişi sayısı oda kapasitesini (" + oda.getOdaTipi().getKapasite() + ") aşıyor.");
        }

        // Servis seviyesinde tarih çakışma kontrolü
        boolean cakismaVar = rezervasyonRepository.existsCakisma(
                request.getOdaId(),
                request.getGirisTarihi(),
                request.getCikisTarihi()
        );

        if (cakismaVar) {
            throw new IllegalStateException("Seçilen tarihler arasında bu oda zaten doludur.");
        }

        BigDecimal gecelik = (oda.getOdaTipi() != null && oda.getOdaTipi().getTemelFiyat() != null)
                ? oda.getOdaTipi().getTemelFiyat()
                : BigDecimal.ZERO;
        BigDecimal toplamTutar;
        if (fiyatlamaService != null) {
            Long odaTipiId = oda.getOdaTipi() != null ? oda.getOdaTipi().getId() : null;
            toplamTutar = fiyatlamaService.hesapla(
                    odaTipiId, gecelik, oda.getKat(), oda.getManzara(), request.getGirisTarihi(), request.getCikisTarihi(), null
            ).dinamikToplam();
        } else {
            toplamTutar = FiyatlamaServisi.odaGecelikFiyatHesapla(gecelik, oda.getKat(), oda.getManzara())
                    .multiply(BigDecimal.valueOf(geceSayisi));
        }

        // Ek hizmet fiyatlarını toplam tutara dahil et
        List<EkHizmet> seciliHizmetler = List.of();
        if (request.getEkHizmetIds() != null && !request.getEkHizmetIds().isEmpty() && ekHizmetRepository != null) {
            seciliHizmetler = ekHizmetRepository.findAllById(request.getEkHizmetIds());
            for (EkHizmet h : seciliHizmetler) {
                if (h.getBirimFiyat() != null) {
                    toplamTutar = toplamTutar.add(h.getBirimFiyat());
                }
            }
        }

        Rezervasyon rezervasyon = Rezervasyon.builder()
                .misafir(misafir)
                .oda(oda)
                .girisTarihi(request.getGirisTarihi())
                .cikisTarihi(request.getCikisTarihi())
                .kisiSayisi(request.getKisiSayisi())
                .toplamTutar(toplamTutar)
                .durum("beklemede")
                .build();

        Rezervasyon kaydedilen = rezervasyonRepository.save(rezervasyon);

        if (!seciliHizmetler.isEmpty() && jdbcTemplate != null && kaydedilen.getId() != null) {
            for (EkHizmet h : seciliHizmetler) {
                jdbcTemplate.update(
                        "INSERT INTO rezervasyon_ek_hizmet (rezervasyon_id, ek_hizmet_id, adet, toplam_tutar) VALUES (?, ?, 1, ?)",
                        kaydedilen.getId(), h.getId(), h.getBirimFiyat());
            }
        }

        if (emailBildirimService != null) {
            emailBildirimService.rezervasyonBildirimiGonder(
                    kaydedilen.getId(), "Rezervasyon Talebiniz Alındı",
                    "Rezervasyonunuz onaylandığında tekrar bilgilendirileceksiniz.");
        }

        return mapToResponse(kaydedilen);
    }

    public List<RezervasyonYaniti> tumRezervasyonlar() {
        return rezervasyonRepository.findAll().stream()
                .map(this::mapToResponse)
                .collect(Collectors.toList());
    }

    private RezervasyonYaniti mapToResponse(Rezervasyon r) {
        return RezervasyonYaniti.builder()
                .id(r.getId())
                .misafirAdSoyad(r.getMisafir().getAd() + " " + r.getMisafir().getSoyad())
                .odaNumarasi(r.getOda().getOdaNumarasi())
                .odaTipi(r.getOda().getOdaTipi() != null ? r.getOda().getOdaTipi().getTipAdi() : null)
                .girisTarihi(r.getGirisTarihi())
                .cikisTarihi(r.getCikisTarihi())
                .kisiSayisi(r.getKisiSayisi())
                .toplamTutar(r.getToplamTutar())
                .durum(r.getDurum())
                .olusturmaTarihi(r.getOlusturmaTarihi())
                .build();
    }

    public List<RezervasyonYaniti> misafirRezervasyonlariniGetir(Long misafirId) {
        return misafirRezervasyonlariniGetir(misafirId, null);
    }

    // Misafirin kendi rezervasyonlarını ve durumlarını listeleme
    public List<RezervasyonYaniti> misafirRezervasyonlariniGetir(Long misafirId, Authentication auth) {
        Long hedefMisafirId = resolveAuthorizedMisafirId(misafirId, auth);
        return rezervasyonRepository.findByMisafirIdOrderByOlusturmaTarihiDesc(hedefMisafirId).stream()
                .map(this::mapToResponse)
                .collect(Collectors.toList());
    }

    @Transactional
    public String rezervasyonIptalEt(Long rezervasyonId) {
        return rezervasyonIptalEt(rezervasyonId, null);
    }

    // Rezervasyon İptali (Sadece 'beklemede' veya 'onayli' olanlar iptal edilebilir)
    @Transactional
    public String rezervasyonIptalEt(Long rezervasyonId, Authentication auth) {
        Rezervasyon rezervasyon = rezervasyonRepository.findById(rezervasyonId)
                .orElseThrow(() -> new RuntimeException("Rezervasyon bulunamadı: " + rezervasyonId));

        if (auth != null && !isStaff(auth)) {
            Kullanici kullanici = kullaniciRepository.findByKullaniciAdi(auth.getName()).orElse(null);
            Long kendiMisafirId = (kullanici != null && kullanici.getMisafir() != null) ? kullanici.getMisafir().getId() : null;
            if (kendiMisafirId == null || !kendiMisafirId.equals(rezervasyon.getMisafir().getId())) {
                throw new AccessDeniedException("Yalnızca kendi rezervasyonlarınızı iptal edebilirsiniz.");
            }
        }

        if ("iptal".equalsIgnoreCase(rezervasyon.getDurum())) {
            throw new IllegalStateException("Bu rezervasyon zaten iptal edilmiş.");
        }
        if ("tamamlandi".equalsIgnoreCase(rezervasyon.getDurum()) || "aktif".equalsIgnoreCase(rezervasyon.getDurum())) {
            throw new IllegalStateException("Aktif veya tamamlanmış bir konaklamanın rezervasyonu iptal edilemez.");
        }

        rezervasyon.setDurum("iptal");
        rezervasyonRepository.save(rezervasyon);

        if (jdbcTemplate != null) {
            // Ödenmiş online fatura varsa iade olarak işaretle ve verilen +50 sadakat puanını geri al
            int iadeSayisi = jdbcTemplate.update(
                    "UPDATE odemeler SET durum = 'iade_edildi' WHERE rezervasyon_id = ? AND durum = 'odendi'",
                    rezervasyonId);
            jdbcTemplate.update(
                    "UPDATE odemeler SET durum = 'iptal' WHERE rezervasyon_id = ? AND durum = 'bekliyor'",
                    rezervasyonId);
            if (iadeSayisi > 0 && rezervasyon.getMisafir() != null) {
                jdbcTemplate.update(
                        "UPDATE misafir SET sadakat_puani = GREATEST(COALESCE(sadakat_puani, 0) - 50, 0) WHERE id = ?",
                        rezervasyon.getMisafir().getId());
            }
            String kim = (auth != null && auth.getName() != null) ? auth.getName() : "misafir";
            jdbcTemplate.update(
                    "INSERT INTO audit_logs (kim, ne_yapti, detay) VALUES (?, 'REZERVASYON_IPTAL', ?)",
                    kim, "Rezervasyon #" + rezervasyonId + " iptal edildi" + (iadeSayisi > 0 ? " (ödeme iade işaretlendi)" : ""));
        }

        if (emailBildirimService != null) {
            emailBildirimService.rezervasyonBildirimiGonder(rezervasyonId, "Rezervasyonunuz İptal Edildi", null);
        }

        return "Rezervasyon (#" + rezervasyonId + ") başarıyla iptal edildi.";
    }

    private Long resolveAuthorizedMisafirId(Long requestedMisafirId, Authentication auth) {
        if (auth == null || isStaff(auth)) {
            return requestedMisafirId;
        }
        Kullanici kullanici = kullaniciRepository.findByKullaniciAdi(auth.getName()).orElse(null);
        if (kullanici == null || kullanici.getMisafir() == null) {
            throw new AccessDeniedException("Hesabınıza bağlı bir misafir kaydı bulunamadı.");
        }
        Long kendiMisafirId = kullanici.getMisafir().getId();
        if (requestedMisafirId != null && !requestedMisafirId.equals(kendiMisafirId)) {
            throw new AccessDeniedException("Başka bir misafir adına işlem yapamazsınız.");
        }
        return kendiMisafirId;
    }

    private boolean isStaff(Authentication auth) {
        return auth.getAuthorities().stream()
                .anyMatch(a -> {
                    String role = a.getAuthority();
                    return "ROLE_YONETICI".equals(role) || "ROLE_RESEPSIYON".equals(role) || "ROLE_PERSONEL".equals(role);
                });
    }
}