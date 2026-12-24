package com.hotel.reservation.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class OdemeFaturaIstegi {

    @NotNull(message = "Rezervasyon ID zorunludur")
    private Long rezervasyonId;

    @Size(max = 30, message = "Ödeme yöntemi en fazla 30 karakter olabilir")
    private String yontem;
}
