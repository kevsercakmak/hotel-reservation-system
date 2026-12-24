package com.hotel.reservation.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import javax.net.ssl.SSLParameters;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;
import java.io.*;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import java.util.Map;

@Service
public class EpostaBildirimServisi {

    private static final Logger log = LoggerFactory.getLogger(EpostaBildirimServisi.class);

    private final JdbcTemplate jdbcTemplate;

    @Value("${app.mail.enabled:false}")
    private boolean mailEnabled;

    @Value("${app.mail.host:smtp.gmail.com}")
    private String smtpHost;

    @Value("${app.mail.port:587}")
    private int smtpPort;

    @Value("${app.mail.username:}")
    private String smtpUsername;

    @Value("${app.mail.password:}")
    private String smtpPassword;

    @Value("${app.mail.from:noreply@grandaurelia.com}")
    private String fromAddress;

    public EpostaBildirimServisi(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public void rezervasyonBildirimiGonder(Long rezervasyonId, String olayBasligi, String ekBilgi) {
        if (rezervasyonId == null || jdbcTemplate == null) {
            return;
        }
        try {
            List<Map<String, Object>> rows = jdbcTemplate.queryForList("""
                SELECT r.id, r.giris_tarihi, r.cikis_tarihi, r.kisi_sayisi,
                       COALESCE(r.toplam_tutar, 0) AS toplam_tutar, r.durum,
                       TRIM(m.ad || ' ' || COALESCE(m.soyad, '')) AS misafir_ad, m.eposta, m.telefon, COALESCE(m.adres, '') AS adres,
                       o.oda_numarasi, ot.tip_adi
                FROM rezervasyon r
                JOIN misafir m ON m.id = r.misafir_id
                JOIN oda o ON o.id = r.oda_id
                JOIN odatipi ot ON ot.id = o.oda_tipi_id
                WHERE r.id = ?
            """, rezervasyonId);

            if (rows.isEmpty()) {
                return;
            }
            Map<String, Object> r = rows.get(0);
            String alici = r.get("eposta") != null ? r.get("eposta").toString().trim() : "";
            if (alici.isBlank()) {
                return;
            }

            String konu = "Grand Aurelia Hotel | " + olayBasligi + " (Rezervasyon #" + r.get("id") + ")";
            String icerik = "Sayın " + r.get("misafir_ad") + ",\n\n" +
                    olayBasligi + " işleminiz hakkında bilgilendirme:\n" +
                    "- Rezervasyon No: #" + r.get("id") + "\n" +
                    "- Oda: Oda " + r.get("oda_numarasi") + " (" + r.get("tip_adi") + ")\n" +
                    "- Giriş Tarihi: " + r.get("giris_tarihi") + "\n" +
                    "- Çıkış Tarihi: " + r.get("cikis_tarihi") + "\n" +
                    "- Kişi Sayısı: " + r.get("kisi_sayisi") + "\n" +
                    "- Toplam Tutar: " + r.get("toplam_tutar") + " TL\n" +
                    "- Güncel Durum: " + r.get("durum") + "\n" +
                    "- İletişim Tel: " + r.get("telefon") + "\n" +
                    (r.get("adres") != null && !r.get("adres").toString().isBlank() ? "- Adres: " + r.get("adres") + "\n" : "") +
                    (ekBilgi != null && !ekBilgi.isBlank() ? "\nNot: " + ekBilgi + "\n" : "") +
                    "\nİyi günler dileriz,\nGrand Aurelia Hotel";

            epostaGonderVeKaydet(alici, konu, icerik);
        } catch (Exception ex) {
            log.warn("Rezervasyon #{} için e-posta bildirimi hazırlanamadı: {}", rezervasyonId, ex.getMessage());
        }
    }

    public void epostaGonderVeKaydet(String alici, String konu, String icerik) {
        String durum = "KAYDEDILDI";
        String hata = null;

        if (mailEnabled && smtpUsername != null && !smtpUsername.isBlank() && smtpPassword != null && !smtpPassword.isBlank()) {
            try {
                smtpIleGonder(alici, konu, icerik);
                durum = "GONDERILDI";
                log.info("E-posta SMTP üzerinden gönderildi -> {} | {}", maskeleEposta(alici), konu);
            } catch (Exception ex) {
                durum = "HATA";
                hata = ex.getMessage();
                log.warn("SMTP e-posta gönderilemedi ({}): {}", maskeleEposta(alici), ex.getMessage());
            }
        } else {
            log.info("[E-POSTA BİLDİRİMİ KAYDEDİLDİ] Alıcı: {} | Konu: {}", maskeleEposta(alici), konu);
        }

        try {
            if (jdbcTemplate != null) {
                jdbcTemplate.update("""
                    INSERT INTO eposta_bildirimleri (alici_eposta, konu, icerik, durum, hata_mesaji)
                    VALUES (?, ?, ?, ?, ?)
                """, alici, konu, icerik, durum, hata);
            }
        } catch (Exception ex) {
            log.debug("E-posta kaydı veritabanına yazılamadı: {}", ex.getMessage());
        }
    }

    private void smtpIleGonder(String alici, String konu, String icerik) throws IOException {
        String temizAlici = temizleSmtpHeader(alici);
        String gonderenAdayi = (fromAddress != null && !fromAddress.isBlank()
                && !"noreply@grandaurelia.com".equalsIgnoreCase(fromAddress.trim()))
                ? fromAddress
                : smtpUsername;
        String gonderen = temizleSmtpHeader(gonderenAdayi);
        String temizSifre = smtpPassword != null ? smtpPassword.replace(" ", "").trim() : "";
        String temizKonu = temizleSmtpHeader(konu);
        if (!temizAlici.matches("^[^\\s@<>]+@[^\\s@<>]+\\.[^\\s@<>]{2,}$")) {
            throw new IOException("Geçersiz alıcı e-posta adresi.");
        }
        try (Socket plain = new Socket(smtpHost, smtpPort)) {
            plain.setSoTimeout(10000);
            BufferedReader in = new BufferedReader(new InputStreamReader(plain.getInputStream(), StandardCharsets.UTF_8));
            BufferedWriter out = new BufferedWriter(new OutputStreamWriter(plain.getOutputStream(), StandardCharsets.UTF_8));

            bekleKod(in, "220");
            yazVeBekle(out, in, "EHLO grandaurelia.local", "250");
            yazVeBekle(out, in, "STARTTLS", "220");

            SSLSocketFactory sslFactory = (SSLSocketFactory) SSLSocketFactory.getDefault();
            try (SSLSocket tls = (SSLSocket) sslFactory.createSocket(plain, smtpHost, smtpPort, true)) {
                SSLParameters sslParams = tls.getSSLParameters();
                sslParams.setEndpointIdentificationAlgorithm("HTTPS");
                tls.setSSLParameters(sslParams);
                tls.startHandshake();
                BufferedReader tlsIn = new BufferedReader(new InputStreamReader(tls.getInputStream(), StandardCharsets.UTF_8));
                BufferedWriter tlsOut = new BufferedWriter(new OutputStreamWriter(tls.getOutputStream(), StandardCharsets.UTF_8));

                yazVeBekle(tlsOut, tlsIn, "EHLO grandaurelia.local", "250");
                yazVeBekle(tlsOut, tlsIn, "AUTH LOGIN", "334");
                yazVeBekle(tlsOut, tlsIn, Base64.getEncoder().encodeToString(smtpUsername.getBytes(StandardCharsets.UTF_8)), "334");
                yazVeBekle(tlsOut, tlsIn, Base64.getEncoder().encodeToString(temizSifre.getBytes(StandardCharsets.UTF_8)), "235");

                yazVeBekle(tlsOut, tlsIn, "MAIL FROM:<" + gonderen + ">", "250");
                yazVeBekle(tlsOut, tlsIn, "RCPT TO:<" + temizAlici + ">", "250");
                yazVeBekle(tlsOut, tlsIn, "DATA", "354");

                String encodedSubject = "=?UTF-8?B?" + Base64.getEncoder().encodeToString(temizKonu.getBytes(StandardCharsets.UTF_8)) + "?=";
                String normalizedBody = (icerik != null ? icerik : "")
                        .replace("\r\n", "\n")
                        .replace("\r", "\n")
                        .replace("\n", "\r\n");
                // RFC 5321 dot-stuffing
                if (normalizedBody.startsWith(".")) {
                    normalizedBody = "." + normalizedBody;
                }
                normalizedBody = normalizedBody.replace("\r\n.", "\r\n..");
                String body = "From: Grand Aurelia Hotel <" + gonderen + ">\r\n" +
                        "To: <" + temizAlici + ">\r\n" +
                        "Subject: " + encodedSubject + "\r\n" +
                        "MIME-Version: 1.0\r\n" +
                        "Content-Type: text/plain; charset=UTF-8\r\n\r\n" +
                        normalizedBody + "\r\n.\r\n";
                tlsOut.write(body);
                tlsOut.flush();
                bekleKod(tlsIn, "250");

                yazVeBekle(tlsOut, tlsIn, "QUIT", "221");
            }
        }
    }

    private String temizleSmtpHeader(String val) {
        if (val == null) return "";
        return val.replace("\r", "").replace("\n", "").trim();
    }

    private String maskeleEposta(String eposta) {
        if (eposta == null || !eposta.contains("@")) return "***";
        int idx = eposta.indexOf('@');
        if (idx <= 1) return "*" + eposta.substring(idx);
        return eposta.charAt(0) + "***" + eposta.substring(idx);
    }

    private void yazVeBekle(BufferedWriter out, BufferedReader in, String komut, String beklenenKod) throws IOException {
        out.write(komut + "\r\n");
        out.flush();
        bekleKod(in, beklenenKod);
    }

    private void bekleKod(BufferedReader in, String beklenenKod) throws IOException {
        String line;
        while ((line = in.readLine()) != null) {
            if (line.length() >= 4 && line.charAt(3) == ' ') {
                if (!line.startsWith(beklenenKod)) {
                    throw new IOException("SMTP hatası: " + line);
                }
                return;
            }
        }
        throw new IOException("SMTP bağlantısı beklenmedik şekilde kapandı.");
    }
}
