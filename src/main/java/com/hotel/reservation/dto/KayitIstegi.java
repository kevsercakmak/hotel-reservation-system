package com.hotel.reservation.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public class KayitIstegi {

    @NotBlank(message = "Kullanıcı adı zorunludur")
    @Size(max = 60, message = "Kullanıcı adı en fazla 60 karakter olabilir")
    private String kullaniciAdi;

    @NotBlank(message = "Şifre zorunludur")
    @Size(max = 72, message = "Şifre en fazla 72 karakter olabilir")
    private String sifre;

    @NotBlank(message = "Rol zorunludur (misafir, resepsiyon, yonetici)")
    private String rol;

    private Long misafirId;
    private Long personelId;
    private String ad;
    private String soyad;
    private String kimlikNo;
    private String telefon;
    @Size(max = 120, message = "E-posta adresi en fazla 120 karakter olabilir")
    private String eposta;
    private String dogumTarihi;
    @Size(max = 500, message = "Adres en fazla 500 karakter olabilir")
    private String adres;
    private Boolean kvkkOnay;

    public KayitIstegi() {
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

    public String getKimlikNo() { return kimlikNo; }
    public void setKimlikNo(String kimlikNo) { this.kimlikNo = kimlikNo; }

    public String getTelefon() { return telefon; }
    public void setTelefon(String telefon) { this.telefon = telefon; }

    public String getEposta() { return eposta; }
    public void setEposta(String eposta) { this.eposta = eposta; }

    public String getDogumTarihi() { return dogumTarihi; }
    public void setDogumTarihi(String dogumTarihi) { this.dogumTarihi = dogumTarihi; }

    public String getAdres() { return adres; }
    public void setAdres(String adres) { this.adres = adres; }

    public Boolean getKvkkOnay() { return kvkkOnay; }
    public void setKvkkOnay(Boolean kvkkOnay) { this.kvkkOnay = kvkkOnay; }
}