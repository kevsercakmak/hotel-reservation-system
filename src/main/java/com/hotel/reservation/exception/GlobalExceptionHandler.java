package com.hotel.reservation.exception;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;

@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(RuntimeException.class)
    public ResponseEntity<Object> handleRuntimeException(RuntimeException ex) {
        String mesaj = ex.getMessage() != null ? ex.getMessage() : "Islem sirasinda bir hata olustu.";

        Throwable root = ex;
        while (root.getCause() != null) {
            root = root.getCause();
        }
        if (root.getMessage() != null && root.getMessage().contains("ERROR:")) {
            String raw = root.getMessage();
            int start = raw.indexOf("ERROR:") + 6;
            int end = raw.indexOf("\n", start);
            mesaj = (end > start) ? raw.substring(start, end).trim() : raw.substring(start).trim();
        }

        return buildResponse(HttpStatus.BAD_REQUEST, mesaj);
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<Object> handleDataIntegrity(DataIntegrityViolationException ex) {
        String mesaj = "Veri butunlugu hatasi: Kayit zaten mevcut veya iliskili verilerle cakisiyor.";
        Throwable root = ex;
        while (root.getCause() != null) {
            root = root.getCause();
        }
        if (root.getMessage() != null) {
            String raw = root.getMessage();
            if (raw.contains("already exists")) {
                mesaj = "Bu kayit veritabaninda zaten mevcut (benzersiz alan cakismasi).";
            } else if (raw.contains("ERROR:")) {
                int start = raw.indexOf("ERROR:") + 6;
                int end = raw.indexOf("\n", start);
                mesaj = (end > start) ? raw.substring(start, end).trim() : raw.substring(start).trim();
            }
        }
        return buildResponse(HttpStatus.CONFLICT, mesaj);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<Object> handleValidation(MethodArgumentNotValidException ex) {
        String mesaj = ex.getBindingResult().getFieldErrors().stream()
                .findFirst()
                .map(err -> err.getField() + ": " + err.getDefaultMessage())
                .orElse("Gecersiz istek parametreleri.");
        return buildResponse(HttpStatus.BAD_REQUEST, mesaj);
    }

    private ResponseEntity<Object> buildResponse(HttpStatus status, String mesaj) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("timestamp", LocalDateTime.now().toString());
        body.put("status", status.value());
        body.put("error", status.getReasonPhrase());
        body.put("message", mesaj);
        return ResponseEntity.status(status).body(body);
    }
}
