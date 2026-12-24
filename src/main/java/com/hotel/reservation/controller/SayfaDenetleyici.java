package com.hotel.reservation.controller;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

@Controller
public class SayfaDenetleyici {

    @GetMapping("/musteri")
    public String musteriSayfasi() {
        return "forward:/index.html";
    }

    @GetMapping("/admin")
    public String adminSayfasi() {
        return "forward:/admin.html";
    }

    @GetMapping("/resepsiyon")
    public String resepsiyonSayfasi() {
        return "forward:/resepsiyon.html";
    }

    @GetMapping("/odalar/{id}")
    public String odaDetaySayfasi(@PathVariable Long id) {
        return "forward:/oda-detay.html";
    }
}
