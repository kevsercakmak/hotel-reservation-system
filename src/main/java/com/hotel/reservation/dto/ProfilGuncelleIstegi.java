package com.hotel.reservation.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class ProfilGuncelleIstegi {

    @Size(max = 30, message = "Telefon numarası en fazla 30 karakter olabilir")
    private String telefon;

    @Size(max = 120, message = "E-posta adresi en fazla 120 karakter olabilir")
    private String eposta;

    @Size(max = 500, message = "Adres en fazla 500 karakter olabilir")
    private String adres;
}
