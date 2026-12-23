package com.hotel.reservation.controller;

import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DegerlendirmeControllerTest {

    @Mock private EntityManager entityManager;
    @Mock private Query auditQuery;

    private DegerlendirmeController controller;

    @BeforeEach
    void setUp() {
        controller = new DegerlendirmeController();
        ReflectionTestUtils.setField(controller, "entityManager", entityManager);
    }

    @Test
    void sqlInjectionYorumuEngellenir() {
        var auth = new UsernamePasswordAuthenticationToken(
                "misafir1", null, List.of(new SimpleGrantedAuthority("ROLE_MISAFIR")));

        when(entityManager.createNativeQuery(anyString())).thenReturn(auditQuery);
        when(auditQuery.setParameter(anyString(), org.mockito.ArgumentMatchers.any())).thenReturn(auditQuery);
        when(auditQuery.executeUpdate()).thenReturn(1);

        Map<String, Object> sqliPayload = Map.of(
                "puan", 5,
                "yorum", "Harika oda'; DROP TABLE rezervasyon; --"
        );

        assertThrows(IllegalArgumentException.class, () -> controller.yorumEkle(sqliPayload, auth));
    }

    @Test
    void kalinmayanOdayaYorumEngellenir() {
        var auth = new UsernamePasswordAuthenticationToken(
                "misafir1", null, List.of(new SimpleGrantedAuthority("ROLE_MISAFIR")));

        Query userQ = org.mockito.Mockito.mock(Query.class);
        Query odaQ = org.mockito.Mockito.mock(Query.class);
        Query rezQ = org.mockito.Mockito.mock(Query.class);

        when(entityManager.createNativeQuery(org.mockito.ArgumentMatchers.contains("FROM kullanici"))).thenReturn(userQ);
        when(userQ.setParameter(anyString(), org.mockito.ArgumentMatchers.any())).thenReturn(userQ);
        when(userQ.getResultList()).thenReturn(List.of(10L));

        when(entityManager.createNativeQuery(org.mockito.ArgumentMatchers.contains("FROM oda"))).thenReturn(odaQ);
        when(odaQ.setParameter(anyString(), org.mockito.ArgumentMatchers.any())).thenReturn(odaQ);
        when(odaQ.getResultList()).thenReturn(List.of(5L));

        when(entityManager.createNativeQuery(org.mockito.ArgumentMatchers.contains("FROM rezervasyon"))).thenReturn(rezQ);
        when(rezQ.setParameter(anyString(), org.mockito.ArgumentMatchers.any())).thenReturn(rezQ);
        when(rezQ.getResultList()).thenReturn(List.of());

        Map<String, Object> payload = Map.of(
                "puan", 5,
                "odaNumarasi", "101",
                "yorum", "Cok guzel odaydi"
        );

        assertThrows(IllegalStateException.class, () -> controller.yorumEkle(payload, auth));
    }
}
