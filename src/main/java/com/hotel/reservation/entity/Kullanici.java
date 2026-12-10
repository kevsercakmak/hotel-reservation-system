package com.hotel.reservation.entity;

import jakarta.persistence.*;

@Entity
@Table(name = "kullanici")
public class Kullanici {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "kullanici_adi", nullable = false, unique = true, length = 50)
    private String kullaniciAdi;

    @Column(name = "sifre_hash", nullable = false, length = 255)
    private String sifre;

    @Column(name = "rol", nullable = false, length = 20)
    private String rol; // 'misafir', 'resepsiyon', 'yonetici'

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "misafir_id")
    private Misafir misafir;

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "personel_id")
    private Personel personel;

    public Kullanici() {
    }

    public Kullanici(Long id, String kullaniciAdi, String sifre, String rol, Misafir misafir, Personel personel) {
        this.id = id;
        this.kullaniciAdi = kullaniciAdi;
        this.sifre = sifre;
        this.rol = rol;
        this.misafir = misafir;
        this.personel = personel;
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public String getKullaniciAdi() { return kullaniciAdi; }
    public void setKullaniciAdi(String kullaniciAdi) { this.kullaniciAdi = kullaniciAdi; }

    public String getSifre() { return sifre; }
    public void setSifre(String sifre) { this.sifre = sifre; }

    public String getRol() { return rol; }
    public void setRol(String rol) { this.rol = rol; }

    public Misafir getMisafir() { return misafir; }
    public void setMisafir(Misafir misafir) { this.misafir = misafir; }

    public Personel getPersonel() { return personel; }
    public void setPersonel(Personel personel) { this.personel = personel; }
}