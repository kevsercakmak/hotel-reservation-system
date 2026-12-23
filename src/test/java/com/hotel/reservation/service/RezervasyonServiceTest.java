package com.hotel.reservation.service;

import com.hotel.reservation.dto.RezervasyonOlusturRequest;
import com.hotel.reservation.dto.RezervasyonResponse;
import com.hotel.reservation.entity.Kullanici;
import com.hotel.reservation.entity.Misafir;
import com.hotel.reservation.entity.Oda;
import com.hotel.reservation.entity.OdaTipi;
import com.hotel.reservation.entity.Rezervasyon;
import com.hotel.reservation.repository.KullaniciRepository;
import com.hotel.reservation.repository.MisafirRepository;
import com.hotel.reservation.repository.OdaRepository;
import com.hotel.reservation.repository.RezervasyonRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RezervasyonServiceTest {

    @Mock private RezervasyonRepository rezervasyonRepository;
    @Mock private MisafirRepository misafirRepository;
    @Mock private OdaRepository odaRepository;
    @Mock private KullaniciRepository kullaniciRepository;

    private RezervasyonService rezervasyonService;

    @BeforeEach
    void setUp() {
        rezervasyonService = new RezervasyonService(
                rezervasyonRepository, misafirRepository, odaRepository, kullaniciRepository);
    }

    @Test
    void bakimdakiOdayaRezervasyonEngellenir() {
        Misafir misafir = Misafir.builder().id(1L).ad("Ali").soyad("Yilmaz").build();
        OdaTipi tip = OdaTipi.builder().id(1L).tipAdi("Standart").kapasite(2).temelFiyat(new BigDecimal("1500")).build();
        Oda oda = Oda.builder().id(10L).odaNumarasi("101").durum("bakimda").odaTipi(tip).build();

        RezervasyonOlusturRequest req = new RezervasyonOlusturRequest();
        req.setMisafirId(1L);
        req.setOdaId(10L);
        req.setGirisTarihi(LocalDate.now().plusDays(1));
        req.setCikisTarihi(LocalDate.now().plusDays(3));
        req.setKisiSayisi(2);

        when(misafirRepository.findById(1L)).thenReturn(Optional.of(misafir));
        when(odaRepository.findById(10L)).thenReturn(Optional.of(oda));

        assertThrows(IllegalStateException.class, () -> rezervasyonService.rezervasyonOlustur(req));
    }

    @Test
    void kapasiteAsimiReddedilir() {
        Misafir misafir = Misafir.builder().id(1L).ad("Ali").soyad("Yilmaz").build();
        OdaTipi tip = OdaTipi.builder().id(1L).tipAdi("Standart").kapasite(2).temelFiyat(new BigDecimal("1500")).build();
        Oda oda = Oda.builder().id(10L).odaNumarasi("101").durum("bos").odaTipi(tip).build();

        RezervasyonOlusturRequest req = new RezervasyonOlusturRequest();
        req.setMisafirId(1L);
        req.setOdaId(10L);
        req.setGirisTarihi(LocalDate.now().plusDays(1));
        req.setCikisTarihi(LocalDate.now().plusDays(3));
        req.setKisiSayisi(4);

        when(misafirRepository.findById(1L)).thenReturn(Optional.of(misafir));
        when(odaRepository.findById(10L)).thenReturn(Optional.of(oda));

        assertThrows(IllegalArgumentException.class, () -> rezervasyonService.rezervasyonOlustur(req));
    }

    @Test
    void toplamTutarHesaplanirVeKaydedilir() {
        Misafir misafir = Misafir.builder().id(1L).ad("Ali").soyad("Yilmaz").build();
        OdaTipi tip = OdaTipi.builder().id(1L).tipAdi("Deluxe").kapasite(3).temelFiyat(new BigDecimal("2500.00")).build();
        Oda oda = Oda.builder().id(10L).odaNumarasi("201").durum("bos").odaTipi(tip).build();

        RezervasyonOlusturRequest req = new RezervasyonOlusturRequest();
        req.setMisafirId(1L);
        req.setOdaId(10L);
        req.setGirisTarihi(LocalDate.now().plusDays(2));
        req.setCikisTarihi(LocalDate.now().plusDays(5));
        req.setKisiSayisi(2);

        when(misafirRepository.findById(1L)).thenReturn(Optional.of(misafir));
        when(odaRepository.findById(10L)).thenReturn(Optional.of(oda));
        when(rezervasyonRepository.existsCakisma(10L, req.getGirisTarihi(), req.getCikisTarihi())).thenReturn(false);
        when(rezervasyonRepository.save(any(Rezervasyon.class))).thenAnswer(inv -> {
            Rezervasyon r = inv.getArgument(0);
            r.setId(99L);
            return r;
        });

        RezervasyonResponse resp = rezervasyonService.rezervasyonOlustur(req);

        assertEquals(99L, resp.getId());
        assertEquals(new BigDecimal("7500.00"), resp.getToplamTutar());
        assertEquals("Deluxe", resp.getOdaTipi());
    }

    @Test
    void baskaMisafirinRezervasyonunuGormeEngellenir() {
        Misafir kendiMisafir = Misafir.builder().id(5L).ad("Ayse").soyad("Kaya").build();
        Kullanici kullanici = new Kullanici(1L, "ayse", "hash", "misafir", kendiMisafir, null);
        var auth = new UsernamePasswordAuthenticationToken(
                "ayse", null, List.of(new SimpleGrantedAuthority("ROLE_MISAFIR")));

        when(kullaniciRepository.findByKullaniciAdi("ayse")).thenReturn(Optional.of(kullanici));

        assertThrows(AccessDeniedException.class,
                () -> rezervasyonService.misafirRezervasyonlariniGetir(99L, auth));
    }

    @Test
    void bugundenOncekiGirisTarihiReddedilir() {
        RezervasyonOlusturRequest req = new RezervasyonOlusturRequest();
        req.setMisafirId(1L);
        req.setOdaId(10L);
        req.setGirisTarihi(LocalDate.now().minusDays(1));
        req.setCikisTarihi(LocalDate.now().plusDays(2));
        req.setKisiSayisi(2);

        assertThrows(IllegalArgumentException.class, () -> rezervasyonService.rezervasyonOlustur(req));
    }

    @Test
    void cikisTarihiGirisTarihindenOnceOlamaz() {
        RezervasyonOlusturRequest req = new RezervasyonOlusturRequest();
        req.setMisafirId(1L);
        req.setOdaId(10L);
        req.setGirisTarihi(LocalDate.now().plusDays(5));
        req.setCikisTarihi(LocalDate.now().plusDays(3));
        req.setKisiSayisi(2);

        assertThrows(IllegalArgumentException.class, () -> rezervasyonService.rezervasyonOlustur(req));
    }
}
