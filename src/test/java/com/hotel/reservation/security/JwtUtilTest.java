package com.hotel.reservation.security;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.*;

class JwtUtilTest {

    private JwtUtil jwtUtil;

    @BeforeEach
    void setUp() {
        jwtUtil = new JwtUtil();
        ReflectionTestUtils.setField(jwtUtil, "secret", "TestSecretKeyForHotelReservationSystem2026!!");
    }

    @Test
    void tokenUretVeDogrula() {
        String token = jwtUtil.tokenUret("ali_misafir", "misafir");

        assertNotNull(token);
        assertTrue(jwtUtil.tokenGecerliMi(token));
        assertEquals("ali_misafir", jwtUtil.kullaniciAdiCikar(token));
        assertEquals("misafir", jwtUtil.rolCikar(token));
    }

    @Test
    void bozukTokenReddedilir() {
        assertFalse(jwtUtil.tokenGecerliMi("gecersiz.jwt.token"));
        assertFalse(jwtUtil.tokenGecerliMi(""));
    }
}
