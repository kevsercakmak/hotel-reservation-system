package com.hotel.reservation.controller;

import com.hotel.reservation.dto.CheckOutRequest;
import com.hotel.reservation.service.CheckOutService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/checkout")
@RequiredArgsConstructor
@CrossOrigin(origins = "*")
public class CheckOutController {

    private final CheckOutService checkOutService;

    @PostMapping
    public ResponseEntity<Map<String, String>> checkOut(@Valid @RequestBody CheckOutRequest request) {
        String mesaj = checkOutService.checkOutYap(request);
        return ResponseEntity.ok(Map.of("mesaj", mesaj));
    }
}
