package com.hotel.reservation.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.math.BigDecimal;

@Data
public class CheckOutRequest {

    @NotNull(message = "Konaklama ID zorunludur")
    private Long konaklamaId;

    @NotNull(message = "Çıkış yapan personel ID zorunludur")
    private Long cikisYapanPersonelId;

    @NotBlank(message = "Ödeme türü zorunludur (nakit, kart)")
    private String odemeTuru;

    private BigDecimal odenenTutar;
}