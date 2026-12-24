package com.hotel.reservation.controller;

import com.hotel.reservation.dto.CikisIstegi;
import com.hotel.reservation.service.CikisServisi;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/checkout")
@RequiredArgsConstructor
public class CikisDenetleyici {

    private final CikisServisi checkOutService;

    @PostMapping
    public ResponseEntity<Map<String, String>> checkOut(@Valid @RequestBody CikisIstegi request) {
        String mesaj = checkOutService.checkOutYap(request);
        return ResponseEntity.ok(Map.of("mesaj", mesaj));
    }
}
