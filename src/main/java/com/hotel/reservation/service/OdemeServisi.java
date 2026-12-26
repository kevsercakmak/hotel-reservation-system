package com.hotel.reservation.service;

import com.hotel.reservation.entity.Konaklama;
import com.hotel.reservation.entity.Odeme;
import com.hotel.reservation.repository.KonaklamaDeposu;
import com.hotel.reservation.repository.OdemeDeposu;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class OdemeServisi {

    private static final Set<String> GECERLI_ODEME_TURLERI = Set.of("nakit", "kart", "havale", "eft");

    private final OdemeDeposu odemeRepository;
    private final KonaklamaDeposu konaklamaRepository;

    @Transactional
    public Odeme odemeAl(Long konaklamaId, BigDecimal tutar, String odemeTuru) {
        Konaklama konaklama = konaklamaRepository.findById(konaklamaId)
                .orElseThrow(() -> new IllegalArgumentException("Konaklama bulunamadı: " + konaklamaId));

        if (konaklama.getRezervasyon() != null && konaklama.getRezervasyon().getGirisTarihi() != null) {
            LocalDate girisTarihi = konaklama.getRezervasyon().getGirisTarihi();
            if (LocalDate.now().isBefore(girisTarihi)) {
                throw new IllegalStateException("Otelde / kapıda ödeme giriş tarihinden (" + girisTarihi + ") önce yapılamaz. Yalnızca otele giriş tarihinde ödeme alınabilir.");
            }
        }

        if (tutar == null || tutar.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("Ödeme tutarı 0'dan büyük olmalıdır.");
        }

        String normalizedTur = odemeTuru != null ? odemeTuru.trim().toLowerCase(Locale.ENGLISH) : "";
        if (!GECERLI_ODEME_TURLERI.contains(normalizedTur)) {
            throw new IllegalArgumentException("Geçersiz ödeme türü! İzin verilenler: nakit, kart, havale, eft.");
        }

        Odeme odeme = Odeme.builder()
                .konaklama(konaklama)
                .tutar(tutar)
                .odemeTuru(normalizedTur)
                .build();

        // Kayıt eklendiğinde PostgreSQL'deki trg_log_odeme tetikleyicisi otomatik log tutar
        return odemeRepository.save(odeme);
    }

    public List<Odeme> konaklamaOdemeleriniGetir(Long konaklamaId) {
        return odemeRepository.findByKonaklamaId(konaklamaId);
    }
}