package com.hotel.reservation.config;

import com.hotel.reservation.entity.Kullanici;
import com.hotel.reservation.entity.Personel;
import com.hotel.reservation.repository.KullaniciDeposu;
import com.hotel.reservation.repository.PersonelDeposu;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;

@Component
public class VarsayilanVeriYukleyici implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(VarsayilanVeriYukleyici.class);

    private final KullaniciDeposu kullaniciRepository;
    private final PersonelDeposu personelRepository;
    private final PasswordEncoder passwordEncoder;
    private final JdbcTemplate jdbcTemplate;

    @Value("${app.seed.admin-username:admin}")
    private String adminUsername;

    @Value("${app.seed.admin-password:}")
    private String adminPassword;

    public VarsayilanVeriYukleyici(KullaniciDeposu kullaniciRepository,
                                  PersonelDeposu personelRepository,
                                  PasswordEncoder passwordEncoder,
                                  JdbcTemplate jdbcTemplate) {
        this.kullaniciRepository = kullaniciRepository;
        this.personelRepository = personelRepository;
        this.passwordEncoder = passwordEncoder;
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public void run(ApplicationArguments args) {
        ensureSchemaCompatibility();
        ensureDefaultReferenceData();
        ensureRoleAccount("yonetici", adminUsername, adminPassword, "Zeynep", "Öztürk");
    }

    private void ensureSchemaCompatibility() {
        String[] statements = {
            "ALTER TABLE ekhizmet ADD COLUMN IF NOT EXISTS aciklama TEXT",
            "ALTER TABLE islemlog ADD COLUMN IF NOT EXISTS degisen_alanlar JSONB",
            "ALTER TABLE ariza_talepleri ADD COLUMN IF NOT EXISTS personel_id INT REFERENCES personel(id) ON DELETE SET NULL",
            "ALTER TABLE rezervasyon ADD COLUMN IF NOT EXISTS toplam_tutar NUMERIC(10, 2) DEFAULT 0",
            "ALTER TABLE misafir ADD COLUMN IF NOT EXISTS sadakat_puani INT DEFAULT 0",
            "ALTER TABLE misafir ADD COLUMN IF NOT EXISTS crm_notu TEXT",
            "ALTER TABLE misafir ADD COLUMN IF NOT EXISTS kara_liste BOOLEAN DEFAULT FALSE",
            "ALTER TABLE misafir ADD COLUMN IF NOT EXISTS adres TEXT",
            "ALTER TABLE misafir ADD COLUMN IF NOT EXISTS kvkk_onay BOOLEAN DEFAULT FALSE",
            "ALTER TABLE misafir ADD COLUMN IF NOT EXISTS kvkk_onay_tarihi TIMESTAMP",
            "ALTER TABLE misafir ADD COLUMN IF NOT EXISTS kvkk_versiyon VARCHAR(20)",
            "ALTER TABLE misafir ADD COLUMN IF NOT EXISTS anonimlestirildi BOOLEAN DEFAULT FALSE",
            "ALTER TABLE personel ADD COLUMN IF NOT EXISTS telefon VARCHAR(20)",
            "ALTER TABLE personel ADD COLUMN IF NOT EXISTS vardiya VARCHAR(50) DEFAULT '08:00 - 16:00'",
            "ALTER TABLE personel ADD COLUMN IF NOT EXISTS maas NUMERIC(10, 2) DEFAULT 28000.00",
            "ALTER TABLE personel ADD COLUMN IF NOT EXISTS aktif BOOLEAN DEFAULT TRUE",
            // CHECK & UNIQUE kısıtlarını sıkılaştır (fiyat > 0, tutar > 0, BCrypt hash, çıkış >= giriş)
            "ALTER TABLE odatipi DROP CONSTRAINT IF EXISTS odatipi_temel_fiyat_check",
            "ALTER TABLE odatipi ADD CONSTRAINT odatipi_temel_fiyat_check CHECK (temel_fiyat > 0)",
            "ALTER TABLE ekhizmet DROP CONSTRAINT IF EXISTS ekhizmet_birim_fiyat_check",
            "ALTER TABLE ekhizmet ADD CONSTRAINT ekhizmet_birim_fiyat_check CHECK (birim_fiyat > 0)",
            "CREATE UNIQUE INDEX IF NOT EXISTS uq_ekhizmet_hizmet_adi ON ekhizmet (LOWER(hizmet_adi))",
            "ALTER TABLE odeme DROP CONSTRAINT IF EXISTS odeme_tutar_check",
            "ALTER TABLE odeme ADD CONSTRAINT odeme_tutar_check CHECK (tutar > 0)",
            "ALTER TABLE konaklama DROP CONSTRAINT IF EXISTS chk_konaklama_tarih",
            "ALTER TABLE konaklama ADD CONSTRAINT chk_konaklama_tarih CHECK (gercek_cikis IS NULL OR gercek_cikis >= gercek_giris)",
            "ALTER TABLE kullanici DROP CONSTRAINT IF EXISTS chk_kullanici_bcrypt",
            "ALTER TABLE kullanici ADD CONSTRAINT chk_kullanici_bcrypt CHECK (sifre_hash LIKE '$2a$%' OR sifre_hash LIKE '$2b$%' OR sifre_hash LIKE '$2y$%')",
            "CREATE UNIQUE INDEX IF NOT EXISTS uq_kullanici_misafir_id ON kullanici (misafir_id) WHERE misafir_id IS NOT NULL",
            "CREATE UNIQUE INDEX IF NOT EXISTS uq_kullanici_personel_id ON kullanici (personel_id) WHERE personel_id IS NOT NULL",
            // Bilinçli ON DELETE RESTRICT kuralları (ödemesi/konaklaması olan kayıtlar yanlışlıkla silinemez)
            "ALTER TABLE odemeler DROP CONSTRAINT IF EXISTS odemeler_rezervasyon_id_fkey",
            "ALTER TABLE odemeler ADD CONSTRAINT odemeler_rezervasyon_id_fkey FOREIGN KEY (rezervasyon_id) REFERENCES rezervasyon(id) ON DELETE RESTRICT",
            "ALTER TABLE odeme DROP CONSTRAINT IF EXISTS odeme_konaklama_id_fkey",
            "ALTER TABLE odeme ADD CONSTRAINT odeme_konaklama_id_fkey FOREIGN KEY (konaklama_id) REFERENCES konaklama(id) ON DELETE RESTRICT",
            "ALTER TABLE konaklama DROP CONSTRAINT IF EXISTS konaklama_rezervasyon_id_fkey",
            "ALTER TABLE konaklama ADD CONSTRAINT konaklama_rezervasyon_id_fkey FOREIGN KEY (rezervasyon_id) REFERENCES rezervasyon(id) ON DELETE RESTRICT",
            "ALTER TABLE rezervasyon DROP CONSTRAINT IF EXISTS rezervasyon_misafir_id_fkey",
            "ALTER TABLE rezervasyon ADD CONSTRAINT rezervasyon_misafir_id_fkey FOREIGN KEY (misafir_id) REFERENCES misafir(id) ON DELETE RESTRICT",
            "ALTER TABLE rezervasyon DROP CONSTRAINT IF EXISTS rezervasyon_oda_id_fkey",
            "ALTER TABLE rezervasyon ADD CONSTRAINT rezervasyon_oda_id_fkey FOREIGN KEY (oda_id) REFERENCES oda(id) ON DELETE RESTRICT",
            "ALTER TABLE kullanici DROP CONSTRAINT IF EXISTS kullanici_misafir_id_fkey",
            "ALTER TABLE kullanici ADD CONSTRAINT kullanici_misafir_id_fkey FOREIGN KEY (misafir_id) REFERENCES misafir(id) ON DELETE RESTRICT",
            "ALTER TABLE kullanici DROP CONSTRAINT IF EXISTS kullanici_personel_id_fkey",
            "ALTER TABLE kullanici ADD CONSTRAINT kullanici_personel_id_fkey FOREIGN KEY (personel_id) REFERENCES personel(id) ON DELETE RESTRICT",
            "ALTER TABLE rezervasyon DROP CONSTRAINT IF EXISTS rezervasyon_durum_check",
            "ALTER TABLE rezervasyon ADD CONSTRAINT rezervasyon_durum_check CHECK (durum IN ('beklemede', 'onayli', 'aktif', 'iptal', 'tamamlandi'))",
            "ALTER TABLE personel DROP CONSTRAINT IF EXISTS personel_gorev_check",
            "ALTER TABLE personel ADD CONSTRAINT personel_gorev_check CHECK (gorev IN ('resepsiyon', 'kat_gorevlisi', 'temizlik', 'teknik', 'mutfak', 'yonetici'))",
            "ALTER TABLE odeme DROP CONSTRAINT IF EXISTS odeme_odeme_turu_check",
            "ALTER TABLE odeme ADD CONSTRAINT odeme_odeme_turu_check CHECK (LOWER(odeme_turu) IN ('nakit', 'kart', 'havale', 'eft'))",
            // Eşzamanlı çifte rezervasyonu veritabanı seviyesinde engelleyen EXCLUDE kısıtı ve advisory lock
            "CREATE EXTENSION IF NOT EXISTS btree_gist",
            """
            DO $$
            BEGIN
                IF NOT EXISTS (
                    SELECT 1 FROM pg_constraint WHERE conname = 'excl_rezervasyon_oda_tarih'
                ) THEN
                    ALTER TABLE rezervasyon
                    ADD CONSTRAINT excl_rezervasyon_oda_tarih
                    EXCLUDE USING gist (
                        oda_id WITH =,
                        daterange(giris_tarihi, cikis_tarihi, '[)') WITH &&
                    ) WHERE (durum <> 'iptal');
                END IF;
            END $$;
            """,
            """
            CREATE OR REPLACE FUNCTION fn_kontrol_rezervasyon_cakisma()
            RETURNS TRIGGER AS $$
            BEGIN
                IF NEW.durum <> 'iptal' THEN
                    PERFORM pg_advisory_xact_lock(NEW.oda_id);
                    IF EXISTS (
                        SELECT 1 FROM rezervasyon
                        WHERE oda_id = NEW.oda_id
                          AND id <> COALESCE(NEW.id, 0)
                          AND durum <> 'iptal'
                          AND (NEW.giris_tarihi < cikis_tarihi AND NEW.cikis_tarihi > giris_tarihi)
                    ) THEN
                        RAISE EXCEPTION 'Bu oda seçilen tarih aralığında (% - %) zaten rezerve edilmiştir!',
                            NEW.giris_tarihi, NEW.cikis_tarihi;
                    END IF;
                END IF;
                RETURN NEW;
            END;
            $$ LANGUAGE plpgsql
            """,
            // SezonFiyati çakışan tarih engelleyici trigger
            """
            CREATE OR REPLACE FUNCTION fn_kontrol_sezon_fiyati_cakisma()
            RETURNS TRIGGER AS $$
            BEGIN
                PERFORM pg_advisory_xact_lock(1000000 + NEW.oda_tipi_id);
                IF EXISTS (
                    SELECT 1 FROM sezonfiyati
                    WHERE oda_tipi_id = NEW.oda_tipi_id
                      AND id <> COALESCE(NEW.id, 0)
                      AND NEW.baslangic_tarihi <= bitis_tarihi
                      AND NEW.bitis_tarihi >= baslangic_tarihi
                ) THEN
                    RAISE EXCEPTION 'Bu oda tipi için seçilen sezon tarih aralığı (% - %) mevcut bir sezon fiyatı ile çakışmaktadır!',
                        NEW.baslangic_tarihi, NEW.bitis_tarihi;
                END IF;
                RETURN NEW;
            END;
            $$ LANGUAGE plpgsql
            """,
            "DROP TRIGGER IF EXISTS trg_sezon_fiyati_cakisma ON sezonfiyati",
            "CREATE TRIGGER trg_sezon_fiyati_cakisma BEFORE INSERT OR UPDATE ON sezonfiyati FOR EACH ROW EXECUTE FUNCTION fn_kontrol_sezon_fiyati_cakisma()",
            // IslemLog JSONB eski/yeni fark trigger'ı
            """
            CREATE OR REPLACE FUNCTION fn_kayit_islem_log()
            RETURNS TRIGGER AS $$
            DECLARE
                v_eski JSONB;
                v_yeni JSONB;
                v_fark JSONB;
            BEGIN
                IF TG_OP = 'INSERT' THEN
                    v_yeni := to_jsonb(NEW);
                    INSERT INTO islemlog (tablo_adi, islem_turu, yeni_veri, degisen_alanlar)
                    VALUES (TG_TABLE_NAME, TG_OP, v_yeni, v_yeni);
                    RETURN NEW;
                ELSIF TG_OP = 'UPDATE' THEN
                    v_eski := to_jsonb(OLD);
                    v_yeni := to_jsonb(NEW);
                    SELECT COALESCE(
                        jsonb_object_agg(n.key, jsonb_build_object('eski', o.value, 'yeni', n.value)),
                        '{}'::JSONB
                    )
                    INTO v_fark
                    FROM jsonb_each(v_yeni) n
                    LEFT JOIN jsonb_each(v_eski) o ON o.key = n.key
                    WHERE o.value IS DISTINCT FROM n.value;
                    INSERT INTO islemlog (tablo_adi, islem_turu, eski_veri, yeni_veri, degisen_alanlar)
                    VALUES (TG_TABLE_NAME, TG_OP, v_eski, v_yeni, v_fark);
                    RETURN NEW;
                ELSIF TG_OP = 'DELETE' THEN
                    v_eski := to_jsonb(OLD);
                    INSERT INTO islemlog (tablo_adi, islem_turu, eski_veri, degisen_alanlar)
                    VALUES (TG_TABLE_NAME, TG_OP, v_eski, v_eski);
                    RETURN OLD;
                END IF;
                RETURN NULL;
            END;
            $$ LANGUAGE plpgsql
            """,
            "DROP TRIGGER IF EXISTS trg_log_konaklama ON konaklama",
            "CREATE TRIGGER trg_log_konaklama AFTER INSERT OR UPDATE OR DELETE ON konaklama FOR EACH ROW EXECUTE FUNCTION fn_kayit_islem_log()",
            "DROP TRIGGER IF EXISTS trg_log_oda ON oda",
            "CREATE TRIGGER trg_log_oda AFTER INSERT OR UPDATE OR DELETE ON oda FOR EACH ROW EXECUTE FUNCTION fn_kayit_islem_log()",
            """
            CREATE TABLE IF NOT EXISTS rezervasyon_ek_hizmet (
                id SERIAL PRIMARY KEY,
                rezervasyon_id INT NOT NULL REFERENCES rezervasyon(id) ON DELETE CASCADE,
                ek_hizmet_id INT NOT NULL REFERENCES ekhizmet(id),
                adet INT NOT NULL DEFAULT 1 CHECK (adet > 0),
                toplam_tutar NUMERIC(10, 2) NOT NULL CHECK (toplam_tutar >= 0)
            )
            """,
            """
            CREATE TABLE IF NOT EXISTS eposta_bildirimleri (
                id SERIAL PRIMARY KEY,
                alici_eposta VARCHAR(150) NOT NULL,
                konu VARCHAR(255) NOT NULL,
                icerik TEXT NOT NULL,
                durum VARCHAR(30) NOT NULL DEFAULT 'KAYDEDILDI',
                hata_mesaji TEXT,
                olusturma_tarihi TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
            )
            """,
            """
            CREATE TABLE IF NOT EXISTS vardiya_kaydi (
                id SERIAL PRIMARY KEY,
                personel_id INT REFERENCES personel(id),
                baslangic_zamani TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
                bitis_zamani TIMESTAMP,
                nakit_toplam NUMERIC(10, 2) DEFAULT 0,
                kart_toplam NUMERIC(10, 2) DEFAULT 0,
                havale_toplam NUMERIC(10, 2) DEFAULT 0,
                durum VARCHAR(20) DEFAULT 'ACIK' CHECK (durum IN ('ACIK', 'KAPALI')),
                notlar TEXT
            )
            """,
            """
            CREATE OR REPLACE VIEW vw_bugun_giris_cikis AS
            SELECT
                r.id AS rezervasyon_id,
                m.ad || ' ' || m.soyad AS misafir_adi,
                m.telefon,
                o.oda_numarasi,
                r.giris_tarihi,
                r.cikis_tarihi,
                CASE
                    WHEN k.gercek_cikis::DATE = CURRENT_DATE OR r.cikis_tarihi = CURRENT_DATE THEN 'Çıkış (Check-out)'
                    WHEN k.gercek_giris::DATE = CURRENT_DATE OR r.giris_tarihi = CURRENT_DATE THEN 'Giriş (Check-in)'
                    ELSE 'Konaklıyor'
                END AS hareket_turu,
                r.durum
            FROM rezervasyon r
            JOIN misafir m ON r.misafir_id = m.id
            JOIN oda o ON r.oda_id = o.id
            LEFT JOIN konaklama k ON k.rezervasyon_id = r.id
            WHERE r.giris_tarihi = CURRENT_DATE
               OR r.cikis_tarihi = CURRENT_DATE
               OR k.gercek_giris::DATE = CURRENT_DATE
               OR k.gercek_cikis::DATE = CURRENT_DATE
            """,
            """
            CREATE OR REPLACE VIEW vw_oda_temizlik_durumu AS
            SELECT DISTINCT ON (o.id)
                o.id AS oda_id,
                o.oda_numarasi,
                o.kat,
                ot.tip_adi,
                o.durum AS guncel_durum,
                t.tarih AS son_temizlik_tarihi,
                p.ad || ' ' || p.soyad AS son_temizleyen_personel
            FROM oda o
            JOIN odatipi ot ON o.oda_tipi_id = ot.id
            LEFT JOIN temizlikkaydi t ON o.id = t.oda_id AND t.durum = 'tamamlandi'
            LEFT JOIN personel p ON t.personel_id = p.id
            ORDER BY o.id, t.tarih DESC NULLS LAST
            """,
            """
            CREATE OR REPLACE FUNCTION fn_oda_durumu_guncelle()
            RETURNS TRIGGER AS $$
            DECLARE
                v_oda_id INT;
            BEGIN
                SELECT oda_id INTO v_oda_id FROM rezervasyon WHERE id = NEW.rezervasyon_id;
                IF TG_OP = 'INSERT' THEN
                    UPDATE oda SET durum = 'dolu' WHERE id = v_oda_id;
                    UPDATE rezervasyon SET durum = 'aktif' WHERE id = NEW.rezervasyon_id;
                ELSIF TG_OP = 'UPDATE' THEN
                    IF OLD.gercek_cikis IS NULL AND NEW.gercek_cikis IS NOT NULL THEN
                        UPDATE oda SET durum = 'temizlikte' WHERE id = v_oda_id;
                        UPDATE rezervasyon SET durum = 'tamamlandi' WHERE id = NEW.rezervasyon_id;
                    END IF;
                END IF;
                RETURN NEW;
            END;
            $$ LANGUAGE plpgsql
            """,
            """
            CREATE OR REPLACE FUNCTION sp_konaklama_tutari_hesapla(
                p_konaklama_id INT,
                OUT p_oda_tutari NUMERIC,
                OUT p_hizmet_tutari NUMERIC,
                OUT p_genel_toplam NUMERIC
            ) AS $$
            DECLARE
                v_rez_id INT; v_oda_id INT; v_giris DATE; v_cikis DATE; v_gunluk DATE;
                v_gecelik NUMERIC; v_oda_tipi_id INT; v_temel_fiyat NUMERIC;
                v_rez_toplam NUMERIC; v_on_odeme NUMERIC;
            BEGIN
                SELECT r.id, r.oda_id, r.giris_tarihi, r.cikis_tarihi, o.oda_tipi_id, ot.temel_fiyat, COALESCE(r.toplam_tutar, 0)
                INTO v_rez_id, v_oda_id, v_giris, v_cikis, v_oda_tipi_id, v_temel_fiyat, v_rez_toplam
                FROM konaklama k
                JOIN rezervasyon r ON k.rezervasyon_id = r.id
                JOIN oda o ON r.oda_id = o.id
                JOIN odatipi ot ON o.oda_tipi_id = ot.id
                WHERE k.id = p_konaklama_id;

                IF v_rez_toplam > 0 THEN
                    p_oda_tutari := v_rez_toplam;
                ELSE
                    p_oda_tutari := 0;
                    v_gunluk := v_giris;
                    WHILE v_gunluk < v_cikis LOOP
                        SELECT COALESCE(
                            (SELECT gecelik_fiyat FROM sezonfiyati WHERE oda_tipi_id = v_oda_tipi_id AND v_gunluk BETWEEN baslangic_tarihi AND bitis_tarihi LIMIT 1),
                            v_temel_fiyat
                        ) INTO v_gecelik;
                        p_oda_tutari := p_oda_tutari + v_gecelik;
                        v_gunluk := v_gunluk + INTERVAL '1 day';
                    END LOOP;
                END IF;

                SELECT COALESCE(SUM(kh.adet * eh.birim_fiyat), 0) INTO p_hizmet_tutari
                FROM konaklamahizmeti kh
                JOIN ekhizmet eh ON kh.ek_hizmet_id = eh.id
                WHERE kh.konaklama_id = p_konaklama_id;

                SELECT COALESCE(SUM(tutar), 0) INTO v_on_odeme
                FROM odemeler
                WHERE rezervasyon_id = v_rez_id AND durum = 'odendi';

                p_genel_toplam := GREATEST(p_oda_tutari + p_hizmet_tutari - v_on_odeme, 0);
            END;
            $$ LANGUAGE plpgsql
            """,
            """
            CREATE OR REPLACE FUNCTION sp_aylik_rapor(p_yil INT, p_ay INT)
            RETURNS TABLE (toplam_rezervasyon BIGINT, toplam_gelir NUMERIC, doluluk_orani NUMERIC) AS $$
            DECLARE
                v_toplam_oda INT; v_ay_gun_sayisi INT; v_dolu_oda_gece BIGINT; v_ay_baslangic DATE; v_ay_bitis DATE;
            BEGIN
                v_ay_baslangic := MAKE_DATE(p_yil, p_ay, 1);
                v_ay_bitis := (v_ay_baslangic + INTERVAL '1 month' - INTERVAL '1 day')::DATE;
                v_ay_gun_sayisi := EXTRACT(DAY FROM v_ay_bitis);

                SELECT COUNT(*) INTO v_toplam_oda FROM oda WHERE durum <> 'bakimda';
                SELECT COUNT(*) INTO toplam_rezervasyon FROM rezervasyon
                WHERE durum IN ('onayli', 'aktif', 'tamamlandi')
                  AND (giris_tarihi <= v_ay_bitis AND cikis_tarihi >= v_ay_baslangic);

                -- Gerçekleşen tahsilatlar: check-out ödemeleri (odeme) + tahsil edilmiş online/kapora ödemeleri (odemeler)
                SELECT
                    COALESCE((
                        SELECT SUM(tutar) FROM odeme
                        WHERE COALESCE(iade_mi, false) = false
                          AND EXTRACT(YEAR FROM tarih) = p_yil
                          AND EXTRACT(MONTH FROM tarih) = p_ay
                    ), 0)
                    + COALESCE((
                        SELECT SUM(om.tutar) FROM odemeler om
                        WHERE om.durum = 'odendi'
                          AND EXTRACT(YEAR FROM om.odeme_tarihi) = p_yil
                          AND EXTRACT(MONTH FROM om.odeme_tarihi) = p_ay
                    ), 0)
                INTO toplam_gelir;

                SELECT COALESCE(SUM(LEAST(cikis_tarihi, v_ay_bitis + 1) - GREATEST(giris_tarihi, v_ay_baslangic)), 0)
                INTO v_dolu_oda_gece FROM rezervasyon
                WHERE durum IN ('onayli', 'aktif', 'tamamlandi')
                  AND (giris_tarihi <= v_ay_bitis AND cikis_tarihi >= v_ay_baslangic);

                IF (v_toplam_oda * v_ay_gun_sayisi) > 0 THEN
                    doluluk_orani := ROUND((v_dolu_oda_gece::NUMERIC / (v_toplam_oda * v_ay_gun_sayisi)::NUMERIC) * 100, 2);
                ELSE
                    doluluk_orani := 0.00;
                END IF;
                RETURN NEXT;
            END;
            $$ LANGUAGE plpgsql
            """
        };

        for (String sql : statements) {
            try {
                jdbcTemplate.execute(sql);
            } catch (Exception ex) {
                log.debug("Şema uyumluluk adımı atlandı: {}", ex.getMessage());
            }
        }
    }

    private void ensureDefaultReferenceData() {
        String[][] ekHizmetler = {
            {"Spa", "500.00", "Sauna, buhar odası ve spa alanı girişi"},
            {"Masaj", "650.00", "Profesyonel aromaterapi / İsveç masajı"},
            {"Spa + Masaj Paketi", "950.00", "Tam kapsamlı spa ve 60 dk masaj paketi"},
            {"Oda Servisi", "200.00", "7/24 odaya yiyecek & içecek servisi"},
            {"Ek Yatak", "500.00", "Odaya ek konforlu yatak kurulumu"},
            {"Geç Çıkış Ücreti", "400.00", "16:00'a kadar geç çıkış imkanı"},
            {"Minibar", "250.00", "Minibar içecek ve atıştırmalık paketi"},
            {"Transfer Hizmeti", "600.00", "Havalimanı / şehir içi VIP transfer"}
        };
        for (String[] h : ekHizmetler) {
            try {
                Integer exists = jdbcTemplate.queryForObject(
                        "SELECT COUNT(*) FROM ekhizmet WHERE LOWER(hizmet_adi) = LOWER(?)",
                        Integer.class, h[0]);
                if (exists == null || exists == 0) {
                    jdbcTemplate.update(
                            "INSERT INTO ekhizmet (hizmet_adi, birim_fiyat, aciklama) VALUES (?, CAST(? AS NUMERIC), ?)",
                            h[0], h[1], h[2]);
                }
            } catch (Exception ex) {
                log.debug("Ek hizmet seed atlandı ({}): {}", h[0], ex.getMessage());
            }
        }

        String[][] olanaklar = {
            {"Ücretsiz Wi-Fi", "📶"},
            {"Klima", "❄️"},
            {"Akıllı TV", "📺"},
            {"Minibar", "🥤"},
            {"Özel Balkon", "🌅"},
            {"Kasa", "🔒"},
            {"Kahve Makinesi", "☕"},
            {"Saç Kurutma Makinesi", "💨"},
            {"7/24 Oda Servisi", "🛎️"},
            {"Çalışma Masası", "💻"}
        };
        for (String[] ol : olanaklar) {
            try {
                Integer exists = jdbcTemplate.queryForObject(
                        "SELECT COUNT(*) FROM olanaklar WHERE LOWER(ad) = LOWER(?)",
                        Integer.class, ol[0]);
                if (exists == null || exists == 0) {
                    jdbcTemplate.update("INSERT INTO olanaklar (ad, ikon) VALUES (?, ?)", ol[0], ol[1]);
                }
            } catch (Exception ex) {
                log.debug("Olanak seed atlandı ({}): {}", ol[0], ex.getMessage());
            }
        }

        // Henüz olanağı olmayan odalara tüm standart olanakları otomatik bağla
        try {
            jdbcTemplate.update("""
                INSERT INTO oda_olanaklari (oda_id, olanak_id)
                SELECT o.id, ol.id
                FROM oda o
                CROSS JOIN olanaklar ol
                WHERE NOT EXISTS (SELECT 1 FROM oda_olanaklari oo WHERE oo.oda_id = o.id)
                ON CONFLICT DO NOTHING
            """);
        } catch (Exception ex) {
            log.debug("Oda olanakları bağlama atlandı: {}", ex.getMessage());
        }

        Object[][] stoklar = {
            {"Minibar Su (0.5L)", "Minibar", 120, 25},
            {"Minibar Maden Suyu", "Minibar", 90, 20},
            {"Minibar Kola (330ml)", "Minibar", 75, 20},
            {"Minibar Meyve Suyu", "Minibar", 70, 15},
            {"Minibar Enerji İçeceği", "Minibar", 45, 10},
            {"Minibar Çikolata & Atıştırmalık", "Minibar", 65, 15},
            {"Minibar Kuruyemiş Paketi", "Minibar", 55, 15},
            {"Kahve Kapsülü", "İçecek", 100, 25},
            {"Bitki Çayı Çeşitleri", "İçecek", 110, 25},
            {"Banyo Havlusu", "Tekstil", 80, 20},
            {"El & Yüz Havlusu", "Tekstil", 100, 25},
            {"Bornoz", "Tekstil", 40, 10},
            {"Nevresim Takımı", "Tekstil", 60, 15},
            {"Şampuan & Duş Jeli Seti", "Buklet", 150, 30},
            {"Diş Fırçası & Macun Seti", "Buklet", 120, 25},
            {"Tek Kullanımlık Terlik", "Buklet", 100, 20},
            {"Sabun & Bakım Kiti", "Buklet", 140, 30}
        };
        for (Object[] s : stoklar) {
            try {
                Integer exists = jdbcTemplate.queryForObject(
                        "SELECT COUNT(*) FROM stok_kalemleri WHERE LOWER(urun_adi) = LOWER(?)",
                        Integer.class, s[0]);
                if (exists == null || exists == 0) {
                    jdbcTemplate.update(
                            "INSERT INTO stok_kalemleri (urun_adi, kategori, miktar, kritik_esik) VALUES (?, ?, ?, ?)",
                            s[0], s[1], s[2], s[3]);
                }
            } catch (Exception ex) {
                log.debug("Stok seed atlandı ({}): {}", s[0], ex.getMessage());
            }
        }
    }

    private void ensureRoleAccount(String rol, String username, String rawPassword, String defaultAd, String defaultSoyad) {
        if (kullaniciRepository.existsByRol(rol) || kullaniciRepository.existsByKullaniciAdi(username)) {
            return;
        }
        if (rawPassword == null || rawPassword.isBlank()) {
            log.warn("Veritabanında '{}' rolünde hesap yok ancak app.seed.admin-password tanımlanmadığı için varsayılan hesap oluşturulmadı.", rol);
            return;
        }

        Personel personel = personelRepository.findByGorev(rol).stream()
                .filter(p -> !kullaniciRepository.existsByPersonelId(p.getId()))
                .findFirst()
                .orElseGet(() -> personelRepository.save(Personel.builder()
                        .ad(defaultAd)
                        .soyad(defaultSoyad)
                        .gorev(rol)
                        .iseGirisTarihi(LocalDate.now())
                        .build()));

        Kullanici kullanici = new Kullanici();
        kullanici.setKullaniciAdi(username);
        kullanici.setSifre(passwordEncoder.encode(rawPassword));
        kullanici.setRol(rol);
        kullanici.setPersonel(personel);
        kullaniciRepository.save(kullanici);

        log.info("Varsayılan {} hesabı oluşturuldu -> kullanıcı adı: {}", rol, username);
    }
}
