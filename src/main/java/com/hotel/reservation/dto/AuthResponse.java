package com.hotel.reservation.dto;

public class AuthResponse {

    private String token;
    private String kullaniciAdi;
    private String rol;

    public AuthResponse() {
    }

    public AuthResponse(String token, String kullaniciAdi, String rol) {
        this.token = token;
        this.kullaniciAdi = kullaniciAdi;
        this.rol = rol;
    }

    public String getToken() { return token; }
    public void setToken(String token) { this.token = token; }

    public String getKullaniciAdi() { return kullaniciAdi; }
    public void setKullaniciAdi(String kullaniciAdi) { this.kullaniciAdi = kullaniciAdi; }

    public String getRol() { return rol; }
    public void setRol(String rol) { this.rol = rol; }
}