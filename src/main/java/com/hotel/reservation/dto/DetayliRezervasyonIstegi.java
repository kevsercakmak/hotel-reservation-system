package com.hotel.reservation.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.time.LocalDate;
import java.util.List;

@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class DetayliRezervasyonIstegi {

    @NotNull(message = "Oda ID zorunludur")
    private Long odaId;

    private Long misafirId;

    @NotNull(message = "Giriş tarihi zorunludur")
    private LocalDate girisTarihi;

    @NotNull(message = "Çıkış tarihi zorunludur")
    private LocalDate cikisTarihi;

    @Min(value = 1, message = "Kişi sayısı en az 1 olmalıdır")
    @Max(value = 20, message = "Kişi sayısı en fazla 20 olabilir")
    private Integer kisiSayisi;

    @Size(max = 40, message = "Kupon kodu en fazla 40 karakter olabilir")
    private String kuponKodu;

    @Size(max = 30, message = "Telefon numarası en fazla 30 karakter olabilir")
    private String telefon;

    @Size(max = 120, message = "E-posta adresi en fazla 120 karakter olabilir")
    private String eposta;

    @Size(max = 500, message = "Adres en fazla 500 karakter olabilir")
    private String adres;

    private List<Long> ekHizmetIds;
}
