CREATE EXTENSION IF NOT EXISTS btree_gist;

-- 1. Misafir Tablosu
CREATE TABLE IF NOT EXISTS Misafir (
    id SERIAL PRIMARY KEY,
    ad VARCHAR(50) NOT NULL,
    soyad VARCHAR(50) NOT NULL,
    kimlik_no VARCHAR(20) UNIQUE NOT NULL,
    telefon VARCHAR(20) NOT NULL,
    eposta VARCHAR(100) UNIQUE NOT NULL,
    dogum_tarihi DATE NOT NULL,
    olusturma_tarihi TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

-- 2. Personel Tablosu
CREATE TABLE IF NOT EXISTS Personel (
    id SERIAL PRIMARY KEY,
    ad VARCHAR(50) NOT NULL,
    soyad VARCHAR(50) NOT NULL,
    gorev VARCHAR(30) NOT NULL CHECK (gorev IN ('resepsiyon', 'kat_gorevlisi', 'temizlik', 'teknik', 'mutfak', 'yonetici')),
    ise_giris_tarihi DATE NOT NULL DEFAULT CURRENT_DATE
);

-- 3. Kullanici Tablosu
CREATE TABLE IF NOT EXISTS Kullanici (
    id SERIAL PRIMARY KEY,
    kullanici_adi VARCHAR(50) UNIQUE NOT NULL,
    sifre_hash VARCHAR(255) NOT NULL CHECK (sifre_hash LIKE '$2a$%' OR sifre_hash LIKE '$2b$%' OR sifre_hash LIKE '$2y$%'),
    rol VARCHAR(20) NOT NULL CHECK (rol IN ('misafir', 'resepsiyon', 'yonetici')),
    misafir_id INT UNIQUE REFERENCES Misafir(id) ON DELETE RESTRICT,
    personel_id INT UNIQUE REFERENCES Personel(id) ON DELETE RESTRICT,
    CONSTRAINT chk_kullanici_baglanti CHECK (
        (rol = 'misafir' AND misafir_id IS NOT NULL AND personel_id IS NULL) OR
        (rol IN ('resepsiyon', 'yonetici') AND personel_id IS NOT NULL AND misafir_id IS NULL)
    )
);

-- 4. Oda Tipi Tablosu
CREATE TABLE IF NOT EXISTS OdaTipi (
    id SERIAL PRIMARY KEY,
    tip_adi VARCHAR(50) UNIQUE NOT NULL,
    kapasite INT NOT NULL CHECK (kapasite > 0),
    aciklama TEXT,
    temel_fiyat NUMERIC(10, 2) NOT NULL CHECK (temel_fiyat > 0)
);

-- 5. Oda Tablosu
CREATE TABLE IF NOT EXISTS Oda (
    id SERIAL PRIMARY KEY,
    oda_numarasi VARCHAR(10) UNIQUE NOT NULL,
    kat INT NOT NULL,
    oda_tipi_id INT NOT NULL REFERENCES OdaTipi(id) ON DELETE RESTRICT,
    durum VARCHAR(20) NOT NULL DEFAULT 'bos' CHECK (durum IN ('bos', 'dolu', 'temizlikte', 'bakimda'))
);

-- 6. Sezon Fiyatı Tablosu
CREATE TABLE IF NOT EXISTS SezonFiyati (
    id SERIAL PRIMARY KEY,
    oda_tipi_id INT NOT NULL REFERENCES OdaTipi(id) ON DELETE CASCADE,
    baslangic_tarihi DATE NOT NULL,
    bitis_tarihi DATE NOT NULL,
    gecelik_fiyat NUMERIC(10, 2) NOT NULL CHECK (gecelik_fiyat > 0),
    CONSTRAINT chk_sezon_tarih CHECK (bitis_tarihi >= baslangic_tarihi)
);

-- 7. Rezervasyon Tablosu
CREATE TABLE IF NOT EXISTS Rezervasyon (
    id SERIAL PRIMARY KEY,
    misafir_id INT NOT NULL REFERENCES Misafir(id) ON DELETE RESTRICT,
    oda_id INT NOT NULL REFERENCES Oda(id) ON DELETE RESTRICT,
    giris_tarihi DATE NOT NULL,
    cikis_tarihi DATE NOT NULL,
    kisi_sayisi INT NOT NULL CHECK (kisi_sayisi > 0),
    durum VARCHAR(20) NOT NULL DEFAULT 'beklemede' CHECK (durum IN ('beklemede', 'onayli', 'aktif', 'iptal', 'tamamlandi')),
    olusturma_tarihi TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT chk_rezervasyon_tarih CHECK (cikis_tarihi > giris_tarihi)
);

-- 8. Konaklama Tablosu
CREATE TABLE IF NOT EXISTS Konaklama (
    id SERIAL PRIMARY KEY,
    rezervasyon_id INT UNIQUE NOT NULL REFERENCES Rezervasyon(id) ON DELETE RESTRICT,
    gercek_giris TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    gercek_cikis TIMESTAMP,
    giris_yapan_personel_id INT NOT NULL REFERENCES Personel(id) ON DELETE RESTRICT,
    cikis_yapan_personel_id INT REFERENCES Personel(id) ON DELETE SET NULL,
    CONSTRAINT chk_konaklama_tarih CHECK (gercek_cikis IS NULL OR gercek_cikis >= gercek_giris)
);

-- 9. Ek Hizmet Tablosu
CREATE TABLE IF NOT EXISTS EkHizmet (
    id SERIAL PRIMARY KEY,
    hizmet_adi VARCHAR(100) UNIQUE NOT NULL,
    birim_fiyat NUMERIC(10, 2) NOT NULL CHECK (birim_fiyat > 0),
    aciklama TEXT
);

-- 10. Konaklama Hizmeti 
CREATE TABLE IF NOT EXISTS KonaklamaHizmeti (
    id SERIAL PRIMARY KEY,
    konaklama_id INT NOT NULL REFERENCES Konaklama(id) ON DELETE RESTRICT,
    ek_hizmet_id INT NOT NULL REFERENCES EkHizmet(id) ON DELETE RESTRICT,
    adet INT NOT NULL DEFAULT 1 CHECK (adet > 0),
    tarih TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

-- 11. Ödeme Tablosu
CREATE TABLE IF NOT EXISTS Odeme (
    id SERIAL PRIMARY KEY,
    konaklama_id INT NOT NULL REFERENCES Konaklama(id) ON DELETE RESTRICT,
    tutar NUMERIC(10, 2) NOT NULL CHECK (tutar > 0),
    odeme_turu VARCHAR(20) NOT NULL CHECK (LOWER(odeme_turu) IN ('nakit', 'kart', 'havale', 'eft')),
    tarih TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

-- 12. Temizlik Kaydı Tablosu
CREATE TABLE IF NOT EXISTS TemizlikKaydi (
    id SERIAL PRIMARY KEY,
    oda_id INT NOT NULL REFERENCES Oda(id) ON DELETE RESTRICT,
    personel_id INT NOT NULL REFERENCES Personel(id) ON DELETE RESTRICT,
    tarih TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    durum VARCHAR(30) NOT NULL CHECK (durum IN ('basladi', 'tamamlandi', 'kontrol_edildi'))
);

-- 13. İşlem Log Tablosu (JSONB eski/yeni veri ve yalnızca değişen alanların farkı)
CREATE TABLE IF NOT EXISTS IslemLog (
    id SERIAL PRIMARY KEY,
    tablo_adi VARCHAR(50) NOT NULL,
    islem_turu VARCHAR(10) NOT NULL,
    islem_tarihi TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    eski_veri JSONB,
    yeni_veri JSONB,
    degisen_alanlar JSONB
);

-- 1. TRIGGER & EXCLUDE KISITI: Eşzamanlı Çakışan Rezervasyonları Engelleyen Koruma

DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM pg_constraint WHERE conname = 'excl_rezervasyon_oda_tarih'
    ) THEN
        ALTER TABLE Rezervasyon
        ADD CONSTRAINT excl_rezervasyon_oda_tarih
        EXCLUDE USING gist (
            oda_id WITH =,
            daterange(giris_tarihi, cikis_tarihi, '[)') WITH &&
        ) WHERE (durum <> 'iptal');
    END IF;
END $$;

CREATE OR REPLACE FUNCTION fn_kontrol_rezervasyon_cakisma()
RETURNS TRIGGER AS $$
BEGIN
    IF NEW.durum <> 'iptal' THEN
        PERFORM pg_advisory_xact_lock(NEW.oda_id);
        IF EXISTS (
            SELECT 1 FROM Rezervasyon
            WHERE oda_id = NEW.oda_id
              AND id <> COALESCE(NEW.id, 0)
              AND durum <> 'iptal'
              AND (NEW.giris_tarihi < cikis_tarihi AND NEW.cikis_tarihi > giris_tarihi)
        ) THEN
            RAISE EXCEPTION 'Bu oda seçilen tarih aralığında (% - %) zaten rezerve edilmiştir!', NEW.giris_tarihi, NEW.cikis_tarihi;
        END IF;
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

DROP TRIGGER IF EXISTS trg_rezervasyon_cakisma ON Rezervasyon;
CREATE TRIGGER trg_rezervasyon_cakisma
BEFORE INSERT OR UPDATE ON Rezervasyon
FOR EACH ROW
EXECUTE FUNCTION fn_kontrol_rezervasyon_cakisma();


-- 2. TRIGGER: Check-in / Check-out ile Oda Durumu Güncelleme

CREATE OR REPLACE FUNCTION fn_oda_durumu_guncelle()
RETURNS TRIGGER AS $$
DECLARE
    v_oda_id INT;
BEGIN
    SELECT oda_id INTO v_oda_id FROM Rezervasyon WHERE id = NEW.rezervasyon_id;

    -- Check-in yapıldığında oda dolu, rezervasyon aktif
    IF TG_OP = 'INSERT' THEN
        UPDATE Oda SET durum = 'dolu' WHERE id = v_oda_id;
        UPDATE Rezervasyon SET durum = 'aktif' WHERE id = NEW.rezervasyon_id;

    -- Check-out yapıldığında oda temizlikte, rezervasyon tamamlandı
    ELSIF TG_OP = 'UPDATE' THEN
        IF OLD.gercek_cikis IS NULL AND NEW.gercek_cikis IS NOT NULL THEN
            UPDATE Oda SET durum = 'temizlikte' WHERE id = v_oda_id;
            UPDATE Rezervasyon SET durum = 'tamamlandi' WHERE id = NEW.rezervasyon_id;
        END IF;
    END IF;

    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

DROP TRIGGER IF EXISTS trg_oda_durumu_guncelle ON Konaklama;
CREATE TRIGGER trg_oda_durumu_guncelle
AFTER INSERT OR UPDATE ON Konaklama
FOR EACH ROW
EXECUTE FUNCTION fn_oda_durumu_guncelle();


-- 3. TRIGGER: Rezervasyon, Ödeme, Konaklama ve Oda İşlemlerini JSONB Farkı ile Loglama

CREATE OR REPLACE FUNCTION fn_kayit_islem_log()
RETURNS TRIGGER AS $$
DECLARE
    v_eski JSONB;
    v_yeni JSONB;
    v_fark JSONB;
BEGIN
    IF TG_OP = 'INSERT' THEN
        v_yeni := to_jsonb(NEW);
        INSERT INTO IslemLog (tablo_adi, islem_turu, yeni_veri, degisen_alanlar)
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

        INSERT INTO IslemLog (tablo_adi, islem_turu, eski_veri, yeni_veri, degisen_alanlar)
        VALUES (TG_TABLE_NAME, TG_OP, v_eski, v_yeni, v_fark);
        RETURN NEW;
    ELSIF TG_OP = 'DELETE' THEN
        v_eski := to_jsonb(OLD);
        INSERT INTO IslemLog (tablo_adi, islem_turu, eski_veri, degisen_alanlar)
        VALUES (TG_TABLE_NAME, TG_OP, v_eski, v_eski);
        RETURN OLD;
    END IF;
    RETURN NULL;
END;
$$ LANGUAGE plpgsql;

DROP TRIGGER IF EXISTS trg_log_rezervasyon ON Rezervasyon;
CREATE TRIGGER trg_log_rezervasyon
AFTER INSERT OR UPDATE OR DELETE ON Rezervasyon
FOR EACH ROW
EXECUTE FUNCTION fn_kayit_islem_log();

DROP TRIGGER IF EXISTS trg_log_odeme ON Odeme;
CREATE TRIGGER trg_log_odeme
AFTER INSERT OR UPDATE OR DELETE ON Odeme
FOR EACH ROW
EXECUTE FUNCTION fn_kayit_islem_log();

DROP TRIGGER IF EXISTS trg_log_konaklama ON Konaklama;
CREATE TRIGGER trg_log_konaklama
AFTER INSERT OR UPDATE OR DELETE ON Konaklama
FOR EACH ROW
EXECUTE FUNCTION fn_kayit_islem_log();

DROP TRIGGER IF EXISTS trg_log_oda ON Oda;
CREATE TRIGGER trg_log_oda
AFTER INSERT OR UPDATE OR DELETE ON Oda
FOR EACH ROW
EXECUTE FUNCTION fn_kayit_islem_log();

-- 3b. TRIGGER: SezonFiyati Tablosunda Aynı Oda Tipi İçin Çakışan Sezon Tarihlerini Engelleme

CREATE OR REPLACE FUNCTION fn_kontrol_sezon_fiyati_cakisma()
RETURNS TRIGGER AS $$
BEGIN
    IF EXISTS (
        SELECT 1 FROM SezonFiyati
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
$$ LANGUAGE plpgsql;

DROP TRIGGER IF EXISTS trg_sezon_fiyati_cakisma ON SezonFiyati;
CREATE TRIGGER trg_sezon_fiyati_cakisma
BEFORE INSERT OR UPDATE ON SezonFiyati
FOR EACH ROW
EXECUTE FUNCTION fn_kontrol_sezon_fiyati_cakisma();

-- 4. STORED PROCEDURE & VIEW TANIMLARI
CREATE OR REPLACE FUNCTION sp_bos_odalari_getir(p_giris_tarihi DATE, p_cikis_tarihi DATE, p_oda_tipi_id INT DEFAULT NULL)
RETURNS TABLE (oda_id INT, oda_numarasi VARCHAR, kat INT, oda_tipi_adi VARCHAR, temel_fiyat NUMERIC) AS $$
BEGIN
    RETURN QUERY
    SELECT o.id, o.oda_numarasi, o.kat, ot.tip_adi, ot.temel_fiyat
    FROM Oda o
    JOIN OdaTipi ot ON o.oda_tipi_id = ot.id
    WHERE o.durum <> 'bakimda'
      AND (p_oda_tipi_id IS NULL OR o.oda_tipi_id = p_oda_tipi_id)
      AND o.id NOT IN (
          SELECT r.oda_id FROM Rezervasyon r
          WHERE r.durum <> 'iptal' AND (p_giris_tarihi < r.cikis_tarihi AND p_cikis_tarihi > r.giris_tarihi)
      );
END;
$$ LANGUAGE plpgsql;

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
    FROM Konaklama k
    JOIN Rezervasyon r ON k.rezervasyon_id = r.id
    JOIN Oda o ON r.oda_id = o.id
    JOIN OdaTipi ot ON o.oda_tipi_id = ot.id
    WHERE k.id = p_konaklama_id;

    IF v_rez_toplam > 0 THEN
        p_oda_tutari := v_rez_toplam;
    ELSE
        p_oda_tutari := 0;
        v_gunluk := v_giris;
        WHILE v_gunluk < v_cikis LOOP
            SELECT COALESCE(
                (SELECT gecelik_fiyat FROM SezonFiyati WHERE oda_tipi_id = v_oda_tipi_id AND v_gunluk BETWEEN baslangic_tarihi AND bitis_tarihi LIMIT 1),
                v_temel_fiyat
            ) INTO v_gecelik;
            p_oda_tutari := p_oda_tutari + v_gecelik;
            v_gunluk := v_gunluk + INTERVAL '1 day';
        END LOOP;
    END IF;

    SELECT COALESCE(SUM(kh.adet * eh.birim_fiyat), 0) INTO p_hizmet_tutari
    FROM KonaklamaHizmeti kh
    JOIN EkHizmet eh ON kh.ek_hizmet_id = eh.id
    WHERE kh.konaklama_id = p_konaklama_id;

    SELECT COALESCE(SUM(tutar), 0) INTO v_on_odeme
    FROM odemeler
    WHERE rezervasyon_id = v_rez_id AND durum = 'odendi';

    p_genel_toplam := GREATEST(p_oda_tutari + p_hizmet_tutari - v_on_odeme, 0);
END;
$$ LANGUAGE plpgsql;

CREATE OR REPLACE FUNCTION sp_aylik_rapor(p_yil INT, p_ay INT)
RETURNS TABLE (toplam_rezervasyon BIGINT, toplam_gelir NUMERIC, doluluk_orani NUMERIC) AS $$
DECLARE
    v_toplam_oda INT; v_ay_gun_sayisi INT; v_dolu_oda_gece BIGINT; v_ay_baslangic DATE; v_ay_bitis DATE;
BEGIN
    v_ay_baslangic := MAKE_DATE(p_yil, p_ay, 1);
    v_ay_bitis := (v_ay_baslangic + INTERVAL '1 month' - INTERVAL '1 day')::DATE;
    v_ay_gun_sayisi := EXTRACT(DAY FROM v_ay_bitis);

    SELECT COUNT(*) INTO v_toplam_oda FROM Oda WHERE durum <> 'bakimda';
    SELECT COUNT(*) INTO toplam_rezervasyon FROM Rezervasyon WHERE durum IN ('onayli', 'aktif', 'tamamlandi') AND (giris_tarihi <= v_ay_bitis AND cikis_tarihi >= v_ay_baslangic);

    SELECT
        COALESCE((
            SELECT SUM(tutar) FROM Odeme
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

    SELECT COALESCE(SUM(LEAST(cikis_tarihi, v_ay_bitis + 1) - GREATEST(giris_tarihi, v_ay_baslangic)), 0) INTO v_dolu_oda_gece FROM Rezervasyon WHERE durum IN ('onayli', 'aktif', 'tamamlandi') AND (giris_tarihi <= v_ay_bitis AND cikis_tarihi >= v_ay_baslangic);

    IF (v_toplam_oda * v_ay_gun_sayisi) > 0 THEN
        doluluk_orani := ROUND((v_dolu_oda_gece::NUMERIC / (v_toplam_oda * v_ay_gun_sayisi)::NUMERIC) * 100, 2);
    ELSE
        doluluk_orani := 0.00;
    END IF;
    RETURN NEXT;
END;
$$ LANGUAGE plpgsql;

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
FROM Rezervasyon r
JOIN Misafir m ON r.misafir_id = m.id
JOIN Oda o ON r.oda_id = o.id
LEFT JOIN Konaklama k ON k.rezervasyon_id = r.id
WHERE r.giris_tarihi = CURRENT_DATE
   OR r.cikis_tarihi = CURRENT_DATE
   OR k.gercek_giris::DATE = CURRENT_DATE
   OR k.gercek_cikis::DATE = CURRENT_DATE;

CREATE OR REPLACE VIEW vw_oda_temizlik_durumu AS
SELECT DISTINCT ON (o.id)
    o.id AS oda_id,
    o.oda_numarasi,
    o.kat,
    ot.tip_adi,
    o.durum AS guncel_durum,
    t.tarih AS son_temizlik_tarihi,
    p.ad || ' ' || p.soyad AS son_temizleyen_personel
FROM Oda o
JOIN OdaTipi ot ON o.oda_tipi_id = ot.id
LEFT JOIN TemizlikKaydi t ON o.id = t.oda_id AND t.durum = 'tamamlandi'
LEFT JOIN Personel p ON t.personel_id = p.id
ORDER BY o.id, t.tarih DESC NULLS LAST;

-- 5. İNDEKSLER
CREATE INDEX IF NOT EXISTS idx_rezervasyon_tarihler ON Rezervasyon (giris_tarihi, cikis_tarihi);
CREATE INDEX IF NOT EXISTS idx_rezervasyon_oda ON Rezervasyon (oda_id);
CREATE INDEX IF NOT EXISTS idx_oda_numarasi ON Oda (oda_numarasi);
CREATE INDEX IF NOT EXISTS idx_misafir_eposta ON Misafir (eposta);

-- 6. ÖRNEK TEST VERİLERİ (20 Oda, 50 Misafir, 200 Rezervasyon)
INSERT INTO OdaTipi (tip_adi, kapasite, aciklama, temel_fiyat) VALUES
('Standart', 2, 'Çift kişilik standart oda', 1500.00),
('Deluxe', 3, 'Geniş balkonlu ve deniz manzaralı deluxe oda', 2500.00),
('Suit', 4, 'Oturma odalı lüks suit', 4500.00),
('Aile Odası', 4, 'Geniş aileler için bağlantılı ferah oda', 3200.00),
('Engelli Odası', 2, 'Engelsiz erişime tam uyumlu konforlu oda', 1500.00)
ON CONFLICT (tip_adi) DO NOTHING;

INSERT INTO SezonFiyati (oda_tipi_id, baslangic_tarihi, bitis_tarihi, gecelik_fiyat)
SELECT v.oda_tipi_id, v.baslangic_tarihi, v.bitis_tarihi, v.gecelik_fiyat
FROM (VALUES
    (1, DATE '2026-06-01', DATE '2026-08-31', 2200.00),
    (2, DATE '2026-06-01', DATE '2026-08-31', 3500.00),
    (3, DATE '2026-06-01', DATE '2026-08-31', 6000.00)
) AS v(oda_tipi_id, baslangic_tarihi, bitis_tarihi, gecelik_fiyat)
WHERE NOT EXISTS (
    SELECT 1 FROM SezonFiyati s
    WHERE s.oda_tipi_id = v.oda_tipi_id
      AND v.baslangic_tarihi <= s.bitis_tarihi
      AND v.bitis_tarihi >= s.baslangic_tarihi
);

INSERT INTO Oda (oda_numarasi, kat, oda_tipi_id, durum)
SELECT 
    (kat * 100 + oda_sira)::VARCHAR, kat,
    CASE WHEN oda_sira <= 2 THEN 1 WHEN oda_sira <= 4 THEN 2 ELSE 3 END, 'bos'
FROM generate_series(1, 4) AS kat
CROSS JOIN generate_series(1, 5) AS oda_sira
ON CONFLICT (oda_numarasi) DO NOTHING;

INSERT INTO Personel (ad, soyad, gorev, ise_giris_tarihi)
SELECT v.ad, v.soyad, v.gorev, v.ise_giris_tarihi
FROM (VALUES
    ('Ahmet', 'Yılmaz', 'resepsiyon', DATE '2024-01-15'),
    ('Ayşe', 'Demir', 'resepsiyon', DATE '2024-03-01'),
    ('Mehmet', 'Kaya', 'kat_gorevlisi', DATE '2024-02-10'),
    ('Fatma', 'Çelik', 'kat_gorevlisi', DATE '2024-02-15'),
    ('Zeynep', 'Öztürk', 'yonetici', DATE '2023-11-01')
) AS v(ad, soyad, gorev, ise_giris_tarihi)
WHERE NOT EXISTS (SELECT 1 FROM Personel p WHERE p.ad = v.ad AND p.soyad = v.soyad);

INSERT INTO EkHizmet (hizmet_adi, birim_fiyat, aciklama) VALUES
('Spa', 500.00, 'Sauna, buhar odası ve spa alanı girişi'),
('Masaj', 650.00, 'Profesyonel aromaterapi / İsveç masajı'),
('Spa + Masaj Paketi', 950.00, 'Tam kapsamlı spa ve 60 dk masaj paketi'),
('Oda Servisi', 200.00, '7/24 odaya yiyecek & içecek servisi'),
('Ek Yatak', 500.00, 'Odaya ek konforlu yatak kurulumu'),
('Geç Çıkış Ücreti', 400.00, '16:00''a kadar geç çıkış imkanı'),
('Minibar', 250.00, 'Minibar içecek ve atıştırmalık paketi'),
('Transfer Hizmeti', 600.00, 'Havalimanı / şehir içi VIP transfer')
ON CONFLICT DO NOTHING;

INSERT INTO Misafir (ad, soyad, kimlik_no, telefon, eposta, dogum_tarihi)
SELECT 
    'Misafir_' || i, 'Soyad_' || i,
    LPAD((10000000000 + i)::TEXT, 11, '0'),
    '0555' || LPAD(i::TEXT, 7, '0'),
    'misafir' || i || '@hoteltest.com',
    DATE '1980-01-01' + (i * 150 * INTERVAL '1 day')::INTERVAL
FROM generate_series(1, 50) AS i
ON CONFLICT (kimlik_no) DO NOTHING;

INSERT INTO Rezervasyon (misafir_id, oda_id, giris_tarihi, cikis_tarihi, kisi_sayisi, durum)
SELECT 
    ((b * 20 + o - 1) % 50) + 1, o,
    DATE '2026-01-01' + ((b * 15) * INTERVAL '1 day')::INTERVAL,
    DATE '2026-01-01' + ((b * 15 + 4) * INTERVAL '1 day')::INTERVAL,
    ((o % 3) + 1),
    CASE WHEN b < 7 THEN 'tamamlandi' WHEN b = 7 THEN 'onayli' ELSE 'beklemede' END
FROM generate_series(0, 9) AS b
CROSS JOIN generate_series(1, 20) AS o
WHERE NOT EXISTS (SELECT 1 FROM Rezervasyon)
ORDER BY b, o;

-- 1. Rezervasyon tablosuna toplam_tutar (backend uyumu), erken giriş/geç çıkış ve özel not
ALTER TABLE Rezervasyon
    ADD COLUMN IF NOT EXISTS toplam_tutar NUMERIC(10, 2) DEFAULT 0,
    ADD COLUMN IF NOT EXISTS erken_giris_talebi BOOLEAN DEFAULT FALSE,
    ADD COLUMN IF NOT EXISTS gec_cikis_talebi BOOLEAN DEFAULT FALSE,
    ADD COLUMN IF NOT EXISTS ozel_not TEXT;

-- 2. Ödeme tablosuna açıklama, iade bayrağı ve havale/büyük-küçük harf desteği
ALTER TABLE Odeme
    ADD COLUMN IF NOT EXISTS aciklama VARCHAR(255),
    ADD COLUMN IF NOT EXISTS iade_mi BOOLEAN DEFAULT FALSE;

ALTER TABLE Odeme DROP CONSTRAINT IF EXISTS odeme_odeme_turu_check;
ALTER TABLE Odeme ADD CONSTRAINT odeme_odeme_turu_check
    CHECK (LOWER(odeme_turu) IN ('nakit', 'kart', 'havale', 'eft'));

-- 3. Ek hizmetler yukarıdaki standart liste ile tanımlanmıştır.

-- 4. Vardiya ve Kasa Takibi tablosu
CREATE TABLE IF NOT EXISTS vardiya_kaydi (
    id SERIAL PRIMARY KEY,
    personel_id INT REFERENCES Personel(id),
    baslangic_zamani TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    bitis_zamani TIMESTAMP,
    nakit_toplam NUMERIC(10, 2) DEFAULT 0,
    kart_toplam NUMERIC(10, 2) DEFAULT 0,
    havale_toplam NUMERIC(10, 2) DEFAULT 0,
    durum VARCHAR(20) DEFAULT 'ACIK' CHECK (durum IN ('ACIK', 'KAPALI')),
    notlar TEXT
);

-- 5. Genişletilmiş Kolonlar (Mevcut veritabanları için idempotent güncelleme)
ALTER TABLE Oda
    ADD COLUMN IF NOT EXISTS metrekare INT DEFAULT 32,
    ADD COLUMN IF NOT EXISTS yatak_tipi VARCHAR(60) DEFAULT 'Çift Kişilik Yatak',
    ADD COLUMN IF NOT EXISTS manzara VARCHAR(100) DEFAULT 'Şehir Manzarası',
    ADD COLUMN IF NOT EXISTS aciklama TEXT;

ALTER TABLE Personel
    ADD COLUMN IF NOT EXISTS telefon VARCHAR(20),
    ADD COLUMN IF NOT EXISTS vardiya VARCHAR(50) DEFAULT '08:00 - 16:00',
    ADD COLUMN IF NOT EXISTS maas NUMERIC(10, 2) DEFAULT 28000.00,
    ADD COLUMN IF NOT EXISTS aktif BOOLEAN DEFAULT TRUE;

ALTER TABLE Personel DROP CONSTRAINT IF EXISTS personel_gorev_check;
ALTER TABLE Personel ADD CONSTRAINT personel_gorev_check
    CHECK (gorev IN ('resepsiyon', 'kat_gorevlisi', 'temizlik', 'teknik', 'mutfak', 'yonetici'));

ALTER TABLE Rezervasyon DROP CONSTRAINT IF EXISTS rezervasyon_durum_check;
ALTER TABLE Rezervasyon ADD CONSTRAINT rezervasyon_durum_check
    CHECK (durum IN ('beklemede', 'onayli', 'aktif', 'iptal', 'tamamlandi'));

ALTER TABLE Misafir
    ADD COLUMN IF NOT EXISTS sadakat_puani INT DEFAULT 0,
    ADD COLUMN IF NOT EXISTS crm_notu TEXT,
    ADD COLUMN IF NOT EXISTS kara_liste BOOLEAN DEFAULT FALSE,
    ADD COLUMN IF NOT EXISTS adres TEXT,
    ADD COLUMN IF NOT EXISTS kvkk_onay BOOLEAN DEFAULT FALSE,
    ADD COLUMN IF NOT EXISTS kvkk_onay_tarihi TIMESTAMP,
    ADD COLUMN IF NOT EXISTS kvkk_versiyon VARCHAR(20),
    ADD COLUMN IF NOT EXISTS anonimlestirildi BOOLEAN DEFAULT FALSE;

ALTER TABLE EkHizmet
    ADD COLUMN IF NOT EXISTS aciklama TEXT;

-- 6. Eksik Uygulama Tabloları (Görseller, Olanaklar, Değerlendirmeler, Kampanyalar, Operasyon, Audit)
CREATE TABLE IF NOT EXISTS oda_gorselleri (
    id SERIAL PRIMARY KEY,
    oda_id INT NOT NULL REFERENCES Oda(id) ON DELETE CASCADE,
    url VARCHAR(500) NOT NULL,
    kategori VARCHAR(50) NOT NULL DEFAULT 'genel_gorunum',
    sira INT NOT NULL DEFAULT 1
);

CREATE TABLE IF NOT EXISTS olanaklar (
    id SERIAL PRIMARY KEY,
    ad VARCHAR(100) UNIQUE NOT NULL,
    ikon VARCHAR(20) DEFAULT '✓'
);

CREATE TABLE IF NOT EXISTS oda_olanaklari (
    oda_id INT NOT NULL REFERENCES Oda(id) ON DELETE CASCADE,
    olanak_id INT NOT NULL REFERENCES olanaklar(id) ON DELETE CASCADE,
    PRIMARY KEY (oda_id, olanak_id)
);

CREATE TABLE IF NOT EXISTS degerlendirmeler (
    id SERIAL PRIMARY KEY,
    kullanici_adi VARCHAR(100) NOT NULL,
    oda_numarasi VARCHAR(20),
    oda_id INT REFERENCES Oda(id) ON DELETE SET NULL,
    rezervasyon_id INT REFERENCES Rezervasyon(id) ON DELETE SET NULL,
    puan INT NOT NULL CHECK (puan BETWEEN 1 AND 5),
    yorum TEXT NOT NULL,
    yonetici_yaniti TEXT,
    gorunur BOOLEAN NOT NULL DEFAULT TRUE,
    tarih TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS audit_logs (
    id SERIAL PRIMARY KEY,
    kim VARCHAR(100) NOT NULL,
    ne_yapti VARCHAR(100) NOT NULL,
    detay TEXT,
    ne_zaman TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS kampanyalar (
    id SERIAL PRIMARY KEY,
    kod VARCHAR(50) UNIQUE NOT NULL,
    aciklama VARCHAR(255) NOT NULL,
    indirim_orani INT NOT NULL CHECK (indirim_orani BETWEEN 1 AND 90),
    aktif BOOLEAN NOT NULL DEFAULT TRUE
);

CREATE TABLE IF NOT EXISTS odemeler (
    id SERIAL PRIMARY KEY,
    rezervasyon_id INT NOT NULL REFERENCES Rezervasyon(id) ON DELETE RESTRICT,
    tutar NUMERIC(10, 2) NOT NULL CHECK (tutar > 0),
    yontem VARCHAR(50) NOT NULL,
    durum VARCHAR(30) NOT NULL DEFAULT 'odendi',
    fatura_no VARCHAR(50) UNIQUE NOT NULL,
    odeme_tarihi TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS eposta_bildirimleri (
    id SERIAL PRIMARY KEY,
    alici_eposta VARCHAR(150) NOT NULL,
    konu VARCHAR(255) NOT NULL,
    icerik TEXT NOT NULL,
    durum VARCHAR(30) NOT NULL DEFAULT 'KAYDEDILDI',
    hata_mesaji TEXT,
    olusturma_tarihi TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS rezervasyon_ek_hizmet (
    id SERIAL PRIMARY KEY,
    rezervasyon_id INT NOT NULL REFERENCES Rezervasyon(id) ON DELETE CASCADE,
    ek_hizmet_id INT NOT NULL REFERENCES EkHizmet(id),
    adet INT NOT NULL DEFAULT 1 CHECK (adet > 0),
    toplam_tutar NUMERIC(10, 2) NOT NULL CHECK (toplam_tutar >= 0)
);

CREATE TABLE IF NOT EXISTS temizlik_gorevleri (
    id SERIAL PRIMARY KEY,
    oda_id INT NOT NULL REFERENCES Oda(id) ON DELETE CASCADE,
    personel_id INT REFERENCES Personel(id) ON DELETE SET NULL,
    durum VARCHAR(30) NOT NULL DEFAULT 'devam_ediyor',
    notlar TEXT,
    tarih TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS ariza_talepleri (
    id SERIAL PRIMARY KEY,
    oda_id INT NOT NULL REFERENCES Oda(id) ON DELETE CASCADE,
    personel_id INT REFERENCES Personel(id) ON DELETE SET NULL,
    aciklama TEXT NOT NULL,
    oncelik VARCHAR(20) NOT NULL DEFAULT 'orta',
    durum VARCHAR(20) NOT NULL DEFAULT 'acik',
    tarih TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

ALTER TABLE ariza_talepleri
    ADD COLUMN IF NOT EXISTS personel_id INT REFERENCES Personel(id) ON DELETE SET NULL;

CREATE TABLE IF NOT EXISTS stok_kalemleri (
    id SERIAL PRIMARY KEY,
    urun_adi VARCHAR(100) UNIQUE NOT NULL,
    kategori VARCHAR(50) NOT NULL,
    miktar INT NOT NULL DEFAULT 0 CHECK (miktar >= 0),
    kritik_esik INT NOT NULL DEFAULT 10
);

-- 7. Örnek Olanaklar, Kampanyalar ve Stok Verileri
INSERT INTO olanaklar (ad, ikon) VALUES
('Ücretsiz Wi-Fi', '📶'),
('Klima', '❄️'),
('Akıllı TV', '📺'),
('Minibar', '🥤'),
('Özel Balkon', '🌅'),
('Kasa', '🔒'),
('Kahve Makinesi', '☕'),
('Saç Kurutma Makinesi', '💨'),
('7/24 Oda Servisi', '🛎️'),
('Çalışma Masası', '💻')
ON CONFLICT (ad) DO NOTHING;

INSERT INTO oda_olanaklari (oda_id, olanak_id)
SELECT o.id, ol.id FROM Oda o CROSS JOIN olanaklar ol
ON CONFLICT DO NOTHING;

INSERT INTO kampanyalar (kod, aciklama, indirim_orani, aktif) VALUES
('HOSGELDIN10', 'İlk rezervasyona özel %10 hoş geldin indirimi', 10, true),
('ERKEN20', 'Erken rezervasyon %20 indirim kampanyası', 20, true)
ON CONFLICT (kod) DO NOTHING;

INSERT INTO stok_kalemleri (urun_adi, kategori, miktar, kritik_esik) VALUES
('Minibar Su (0.5L)', 'Minibar', 120, 25),
('Minibar Maden Suyu', 'Minibar', 90, 20),
('Minibar Kola (330ml)', 'Minibar', 75, 20),
('Minibar Meyve Suyu', 'Minibar', 70, 15),
('Minibar Enerji İçeceği', 'Minibar', 45, 10),
('Minibar Çikolata & Atıştırmalık', 'Minibar', 65, 15),
('Minibar Kuruyemiş Paketi', 'Minibar', 55, 15),
('Kahve Kapsülü', 'İçecek', 100, 25),
('Bitki Çayı Çeşitleri', 'İçecek', 110, 25),
('Banyo Havlusu', 'Tekstil', 80, 20),
('El & Yüz Havlusu', 'Tekstil', 100, 25),
('Bornoz', 'Tekstil', 40, 10),
('Nevresim Takımı', 'Tekstil', 60, 15),
('Şampuan & Duş Jeli Seti', 'Buklet', 150, 30),
('Diş Fırçası & Macun Seti', 'Buklet', 120, 25),
('Tek Kullanımlık Terlik', 'Buklet', 100, 20),
('Sabun & Bakım Kiti', 'Buklet', 140, 30)
ON CONFLICT (urun_adi) DO NOTHING;


