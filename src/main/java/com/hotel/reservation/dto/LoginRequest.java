package com.hotel.reservation.dto;

import jakarta.validation.constraints.NotBlank;

public class LoginRequest {

    @NotBlank(message = "Kullanıcı adı zorunludur")
    private String kullaniciAdi;

    @NotBlank(message = "Şifre zorunludur")
    private String sifre;

    public LoginRequest() {
    }

    public String getKullaniciAdi() { return kullaniciAdi; }
    public void setKullaniciAdi(String kullaniciAdi) { this.kullaniciAdi = kullaniciAdi; }

    public String getSifre() { return sifre; }
    public void setSifre(String sifre) { this.sifre = sifre; }
}