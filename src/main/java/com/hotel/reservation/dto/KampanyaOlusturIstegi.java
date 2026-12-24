package com.hotel.reservation.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class KampanyaOlusturIstegi {

    @NotBlank(message = "Kupon kodu zorunludur")
    @Size(max = 40, message = "Kupon kodu en fazla 40 karakter olabilir")
    private String kod;

    @NotBlank(message = "Açıklama zorunludur")
    @Size(max = 255, message = "Açıklama en fazla 255 karakter olabilir")
    private String aciklama;

    @NotNull(message = "İndirim oranı zorunludur")
    @Min(value = 1, message = "İndirim oranı 1 ile 90 arasında olmalıdır")
    @Max(value = 90, message = "İndirim oranı 1 ile 90 arasında olmalıdır")
    private Integer indirimOrani;
}
