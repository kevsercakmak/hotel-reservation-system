package com.hotel.reservation.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public class OdaEkleGuncelleIstegi {

    @NotBlank(message = "Oda numarası zorunludur")
    private String odaNumarasi;

    @NotNull(message = "Kat bilgisi zorunludur")
    private Integer kat;

    @NotNull(message = "Oda tipi ID zorunludur")
    private Long odaTipiId;

    private String durum; // 'bos', 'dolu', 'temizlikte', 'bakimda'
    private String manzara;

    public OdaEkleGuncelleIstegi() {
    }

    public String getOdaNumarasi() { return odaNumarasi; }
    public void setOdaNumarasi(String odaNumarasi) { this.odaNumarasi = odaNumarasi; }

    public Integer getKat() { return kat; }
    public void setKat(Integer kat) { this.kat = kat; }

    public Long getOdaTipiId() { return odaTipiId; }
    public void setOdaTipiId(Long odaTipiId) { this.odaTipiId = odaTipiId; }

    public String getDurum() { return durum; }
    public void setDurum(String durum) { this.durum = durum; }

    public String getManzara() { return manzara; }
    public void setManzara(String manzara) { this.manzara = manzara; }
}