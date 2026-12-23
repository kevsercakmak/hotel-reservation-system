package com.hotel.reservation.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;
import java.io.*;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import java.util.Map;

@Service
public class EmailBildirimService {

    private static final Logger log = LoggerFactory.getLogger(EmailBildirimService.class);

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

    public EmailBildirimService(JdbcTemplate jdbcTemplate) {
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
                       m.ad || ' ' || m.soyad AS misafir_ad, m.eposta, m.telefon, COALESCE(m.adres, '') AS adres,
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
                log.info("E-posta SMTP üzerinden gönderildi -> {} | {}", alici, konu);
            } catch (Exception ex) {
                durum = "HATA";
                hata = ex.getMessage();
                log.warn("SMTP e-posta gönderilemedi ({}): {}", alici, ex.getMessage());
            }
        } else {
            log.info("[E-POSTA BİLDİRİMİ KAYDEDİLDİ] Alıcı: {} | Konu: {}", alici, konu);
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
        String gonderen = (fromAddress != null && !fromAddress.isBlank()) ? fromAddress : smtpUsername;
        try (Socket plain = new Socket(smtpHost, smtpPort)) {
            plain.setSoTimeout(10000);
            BufferedReader in = new BufferedReader(new InputStreamReader(plain.getInputStream(), StandardCharsets.UTF_8));
            BufferedWriter out = new BufferedWriter(new OutputStreamWriter(plain.getOutputStream(), StandardCharsets.UTF_8));

            bekleKod(in, "220");
            yazVeBekle(out, in, "EHLO grandaurelia.local", "250");
            yazVeBekle(out, in, "STARTTLS", "220");

            SSLSocketFactory sslFactory = (SSLSocketFactory) SSLSocketFactory.getDefault();
            try (SSLSocket tls = (SSLSocket) sslFactory.createSocket(plain, smtpHost, smtpPort, true)) {
                tls.startHandshake();
                BufferedReader tlsIn = new BufferedReader(new InputStreamReader(tls.getInputStream(), StandardCharsets.UTF_8));
                BufferedWriter tlsOut = new BufferedWriter(new OutputStreamWriter(tls.getOutputStream(), StandardCharsets.UTF_8));

                yazVeBekle(tlsOut, tlsIn, "EHLO grandaurelia.local", "250");
                yazVeBekle(tlsOut, tlsIn, "AUTH LOGIN", "334");
                yazVeBekle(tlsOut, tlsIn, Base64.getEncoder().encodeToString(smtpUsername.getBytes(StandardCharsets.UTF_8)), "334");
                yazVeBekle(tlsOut, tlsIn, Base64.getEncoder().encodeToString(smtpPassword.getBytes(StandardCharsets.UTF_8)), "235");

                yazVeBekle(tlsOut, tlsIn, "MAIL FROM:<" + gonderen + ">", "250");
                yazVeBekle(tlsOut, tlsIn, "RCPT TO:<" + alici + ">", "250");
                yazVeBekle(tlsOut, tlsIn, "DATA", "354");

                String encodedSubject = "=?UTF-8?B?" + Base64.getEncoder().encodeToString(konu.getBytes(StandardCharsets.UTF_8)) + "?=";
                String body = "From: Grand Aurelia Hotel <" + gonderen + ">\r\n" +
                        "To: <" + alici + ">\r\n" +
                        "Subject: " + encodedSubject + "\r\n" +
                        "MIME-Version: 1.0\r\n" +
                        "Content-Type: text/plain; charset=UTF-8\r\n\r\n" +
                        icerik.replace("\n", "\r\n") + "\r\n.\r\n";
                tlsOut.write(body);
                tlsOut.flush();
                bekleKod(tlsIn, "250");

                yazVeBekle(tlsOut, tlsIn, "QUIT", "221");
            }
        }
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
