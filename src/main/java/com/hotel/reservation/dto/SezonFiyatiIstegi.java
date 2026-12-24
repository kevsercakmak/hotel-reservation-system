package com.hotel.reservation.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDate;

@Data
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class SezonFiyatiIstegi {

    @NotNull(message = "Oda tipi zorunludur")
    private Long odaTipiId;

    @NotNull(message = "Başlangıç tarihi zorunludur")
    private LocalDate baslangicTarihi;

    @NotNull(message = "Bitiş tarihi zorunludur")
    private LocalDate bitisTarihi;

    @NotNull(message = "Gecelik fiyat zorunludur")
    @DecimalMin(value = "0.01", message = "Gecelik fiyat 0'dan büyük olmalıdır")
    private BigDecimal gecelikFiyat;
}
