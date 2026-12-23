package com.hotel.reservation.service;

import com.hotel.reservation.dto.RezervasyonOlusturRequest;
import com.hotel.reservation.dto.RezervasyonResponse;
import com.hotel.reservation.entity.EkHizmet;
import com.hotel.reservation.entity.Kullanici;
import com.hotel.reservation.entity.Misafir;
import com.hotel.reservation.entity.Oda;
import com.hotel.reservation.entity.Rezervasyon;
import com.hotel.reservation.repository.EkHizmetRepository;
import com.hotel.reservation.repository.KullaniciRepository;
import com.hotel.reservation.repository.MisafirRepository;
import com.hotel.reservation.repository.OdaRepository;
import com.hotel.reservation.repository.RezervasyonRepository;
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
public class RezervasyonService {

    private final RezervasyonRepository rezervasyonRepository;
    private final MisafirRepository misafirRepository;
    private final OdaRepository odaRepository;
    private final KullaniciRepository kullaniciRepository;

    @Autowired(required = false)
    private EmailBildirimService emailBildirimService;

    @Autowired(required = false)
    private EkHizmetRepository ekHizmetRepository;

    @Autowired(required = false)
    private JdbcTemplate jdbcTemplate;

    @Transactional
    public RezervasyonResponse rezervasyonOlustur(RezervasyonOlusturRequest request) {
        return rezervasyonOlustur(request, null);
    }

    @Transactional
    public RezervasyonResponse rezervasyonOlustur(RezervasyonOlusturRequest request, Authentication auth) {
        if (request.getGirisTarihi().isBefore(LocalDate.now())) {
            throw new IllegalArgumentException("Giriş tarihi bugünden önce olamaz.");
        }
        if (!request.getCikisTarihi().isAfter(request.getGirisTarihi())) {
            throw new IllegalArgumentException("Çıkış tarihi giriş tarihinden sonra olmalıdır.");
        }

        Long hedefMisafirId = resolveAuthorizedMisafirId(request.getMisafirId(), auth);

        Misafir misafir = misafirRepository.findById(hedefMisafirId)
                .orElseThrow(() -> new RuntimeException("Misafir bulunamadı: " + hedefMisafirId));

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

        Oda oda = odaRepository.findById(request.getOdaId())
                .orElseThrow(() -> new RuntimeException("Oda bulunamadı: " + request.getOdaId()));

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

        long geceSayisi = ChronoUnit.DAYS.between(request.getGirisTarihi(), request.getCikisTarihi());
        BigDecimal gecelik = (oda.getOdaTipi() != null && oda.getOdaTipi().getTemelFiyat() != null)
                ? oda.getOdaTipi().getTemelFiyat()
                : BigDecimal.ZERO;
        BigDecimal toplamTutar = gecelik.multiply(BigDecimal.valueOf(geceSayisi));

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

    public List<RezervasyonResponse> tumRezervasyonlar() {
        return rezervasyonRepository.findAll().stream()
                .map(this::mapToResponse)
                .collect(Collectors.toList());
    }

    private RezervasyonResponse mapToResponse(Rezervasyon r) {
        return RezervasyonResponse.builder()
                .id(r.getId())
                .misafirAdSoyad(r.getMisafir().getAd() + " " + r.getMisafir().getSoyad())
                .odaNumarasi(r.getOda().getOdaNumarasi())
                .odaTipi(r.getOda().getOdaTipi() != null ? r.getOda().getOdaTipi().getTipAdi() : null)
                .girisTarihi(r.getGirisTarihi())
                .cikisTarihi(r.getCikisTarihi())
                .kisiSayisi(r.getKisiSayisi())
                .toplamTutar(r.getToplamTutar())
                .durum(r.getDurum())
                .build();
    }

    public List<RezervasyonResponse> misafirRezervasyonlariniGetir(Long misafirId) {
        return misafirRezervasyonlariniGetir(misafirId, null);
    }

    // Misafirin kendi rezervasyonlarını ve durumlarını listeleme
    public List<RezervasyonResponse> misafirRezervasyonlariniGetir(Long misafirId, Authentication auth) {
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