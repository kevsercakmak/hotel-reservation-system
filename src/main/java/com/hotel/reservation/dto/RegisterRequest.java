package com.hotel.reservation.dto;

import jakarta.validation.constraints.NotBlank;

public class RegisterRequest {

    @NotBlank(message = "Kullanıcı adı zorunludur")
    private String kullaniciAdi;

    @NotBlank(message = "Şifre zorunludur")
    private String sifre;

    @NotBlank(message = "Rol zorunludur (misafir, resepsiyon, yonetici)")
    private String rol;

    private Long misafirId;
    private Long personelId;
    private String ad;
    private String soyad;

    public RegisterRequest() {
    }

    public String getKullaniciAdi() { return kullaniciAdi; }
    public void setKullaniciAdi(String kullaniciAdi) { this.kullaniciAdi = kullaniciAdi; }

    public String getSifre() { return sifre; }
    public void setSifre(String sifre) { this.sifre = sifre; }

    public String getRol() { return rol; }
    public void setRol(String rol) { this.rol = rol; }

    public Long getMisafirId() { return misafirId; }
    public void setMisafirId(Long misafirId) { this.misafirId = misafirId; }

    public Long getPersonelId() { return personelId; }
    public void setPersonelId(Long personelId) { this.personelId = personelId; }

    public String getAd() { return ad; }
    public void setAd(String ad) { this.ad = ad; }

    public String getSoyad() { return soyad; }
    public void setSoyad(String soyad) { this.soyad = soyad; }
}