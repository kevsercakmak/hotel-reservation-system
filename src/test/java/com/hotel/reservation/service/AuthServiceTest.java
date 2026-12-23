package com.hotel.reservation.service;

import com.hotel.reservation.dto.AuthResponse;
import com.hotel.reservation.dto.RegisterRequest;
import com.hotel.reservation.entity.Kullanici;
import com.hotel.reservation.entity.Misafir;
import com.hotel.reservation.entity.Personel;
import com.hotel.reservation.repository.KullaniciRepository;
import com.hotel.reservation.repository.MisafirRepository;
import com.hotel.reservation.repository.PersonelRepository;
import com.hotel.reservation.security.JwtUtil;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    @Mock private KullaniciRepository kullaniciRepository;
    @Mock private MisafirRepository misafirRepository;
    @Mock private PersonelRepository personelRepository;

    private AuthService authService;

    @BeforeEach
    void setUp() {
        JwtUtil jwtUtil = new JwtUtil();
        ReflectionTestUtils.setField(jwtUtil, "secret", "TestSecretKeyForHotelReservationSystem2026!!");
        authService = new AuthService(
                kullaniciRepository,
                misafirRepository,
                personelRepository,
                new BCryptPasswordEncoder(),
                jwtUtil
        );
    }

    @Test
    void genelKayitYoneticiRolunuReddeder() {
        RegisterRequest req = new RegisterRequest();
        req.setKullaniciAdi("sahte_admin");
        req.setSifre("123456");
        req.setRol("yonetici");

        when(kullaniciRepository.existsByKullaniciAdi("sahte_admin")).thenReturn(false);

        assertThrows(AccessDeniedException.class, () -> authService.kayitOl(req));
        verify(kullaniciRepository, never()).save(any());
    }

    @Test
    void genelKayitMisafirOlusturur() {
        RegisterRequest req = new RegisterRequest();
        req.setKullaniciAdi("yeni_misafir");
        req.setSifre("123456");
        req.setRol("misafir");

        when(kullaniciRepository.existsByKullaniciAdi("yeni_misafir")).thenReturn(false);
        when(misafirRepository.save(any(Misafir.class))).thenAnswer(inv -> {
            Misafir m = inv.getArgument(0);
            m.setId(42L);
            return m;
        });
        when(kullaniciRepository.save(any(Kullanici.class))).thenAnswer(inv -> inv.getArgument(0));

        AuthResponse resp = authService.kayitOl(req);

        assertEquals("yeni_misafir", resp.getKullaniciAdi());
        assertEquals("misafir", resp.getRol());
        assertEquals(42L, resp.getMisafirId());
        assertNotNull(resp.getToken());
    }

    @Test
    void yetkiliKullaniciOlusturResepsiyonEkler() {
        RegisterRequest req = new RegisterRequest();
        req.setKullaniciAdi("res_user");
        req.setSifre("123456");
        req.setRol("resepsiyon");

        when(kullaniciRepository.existsByKullaniciAdi("res_user")).thenReturn(false);
        when(personelRepository.save(any(Personel.class))).thenAnswer(inv -> {
            Personel p = inv.getArgument(0);
            p.setId(7L);
            return p;
        });
        when(kullaniciRepository.save(any(Kullanici.class))).thenAnswer(inv -> inv.getArgument(0));

        AuthResponse resp = authService.yetkiliKullaniciOlustur(req);

        assertEquals("resepsiyon", resp.getRol());
        assertEquals(7L, resp.getPersonelId());
    }
}
