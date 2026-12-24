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
public class YorumEkleIstegi {

    @NotNull(message = "Puan alanı zorunludur")
    @Min(value = 1, message = "Puan 1 ile 5 arasında olmalıdır")
    @Max(value = 5, message = "Puan 1 ile 5 arasında olmalıdır")
    private Integer puan;

    @NotBlank(message = "Yorum alanı boş bırakılamaz")
    @Size(max = 1000, message = "Yorum en fazla 1000 karakter olabilir")
    private String yorum;

    @Size(max = 20, message = "Oda numarası en fazla 20 karakter olabilir")
    private String odaNumarasi;
}
