package com.hotel.reservation.service;

import com.hotel.reservation.dto.KimlikYaniti;
import com.hotel.reservation.dto.GirisIstegi;
import com.hotel.reservation.dto.KayitIstegi;
import com.hotel.reservation.entity.Kullanici;
import com.hotel.reservation.entity.Misafir;
import com.hotel.reservation.entity.Personel;
import com.hotel.reservation.repository.KullaniciDeposu;
import com.hotel.reservation.repository.MisafirDeposu;
import com.hotel.reservation.repository.PersonelDeposu;
import com.hotel.reservation.security.JwtYardimcisi;
import com.hotel.reservation.security.KisiselVeriMaskeleme;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Locale;
import java.util.regex.Pattern;

@Service
public class KimlikServisi {

    private static final Pattern USERNAME_PATTERN = Pattern.compile("^[a-zA-Z0-9._-]{3,50}$");
    private static final Pattern EMAIL_PATTERN = Pattern.compile("^[^\\s@\\r\\n]+@[^\\s@\\r\\n]+\\.[^\\s@\\r\\n]{2,}$");

    private final KullaniciDeposu kullaniciRepository;
    private final MisafirDeposu misafirRepository;
    private final PersonelDeposu personelRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtYardimcisi jwtUtil;

    public KimlikServisi(KullaniciDeposu kullaniciRepository,
                       MisafirDeposu misafirRepository,
                       PersonelDeposu personelRepository,
                       PasswordEncoder passwordEncoder,
                       JwtYardimcisi jwtUtil) {
        this.kullaniciRepository = kullaniciRepository;
        this.misafirRepository = misafirRepository;
        this.personelRepository = personelRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtUtil = jwtUtil;
    }

    @Transactional
    public KimlikYaniti kayitOl(KayitIstegi request) {
        return kullaniciOlusturInternal(request, false);
    }

    @Transactional
    public KimlikYaniti yetkiliKullaniciOlustur(KayitIstegi request) {
        return kullaniciOlusturInternal(request, true);
    }

    private KimlikYaniti kullaniciOlusturInternal(KayitIstegi request, boolean yetkiliRollereIzinVer) {
        String kullaniciAdi = request.getKullaniciAdi() != null ? request.getKullaniciAdi().trim() : "";
        if (!USERNAME_PATTERN.matcher(kullaniciAdi).matches()) {
            throw new IllegalArgumentException("Kullanıcı adı 3-50 karakter uzunluğunda olmalı ve yalnızca harf, rakam, '.', '_' veya '-' içermelidir.");
        }
        String sifre = request.getSifre();
        if (sifre == null || sifre.length() < 4 || sifre.length() > 72) {
            throw new IllegalArgumentException("Şifre en az 4, en fazla 72 karakter olmalıdır.");
        }
        if (kullaniciRepository.existsByKullaniciAdi(kullaniciAdi)) {
            throw new IllegalStateException("Bu kullanıcı adı zaten alınmış.");
        }

        String rol = request.getRol() != null ? request.getRol().toLowerCase(Locale.ENGLISH).trim() : "misafir";
        if (!yetkiliRollereIzinVer && !"misafir".equals(rol)) {
            throw new AccessDeniedException(
                    "Genel kayıt ekranından yalnızca misafir hesabı oluşturulabilir.");
        }
        if (!yetkiliRollereIzinVer && request.getMisafirId() != null) {
            throw new AccessDeniedException(
                    "Genel kayıt ekranından mevcut bir misafir kaydına doğrudan bağlanılamaz.");
        }

        Kullanici kullanici = new Kullanici();
        kullanici.setKullaniciAdi(kullaniciAdi);
        kullanici.setSifre(passwordEncoder.encode(sifre));
        kullanici.setRol(rol);

        if ("misafir".equals(rol)) {
            Misafir misafir;
            if (yetkiliRollereIzinVer && request.getMisafirId() != null) {
                misafir = misafirRepository.findById(request.getMisafirId())
                        .orElseThrow(() -> new IllegalArgumentException("Seçilen misafir bulunamadı: #" + request.getMisafirId()));
                if (kullaniciRepository.existsByMisafirId(request.getMisafirId())) {
                    throw new IllegalStateException("Bu misafir için zaten bir giriş hesabı mevcut.");
                }
            } else {
                String ad = request.getAd() != null ? request.getAd().trim() : "";
                String soyad = request.getSoyad() != null ? request.getSoyad().trim() : "";
                String kimlikNo = request.getKimlikNo() != null ? request.getKimlikNo().trim() : "";
                String telefon = request.getTelefon() != null ? request.getTelefon().trim() : "";
                String eposta = request.getEposta() != null ? request.getEposta().trim() : "";
                String adres = request.getAdres() != null ? request.getAdres().trim() : "";

                if (ad.isBlank() || soyad.isBlank()) {
                    throw new IllegalArgumentException("Ad ve soyad alanları zorunludur.");
                }
                if (!yetkiliRollereIzinVer && !Boolean.TRUE.equals(request.getKvkkOnay())) {
                    throw new IllegalArgumentException("Kayıt olabilmek için KVKK Aydınlatma Metni'ni onaylamanız zorunludur.");
                }
                if (!KisiselVeriMaskeleme.tcKimlikGecerliMi(kimlikNo)) {
                    throw new IllegalArgumentException("T.C. Kimlik No 11 haneli rakamlardan oluşmalıdır.");
                }
                if (telefon.length() < 10) {
                    throw new IllegalArgumentException("Geçerli bir telefon numarası girin.");
                }
                if (!EMAIL_PATTERN.matcher(eposta).matches()) {
                    throw new IllegalArgumentException("Geçerli bir e-posta adresi girin.");
                }
                if (misafirRepository.existsByKimlikNo(kimlikNo)) {
                    throw new IllegalStateException("Bu TC Kimlik No ile kayıtlı bir misafir zaten mevcut.");
                }
                if (misafirRepository.existsByEposta(eposta)) {
                    throw new IllegalStateException("Bu e-posta adresi ile kayıtlı bir misafir zaten mevcut.");
                }

                LocalDate dogumTarihi = LocalDate.of(1998, 1, 1);
                if (request.getDogumTarihi() != null && !request.getDogumTarihi().isBlank()) {
                    dogumTarihi = LocalDate.parse(request.getDogumTarihi().trim());
                    if (!dogumTarihi.isBefore(LocalDate.now())) {
                        throw new IllegalArgumentException("Doğum tarihi bugünden önce olmalıdır.");
                    }
                }

                misafir = new Misafir();
                misafir.setAd(ad);
                misafir.setSoyad(soyad);
                misafir.setKimlikNo(kimlikNo);
                misafir.setTelefon(telefon);
                misafir.setEposta(eposta);
                misafir.setDogumTarihi(dogumTarihi);
                misafir.setAdres(adres);
                if (Boolean.TRUE.equals(request.getKvkkOnay())) {
                    misafir.setKvkkOnay(Boolean.TRUE);
                    misafir.setKvkkOnayTarihi(LocalDateTime.now());
                    misafir.setKvkkVersiyon("v1.0");
                }
                misafir = misafirRepository.save(misafir);
            }
            kullanici.setMisafir(misafir);
        } else if ("yonetici".equals(rol) || "resepsiyon".equals(rol)) {
            Personel personel;
            if (request.getPersonelId() != null) {
                personel = personelRepository.findById(request.getPersonelId())
                        .orElseThrow(() -> new IllegalArgumentException("Seçilen personel bulunamadı: #" + request.getPersonelId()));
                if (kullaniciRepository.existsByPersonelId(request.getPersonelId())) {
                    throw new IllegalStateException("Bu personel için zaten bir giriş hesabı mevcut.");
                }
            } else {
                String personelAd = (request.getAd() != null && !request.getAd().isBlank())
                        ? request.getAd().trim()
                        : kullaniciAdi;
                String personelSoyad = (request.getSoyad() != null && !request.getSoyad().isBlank())
                        ? request.getSoyad().trim()
                        : ("resepsiyon".equals(rol) ? "Resepsiyon" : "Yönetici");
                personel = new Personel();
                personel.setAd(personelAd);
                personel.setSoyad(personelSoyad);
                personel.setGorev(rol);
                personel.setIseGirisTarihi(LocalDate.now());
                personel = personelRepository.save(personel);
            }
            kullanici.setPersonel(personel);
        } else {
            throw new IllegalArgumentException("Geçersiz rol: misafir, resepsiyon veya yonetici seçilmelidir.");
        }

        kullaniciRepository.save(kullanici);

        String token = jwtUtil.tokenUret(kullanici.getKullaniciAdi(), kullanici.getRol());
        Long mId = kullanici.getMisafir() != null ? kullanici.getMisafir().getId() : null;
        Long pId = kullanici.getPersonel() != null ? kullanici.getPersonel().getId() : null;
        return new KimlikYaniti(token, kullanici.getKullaniciAdi(), kullanici.getRol(), mId, pId);
    }

    @Transactional(readOnly = true)
    public KimlikYaniti girisYap(GirisIstegi request) {
        String kullaniciAdi = request.getKullaniciAdi() != null ? request.getKullaniciAdi().trim() : "";
        Kullanici kullanici = kullaniciRepository.findByKullaniciAdi(kullaniciAdi)
                .orElseThrow(() -> new BadCredentialsException("Kullanıcı adı veya şifre hatalı."));

        if (!passwordEncoder.matches(request.getSifre(), kullanici.getSifre())) {
            throw new BadCredentialsException("Kullanıcı adı veya şifre hatalı.");
        }

        if (kullanici.getPersonel() != null && Boolean.FALSE.equals(kullanici.getPersonel().getAktif())) {
            throw new AccessDeniedException("Bu personel hesabı pasif durumdadır. Yönetici ile iletişime geçin.");
        }
        if (kullanici.getMisafir() != null && Boolean.TRUE.equals(kullanici.getMisafir().getAnonimlestirildi())) {
            throw new AccessDeniedException("Bu hesap KVKK talebi kapsamında anonimleştirilmiştir.");
        }

        String token = jwtUtil.tokenUret(kullanici.getKullaniciAdi(), kullanici.getRol());
        Long mId = kullanici.getMisafir() != null ? kullanici.getMisafir().getId() : null;
        Long pId = kullanici.getPersonel() != null ? kullanici.getPersonel().getId() : null;
        return new KimlikYaniti(token, kullanici.getKullaniciAdi(), kullanici.getRol(), mId, pId);
    }
}
