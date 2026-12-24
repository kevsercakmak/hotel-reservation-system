package com.hotel.reservation.service;

import com.hotel.reservation.dto.CikisIstegi;
import com.hotel.reservation.entity.Konaklama;
import com.hotel.reservation.entity.Oda;
import com.hotel.reservation.entity.Odeme;
import com.hotel.reservation.entity.Personel;
import com.hotel.reservation.entity.Rezervasyon;
import com.hotel.reservation.repository.KonaklamaDeposu;
import com.hotel.reservation.repository.OdaDeposu;
import com.hotel.reservation.repository.OdemeDeposu;
import com.hotel.reservation.repository.PersonelDeposu;
import com.hotel.reservation.repository.RezervasyonDeposu;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class CikisServisi {

    private static final Set<String> GECERLI_ODEME_TURLERI = Set.of("nakit", "kart", "havale", "eft");

    private final KonaklamaDeposu konaklamaRepository;
    private final OdemeDeposu odemeRepository;
    private final OdaDeposu odaRepository;
    private final PersonelDeposu personelRepository;
    private final RezervasyonDeposu rezervasyonRepository;

    @Autowired(required = false)
    private TemizlikOtomasyonServisi temizlikOtomasyonService;

    @Autowired(required = false)
    private EpostaBildirimServisi emailBildirimService;

    @Transactional(rollbackFor = Exception.class)
    public String checkOutYap(CikisIstegi request) {
        // 1. ADIM: Konaklamayı ve çıkış yapacak personeli bul
        Konaklama konaklama = konaklamaRepository.findById(request.getKonaklamaId())
                .orElseThrow(() -> new RuntimeException("Konaklama kaydı bulunamadı!"));

        if (konaklama.getGercekCikisZamani() != null) {
            throw new IllegalStateException("Bu konaklama zaten kapatılmış.");
        }

        Personel cikisPersoneli = personelRepository.findById(request.getCikisYapanPersonelId())
                .orElseThrow(() -> new RuntimeException("Personel bulunamadı!"));

        // 1. ADIM: Konaklamayı kapat
        konaklama.setGercekCikisZamani(LocalDateTime.now());
        konaklama.setCikisYapanPersonel(cikisPersoneli);
        konaklamaRepository.save(konaklama);

        // 2. ADIM: Ödeme kaydını oluştur (Hata olursa 1. adım dahil TÜM işlem ROLLBACK olur)
        if (request.getOdenenTutar() == null || request.getOdenenTutar().compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("Ödeme tutarı 0 veya negatif olamaz! İşlem geri alınıyor (ROLLBACK).");
        }

        String odemeTuru = request.getOdemeTuru() != null ? request.getOdemeTuru().trim().toLowerCase() : "";
        if (!GECERLI_ODEME_TURLERI.contains(odemeTuru)) {
            throw new IllegalArgumentException("Geçersiz ödeme türü. İzin verilenler: nakit, kart, havale, eft.");
        }

        Odeme odeme = new Odeme();
        odeme.setKonaklama(konaklama);
        odeme.setTutar(request.getOdenenTutar());
        odeme.setOdemeTuru(odemeTuru);
        odeme.setTarih(LocalDateTime.now());
        odemeRepository.save(odeme);

        // 3. ADIM: Oda durumunu 'temizlikte' ve rezervasyonu 'tamamlandi' olarak güncelle + temizlik personeli ata
        Rezervasyon rezervasyon = konaklama.getRezervasyon();
        Oda oda = rezervasyon.getOda();
        oda.setDurum("temizlikte");
        odaRepository.save(oda);

        rezervasyon.setDurum("tamamlandi");
        rezervasyonRepository.save(rezervasyon);

        String atananPersonel = null;
        if (temizlikOtomasyonService != null) {
            atananPersonel = temizlikOtomasyonService.cikisSonrasiOtomatikPersonelAta(oda.getId(), cikisPersoneli.getAd());
        }
        if (emailBildirimService != null) {
            emailBildirimService.rezervasyonBildirimiGonder(rezervasyon.getId(), "Check-out ve Ödeme İşleminiz Tamamlandı", null);
        }

        return "Check-out başarılı. Oda (" + oda.getOdaNumarasi() + ") temizlikte durumuna alındı ve ödeme kaydedildi." +
                (atananPersonel != null ? " Temizlik için " + atananPersonel + " otomatik atandı." : "");
    }
}