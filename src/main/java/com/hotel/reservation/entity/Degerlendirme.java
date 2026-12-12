package com.hotel.reservation.entity;

import jakarta.persistence.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "degerlendirmeler")
public class Degerlendirme {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "kullanici_adi", nullable = false)
    private String kullaniciAdi;

    @Column(name = "oda_numarasi")
    private String odaNumarasi;

    @Column(nullable = false)
    private Integer puan;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String yorum;

    @Column(name = "tarih")
    private LocalDateTime tarih = LocalDateTime.now();

    public Degerlendirme() {}

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public String getKullaniciAdi() { return kullaniciAdi; }
    public void setKullaniciAdi(String kullaniciAdi) { this.kullaniciAdi = kullaniciAdi; }

    public String getOdaNumarasi() { return odaNumarasi; }
    public void setOdaNumarasi(String odaNumarasi) { this.odaNumarasi = odaNumarasi; }

    public Integer getPuan() { return puan; }
    public void setPuan(Integer puan) { this.puan = puan; }

    public String getYorum() { return yorum; }
    public void setYorum(String yorum) { this.yorum = yorum; }

    public LocalDateTime getTarih() { return tarih; }
    public void setTarih(LocalDateTime tarih) { this.tarih = tarih; }
}
