package com.hotel.reservation.dto;

import lombok.Builder;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Data
@Builder
public class RezervasyonYaniti {
    private Long id;
    private String misafirAdSoyad;
    private String odaNumarasi;
    private String odaTipi;
    private LocalDate girisTarihi;
    private LocalDate cikisTarihi;
    private Integer kisiSayisi;
    private BigDecimal toplamTutar;
    private String durum;
    private LocalDateTime olusturmaTarihi;
}