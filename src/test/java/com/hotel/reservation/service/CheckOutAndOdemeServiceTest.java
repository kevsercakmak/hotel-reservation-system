package com.hotel.reservation.service;

import com.hotel.reservation.dto.CheckOutRequest;
import com.hotel.reservation.entity.*;
import com.hotel.reservation.repository.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CheckOutAndOdemeServiceTest {

    @Mock private KonaklamaRepository konaklamaRepository;
    @Mock private OdemeRepository odemeRepository;
    @Mock private OdaRepository odaRepository;
    @Mock private PersonelRepository personelRepository;
    @Mock private RezervasyonRepository rezervasyonRepository;

    private CheckOutService checkOutService;
    private OdemeService odemeService;

    @BeforeEach
    void setUp() {
        checkOutService = new CheckOutService(
                konaklamaRepository, odemeRepository, odaRepository, personelRepository, rezervasyonRepository);
        odemeService = new OdemeService(odemeRepository, konaklamaRepository);
    }

    @Test
    void checkOutOdayiTemizlikteVeRezervasyonuTamamlandiYapar() {
        Oda oda = Oda.builder().id(1L).odaNumarasi("101").durum("dolu").build();
        Rezervasyon rez = Rezervasyon.builder().id(2L).oda(oda).durum("aktif").build();
        Konaklama konaklama = Konaklama.builder().id(3L).rezervasyon(rez).build();
        Personel personel = Personel.builder().id(4L).ad("Ahmet").soyad("Yilmaz").gorev("resepsiyon").build();

        CheckOutRequest req = new CheckOutRequest();
        req.setKonaklamaId(3L);
        req.setCikisYapanPersonelId(4L);
        req.setOdemeTuru("HAVALE");
        req.setOdenenTutar(new BigDecimal("3500.00"));

        when(konaklamaRepository.findById(3L)).thenReturn(Optional.of(konaklama));
        when(personelRepository.findById(4L)).thenReturn(Optional.of(personel));
        when(odemeRepository.save(any(Odeme.class))).thenAnswer(inv -> inv.getArgument(0));

        String result = checkOutService.checkOutYap(req);

        assertTrue(result.contains("101"));
        assertEquals("temizlikte", oda.getDurum());
        assertEquals("tamamlandi", rez.getDurum());
        assertNotNull(konaklama.getGercekCikisZamani());
    }

    @Test
    void odemeServiceHavaleDesteklerVeNegatifTutariReddeder() {
        Konaklama konaklama = Konaklama.builder().id(3L).build();
        when(konaklamaRepository.findById(3L)).thenReturn(Optional.of(konaklama));
        when(odemeRepository.save(any(Odeme.class))).thenAnswer(inv -> inv.getArgument(0));

        Odeme odeme = odemeService.odemeAl(3L, new BigDecimal("1200.00"), "EFT");
        assertEquals("eft", odeme.getOdemeTuru());

        assertThrows(IllegalArgumentException.class,
                () -> odemeService.odemeAl(3L, BigDecimal.ZERO, "kart"));
        assertThrows(IllegalArgumentException.class,
                () -> odemeService.odemeAl(3L, new BigDecimal("500"), "kripto"));
    }
}
