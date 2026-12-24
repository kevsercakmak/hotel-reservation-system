package com.hotel.reservation.exception;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.NoSuchElementException;

@RestControllerAdvice
public class GenelHataYakalayici {

    private static final Logger log = LoggerFactory.getLogger(GenelHataYakalayici.class);

    @ExceptionHandler(BadCredentialsException.class)
    public ResponseEntity<Object> handleBadCredentials(BadCredentialsException ex) {
        String mesaj = ex.getMessage() != null ? ex.getMessage() : "Kullanıcı adı veya şifre hatalı.";
        return buildResponse(HttpStatus.UNAUTHORIZED, mesaj);
    }

    @ExceptionHandler(CokFazlaIstekHatasi.class)
    public ResponseEntity<Object> handleTooManyRequests(CokFazlaIstekHatasi ex) {
        String mesaj = ex.getMessage() != null ? ex.getMessage() : "Çok fazla istek gönderildi. Lütfen bekleyin.";
        return buildResponse(HttpStatus.TOO_MANY_REQUESTS, mesaj);
    }

    @ExceptionHandler(NoSuchElementException.class)
    public ResponseEntity<Object> handleNotFound(NoSuchElementException ex) {
        String mesaj = ex.getMessage() != null ? ex.getMessage() : "Aranan kayıt bulunamadı.";
        return buildResponse(HttpStatus.NOT_FOUND, mesaj);
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<Object> handleMaxUpload(MaxUploadSizeExceededException ex) {
        return buildResponse(HttpStatus.CONTENT_TOO_LARGE, "Yüklenen dosya boyutu izin verilen sınırı (10 MB) aşıyor.");
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<Object> handleAccessDenied(AccessDeniedException ex) {
        String mesaj = ex.getMessage() != null ? ex.getMessage() : "Bu işlem için yetkiniz bulunmuyor.";
        return buildResponse(HttpStatus.FORBIDDEN, mesaj);
    }

    @ExceptionHandler(IllegalStateException.class)
    public ResponseEntity<Object> handleIllegalState(IllegalStateException ex) {
        String mesaj = ex.getMessage() != null ? ex.getMessage() : "İşlem mevcut durumda gerçekleştirilemiyor.";
        return buildResponse(HttpStatus.CONFLICT, mesaj);
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<Object> handleIllegalArgument(IllegalArgumentException ex) {
        String mesaj = ex.getMessage() != null ? ex.getMessage() : "Geçersiz istek parametresi.";
        return buildResponse(HttpStatus.BAD_REQUEST, mesaj);
    }

    @ExceptionHandler({DataIntegrityViolationException.class, DataAccessException.class})
    public ResponseEntity<Object> handleDataAccess(DataAccessException ex) {
        SQLException sqlEx = findSqlException(ex);
        if (sqlEx != null) {
            return handleSqlException(sqlEx);
        }
        String raw = extractRootMessage(ex);
        if (raw != null && raw.contains("ERROR:")) {
            String cleaned = cleanPostgresError(raw);
            HttpStatus status = isConflictMessage(cleaned) ? HttpStatus.CONFLICT : HttpStatus.BAD_REQUEST;
            return buildResponse(status, cleaned);
        }
        return buildResponse(HttpStatus.CONFLICT, "Veritabanı bütünlük hatası: İşlem kısıtlara takıldı.");
    }

    @ExceptionHandler(RuntimeException.class)
    public ResponseEntity<Object> handleRuntimeException(RuntimeException ex) {
        SQLException sqlEx = findSqlException(ex);
        if (sqlEx != null) {
            return handleSqlException(sqlEx);
        }

        String mesaj = ex.getMessage() != null ? ex.getMessage() : "İşlem sırasında bir hata oluştu.";
        String rootMsg = extractRootMessage(ex);
        if (rootMsg != null && rootMsg.contains("ERROR:")) {
            mesaj = cleanPostgresError(rootMsg);
            HttpStatus status = isConflictMessage(mesaj) ? HttpStatus.CONFLICT : HttpStatus.BAD_REQUEST;
            return buildResponse(status, mesaj);
        }

        return buildResponse(HttpStatus.BAD_REQUEST, mesaj);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<Object> handleValidation(MethodArgumentNotValidException ex) {
        String mesaj = ex.getBindingResult().getFieldErrors().stream()
                .findFirst()
                .map(err -> err.getField() + ": " + err.getDefaultMessage())
                .orElse("Geçersiz istek parametreleri.");
        return buildResponse(HttpStatus.BAD_REQUEST, mesaj);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<Object> handleGeneric(Exception ex) {
        SQLException sqlEx = findSqlException(ex);
        if (sqlEx != null) {
            return handleSqlException(sqlEx);
        }
        log.error("Beklenmeyen sunucu hatası", ex);
        return buildResponse(HttpStatus.INTERNAL_SERVER_ERROR, "İşlem sırasında beklenmeyen bir sunucu hatası oluştu.");
    }

    private ResponseEntity<Object> handleSqlException(SQLException sqlEx) {
        String state = sqlEx.getSQLState() != null ? sqlEx.getSQLState() : "";
        String raw = sqlEx.getMessage() != null ? sqlEx.getMessage() : "";
        String cleaned = cleanPostgresError(raw);

        // PostgreSQL trigger RAISE EXCEPTION (P0001)
        if ("P0001".equals(state)) {
            HttpStatus status = isConflictMessage(cleaned) ? HttpStatus.CONFLICT : HttpStatus.BAD_REQUEST;
            return buildResponse(status, cleaned);
        }
        // EXCLUSION constraint violation (23P01 - örn. eşzamanlı çifte rezervasyon)
        if ("23P01".equals(state)) {
            return buildResponse(HttpStatus.CONFLICT,
                    "Seçilen tarihler arasında bu oda zaten rezerve edilmiştir (eşzamanlı çakışma engellendi).");
        }
        // UNIQUE constraint violation (23505)
        if ("23505".equals(state) || raw.contains("already exists")) {
            return buildResponse(HttpStatus.CONFLICT, "Bu kayıt veritabanında zaten mevcut (benzersiz alan çakışması).");
        }
        // FOREIGN KEY / ON DELETE RESTRICT violation (23503)
        if ("23503".equals(state)) {
            if (raw.toLowerCase().contains("delete") || raw.toLowerCase().contains("still referenced")) {
                return buildResponse(HttpStatus.CONFLICT,
                        "Bu kayıt ilişkili veriler (ödeme, konaklama veya rezervasyon) bulunduğu için silinemez.");
            }
            return buildResponse(HttpStatus.BAD_REQUEST, "İlişkili kayıt bulunamadı (geçersiz referans).");
        }
        // CHECK constraint violation (23514)
        if ("23514".equals(state)) {
            if (raw.contains("chk_rezervasyon_tarih")) {
                return buildResponse(HttpStatus.BAD_REQUEST, "Çıkış tarihi giriş tarihinden sonra olmalıdır.");
            }
            if (raw.contains("chk_sezon_tarih")) {
                return buildResponse(HttpStatus.BAD_REQUEST, "Sezon bitiş tarihi başlangıç tarihinden önce olamaz.");
            }
            if (raw.contains("fiyat") || raw.contains("tutar")) {
                return buildResponse(HttpStatus.BAD_REQUEST, "Fiyat veya tutar 0'dan büyük olmalıdır.");
            }
            return buildResponse(HttpStatus.BAD_REQUEST, "Veri kuralı (CHECK) ihlali: " + cleaned);
        }
        // NOT NULL violation (23502)
        if ("23502".equals(state)) {
            return buildResponse(HttpStatus.BAD_REQUEST, "Zorunlu bir alan boş bırakılamaz.");
        }

        HttpStatus status = isConflictMessage(cleaned) ? HttpStatus.CONFLICT : HttpStatus.BAD_REQUEST;
        return buildResponse(status, cleaned.isBlank() ? "Veritabanı işlemi gerçekleştirilemedi." : cleaned);
    }

    private SQLException findSqlException(Throwable ex) {
        Throwable cur = ex;
        while (cur != null) {
            if (cur instanceof SQLException sqlEx) {
                return sqlEx;
            }
            cur = cur.getCause();
        }
        return null;
    }

    private String extractRootMessage(Throwable ex) {
        Throwable root = ex;
        while (root.getCause() != null) {
            root = root.getCause();
        }
        return root.getMessage();
    }

    private String cleanPostgresError(String raw) {
        if (raw == null) return "";
        String msg = raw;
        int errIdx = msg.indexOf("ERROR:");
        if (errIdx >= 0) {
            msg = msg.substring(errIdx + 6);
        }
        int whereIdx = msg.indexOf("Where:");
        if (whereIdx > 0) {
            msg = msg.substring(0, whereIdx);
        }
        int nlIdx = msg.indexOf('\n');
        if (nlIdx > 0) {
            msg = msg.substring(0, nlIdx);
        }
        return msg.trim();
    }

    private boolean isConflictMessage(String msg) {
        if (msg == null) return false;
        String lower = msg.toLowerCase();
        return lower.contains("çakış") || lower.contains("cakis")
                || lower.contains("rezerve") || lower.contains("zaten")
                || lower.contains("mevcut") || lower.contains("silinemez");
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
