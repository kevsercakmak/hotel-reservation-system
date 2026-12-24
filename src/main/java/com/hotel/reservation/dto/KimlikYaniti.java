package com.hotel.reservation.dto;

public class KimlikYaniti {
    private String token;
    private String kullaniciAdi;
    private String rol;
    private Long misafirId;
    private Long personelId;

    public KimlikYaniti() {}

    public KimlikYaniti(String token, String kullaniciAdi, String rol) {
        this.token = token;
        this.kullaniciAdi = kullaniciAdi;
        this.rol = rol;
    }

    public KimlikYaniti(String token, String kullaniciAdi, String rol, Long misafirId, Long personelId) {
        this.token = token;
        this.kullaniciAdi = kullaniciAdi;
        this.rol = rol;
        this.misafirId = misafirId;
        this.personelId = personelId;
    }

    public String getToken() { return token; }
    public void setToken(String token) { this.token = token; }

    public String getKullaniciAdi() { return kullaniciAdi; }
    public void setKullaniciAdi(String kullaniciAdi) { this.kullaniciAdi = kullaniciAdi; }

    public String getRol() { return rol; }
    public void setRol(String rol) { this.rol = rol; }

    public Long getMisafirId() { return misafirId; }
    public void setMisafirId(Long misafirId) { this.misafirId = misafirId; }

    public Long getPersonelId() { return personelId; }
    public void setPersonelId(Long personelId) { this.personelId = personelId; }
}
