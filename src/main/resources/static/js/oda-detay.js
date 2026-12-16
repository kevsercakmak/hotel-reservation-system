let token = localStorage.getItem("jwt_token") || "";
let currentUser = localStorage.getItem("jwt_user") || "";
let misafirId = localStorage.getItem("jwt_misafir_id") || "1";

let odaData = null;
let aktifGorseller = [];
let aktifIndex = 0;
let takvimTarih = new Date();

const KATEGORI_ADLARI = {
    genel_gorunum: "Genel Görünüm",
    yatak_odasi: "Yatak Odası",
    banyo: "Banyo",
    lavabo: "Lavabo",
    balkon_manzara: "Balkon & Manzara",
    giris: "Oda Girişi"
};

document.addEventListener("DOMContentLoaded", () => {
    const authBox = document.getElementById("authStatus");
    if (token) {
        authBox.innerHTML = `<span style="color:#d4af37;font-size:0.88rem;">● ${currentUser}</span>`;
    } else {
        authBox.innerHTML = `<button class="btn-outline" onclick="window.location.href='/'">Giriş Yap / Kayıt Ol</button>`;
    }

    const today = new Date();
    const out = new Date(today);
    out.setDate(out.getDate() + 2);
    document.getElementById("detayGiris").value = today.toISOString().split("T")[0];
    document.getElementById("detayCikis").value = out.toISOString().split("T")[0];

    const pathParts = window.location.pathname.split("/");
    const urlParams = new URLSearchParams(window.location.search);
    const odaId = urlParams.get("id") || pathParts[pathParts.length - 1];

    if (odaId && !isNaN(odaId)) {
        odaDetayYukle(odaId);
    }
});

function showToast(msg, isError = false) {
    const t = document.getElementById("toast");
    t.textContent = msg;
    t.style.borderLeftColor = isError ? "#dc2626" : "#d4af37";
    t.classList.remove("hidden");
    setTimeout(() => t.classList.add("hidden"), 4000);
}

async function odaDetayYukle(id) {
    try {
        const res = await fetch(`/api/odalar/${id}/detay`);
        if (!res.ok) throw new Error("Oda bilgileri alınamadı.");
        odaData = await res.json();

        document.title = `Oda ${odaData.odaNumarasi} (${odaData.tipAdi}) | Grand Aurelia`;
        document.getElementById("odaBaslik").textContent = `Oda ${odaData.odaNumarasi} — ${odaData.tipAdi}`;
        document.getElementById("odaAltBaslik").textContent = `${odaData.kat}. Kat • ${odaData.manzara} • ${odaData.metrekare} m²`;
        document.getElementById("gecelikFiyatYazi").innerHTML = `${odaData.temelFiyat} ₺ <small style="font-size:0.8rem;font-weight:400;">/ gece</small>`;
        document.getElementById("odaAciklama").textContent = odaData.aciklama;

        const durumBadge = document.getElementById("odaDurumRozet");
        durumBadge.textContent = odaData.durum === "bos" ? "Müsait" : odaData.durum;
        durumBadge.className = "status-pill " + (odaData.durum === "bos" ? "status-bos" : "status-dolu");

        document.getElementById("odaOzellikKutusu").innerHTML = `
            <div class="spec-box"><span>Alan</span><strong>${odaData.metrekare} m²</strong></div>
            <div class="spec-box"><span>Yatak Tipi</span><strong>${odaData.yatakTipi}</strong></div>
            <div class="spec-box"><span>Kapasite</span><strong>Maks. ${odaData.kapasite} Kişi</strong></div>
            <div class="spec-box"><span>Manzara</span><strong>${odaData.manzara}</strong></div>
            <div class="spec-box"><span>Kat</span><strong>${odaData.kat}. Kat</strong></div>
        `;

        document.getElementById("odaOlanakListesi").innerHTML = (odaData.olanaklar || []).map(ol =>
            `<span class="amenity-tag" style="font-size:0.84rem;padding:0.35rem 0.75rem;">${ol.ikon} ${ol.ad}</span>`
        ).join("");

        aktifGorseller = odaData.gorseller || [];
        galeriRender();
        takvimRender();
        yorumlarRender();
        tutarHesapla();
    } catch (err) {
        showToast(err.message, true);
    }
}

function kategoriFiltrele(kat, btn) {
    document.querySelectorAll(".cat-btn").forEach(b => b.classList.remove("active"));
    if (btn) btn.classList.add("active");

    if (kat === "ALL") {
        aktifGorseller = odaData.gorseller || [];
    } else {
        aktifGorseller = (odaData.gorseller || []).filter(g => g.kategori === kat);
    }
    aktifIndex = 0;
    galeriRender();
}

function galeriRender() {
    const anaImg = document.getElementById("anaGorsel");
    const etiket = document.getElementById("gorselEtiket");
    const strip = document.getElementById("kucukResimler");

    if (!aktifGorseller.length) {
        anaImg.src = "https://images.unsplash.com/photo-1618773928121-c32242e63f39?auto=format&fit=crop&w=1000&q=80";
        etiket.textContent = "Görsel bulunamadı";
        strip.innerHTML = "";
        return;
    }

    const secili = aktifGorseller[aktifIndex] || aktifGorseller[0];
    anaImg.src = secili.url;
    etiket.textContent = `${KATEGORI_ADLARI[secili.kategori] || secili.kategori} — Büyütmek için tıklayın 🔍`;

    strip.innerHTML = aktifGorseller.map((g, idx) => `
        <div class="thumb-item ${idx === aktifIndex ? 'active' : ''}" onclick="gorselSec(${idx})">
            <img src="${g.url}" alt="${g.kategori}">
        </div>
    `).join("");
}

function gorselSec(idx) {
    aktifIndex = idx;
    galeriRender();
}

function lightboxAc() {
    if (!aktifGorseller.length) return;
    document.getElementById("lightboxModal").classList.remove("hidden");
    lbGuncelle();
}
function lightboxKapat() { document.getElementById("lightboxModal").classList.add("hidden"); }
function lbGez(yon) {
    aktifIndex = (aktifIndex + yon + aktifGorseller.length) % aktifGorseller.length;
    galeriRender();
    lbGuncelle();
}
function lbGuncelle() {
    const g = aktifGorseller[aktifIndex];
    document.getElementById("lbResim").src = g.url;
    document.getElementById("lbBilgi").textContent = `${KATEGORI_ADLARI[g.kategori] || g.kategori} (${aktifIndex + 1} / ${aktifGorseller.length})`;
}

function ayDegistir(fark) {
    takvimTarih.setMonth(takvimTarih.getMonth() + fark);
    takvimRender();
}

function takvimRender() {
    const yil = takvimTarih.getFullYear();
    const ay = takvimTarih.getMonth();
    const aylar = ["Ocak", "Şubat", "Mart", "Nisan", "Mayıs", "Haziran", "Temmuz", "Ağustos", "Eylül", "Ekim", "Kasım", "Aralık"];
    document.getElementById("takvimAyBaslik").textContent = `${aylar[ay]} ${yil} Müsaitlik`;

    const ilkGun = (new Date(yil, ay, 1).getDay() + 6) % 7;
    const gunSayisi = new Date(yil, ay + 1, 0).getDate();
    const gunAdlari = ["Pzt", "Sal", "Çar", "Per", "Cum", "Cmt", "Paz"];

    let html = gunAdlari.map(g => `<div class="cal-day-name">${g}</div>`).join("");
    for (let i = 0; i < ilkGun; i++) html += `<div class="cal-cell empty"></div>`;

    for (let d = 1; d <= gunSayisi; d++) {
        const tarihStr = `${yil}-${String(ay + 1).padStart(2, '0')}-${String(d).padStart(2, '0')}`;
        const doluMu = (odaData.doluTarihler || []).some(r => tarihStr >= r.giris && tarihStr < r.cikis);
        html += `<div class="cal-cell ${doluMu ? 'busy' : ''}">${d}</div>`;
    }
    document.getElementById("musaitlikTakvimi").innerHTML = html;
}

function yorumlarRender() {
    const yorumlar = odaData.yorumlar || [];
    document.getElementById("yorumSayisiRozet").textContent = `${yorumlar.length} Yorum`;
    document.getElementById("odaPuanRozet").textContent = yorumlar.length
        ? `★ ${odaData.ortalamaPuan} / 5.0 (${yorumlar.length} Değerlendirme)`
        : "★ Henüz Puanlanmadı";

    const box = document.getElementById("odaYorumlariListesi");
    if (!yorumlar.length) {
        box.innerHTML = `<p class="muted">Bu oda için henüz yorum yapılmamış.</p>`;
        return;
    }

    box.innerHTML = yorumlar.map(y => `
        <div class="review-item">
            <div class="review-head">
                <strong>${y.kullaniciAdi}</strong>
                <span class="stars">${"★".repeat(y.puan)}${"☆".repeat(5 - y.puan)}</span>
            </div>
            <p style="font-size:0.88rem;color:#334155;">${y.yorum}</p>
            ${y.yoneticiYaniti ? `<div style="margin-top:0.5rem;padding:0.5rem;background:#e2e8f0;border-radius:6px;font-size:0.82rem;"><strong>Otel Yanıtı:</strong> ${y.yoneticiYaniti}</div>` : ''}
        </div>
    `).join("");
}

function tutarHesapla() {
    if (!odaData) return;
    const g = new Date(document.getElementById("detayGiris").value);
    const c = new Date(document.getElementById("detayCikis").value);
    const gece = Math.max(1, Math.round((c - g) / (1000 * 60 * 60 * 24)));
    const toplam = gece * odaData.temelFiyat;
    document.getElementById("fiyatHesapKutusu").innerHTML = `
        <strong>Konaklama Süresi:</strong> ${gece} Gece<br>
        <strong>Toplam Tutar:</strong> <span style="font-size:1.1rem;font-weight:700;color:var(--navy);">${toplam} ₺</span>
    `;
}

async function detaydanRezerveEt(e) {
    e.preventDefault();
    if (!token) {
        showToast("Rezervasyon yapmak için ana sayfadan giriş yapmalısınız.", true);
        setTimeout(() => window.location.href = "/", 1400);
        return;
    }

    const payload = {
        misafirId: parseInt(misafirId) || 1,
        odaId: odaData.id,
        girisTarihi: document.getElementById("detayGiris").value,
        cikisTarihi: document.getElementById("detayCikis").value,
        kisiSayisi: parseInt(document.getElementById("detayKisi").value)
    };

    try {
        const res = await fetch("/api/rezervasyonlar", {
            method: "POST",
            headers: { "Content-Type": "application/json", "Authorization": "Bearer " + token },
            body: JSON.stringify(payload)
        });
        const data = await res.json();
        if (!res.ok) throw new Error(data.message || "Rezervasyon oluşturulamadı.");

        showToast("Rezervasyonunuz oluşturuldu! (Rez No: #" + data.id + ")");
        odaDetayYukle(odaData.id);
    } catch (err) {
        showToast(err.message, true);
    }
}

let ekHizmetListesi = [];

async function ekHizmetleriYukle() {
    try {
        const res = await fetch("/api/ek-hizmetler");
        ekHizmetListesi = await res.json();
        const box = document.getElementById("ekHizmetSecimKutusu");
        if (!box) return;
        box.innerHTML = ekHizmetListesi.map(h => `
            <label style="display:flex;align-items:center;justify-content:space-between;font-weight:400;cursor:pointer;">
                <span><input type="checkbox" class="ek-hizmet-cb" value="${h.id}" data-fiyat="${h.fiyat}" onchange="tutarHesapla()" style="width:auto;margin-right:6px;"> ${h.ad}</span>
                <strong>+${h.fiyat} ₺</strong>
            </label>
        `).join("");
    } catch (e) {}
}

document.addEventListener("DOMContentLoaded", ekHizmetleriYukle);

tutarHesapla = function() {
    if (!odaData) return;
    const g = new Date(document.getElementById("detayGiris").value);
    const c = new Date(document.getElementById("detayCikis").value);
    const gece = Math.max(1, Math.round((c - g) / (1000 * 60 * 60 * 24)));
    let ekTutar = 0;
    document.querySelectorAll(".ek-hizmet-cb:checked").forEach(cb => {
        ekTutar += parseFloat(cb.dataset.fiyat || "0");
    });
    const odaToplam = gece * odaData.temelFiyat;
    const genelToplam = odaToplam + ekTutar;
    document.getElementById("fiyatHesapKutusu").innerHTML = `
        <strong>Konaklama (${gece} Gece):</strong> ${odaToplam} ₺<br>
        <strong>Ek Hizmetler:</strong> ${ekTutar} ₺<br>
        <strong>Genel Toplam:</strong> <span style="font-size:1.12rem;font-weight:800;color:var(--navy);">${genelToplam} ₺</span>
    `;
};

detaydanRezerveEt = async function(e) {
    e.preventDefault();
    if (!token) {
        showToast("Rezervasyon yapmak için ana sayfadan giriş yapmalısınız.", true);
        setTimeout(() => window.location.href = "/", 1400);
        return;
    }

    const seciliHizmetler = [];
    document.querySelectorAll(".ek-hizmet-cb:checked").forEach(cb => seciliHizmetler.push(parseInt(cb.value)));

    const payload = {
        misafirId: parseInt(misafirId) || 1,
        odaId: odaData.id,
        girisTarihi: document.getElementById("detayGiris").value,
        cikisTarihi: document.getElementById("detayCikis").value,
        kisiSayisi: parseInt(document.getElementById("detayKisi").value),
        ekHizmetIds: seciliHizmetler
    };

    try {
        const res = await fetch("/api/rezervasyonlar/detayli", {
            method: "POST",
            headers: { "Content-Type": "application/json", "Authorization": "Bearer " + token },
            body: JSON.stringify(payload)
        });
        const data = await res.json();
        if (!res.ok) throw new Error(data.message || "Rezervasyon oluşturulamadı.");

        showToast(`Rezervasyon onaylandı! (No: #${data.id} • Toplam: ${data.toplamTutar} ₺)`);
        odaDetayYukle(odaData.id);
    } catch (err) {
        showToast(err.message, true);
    }
};

let ekHizmetListesi = [];

async function ekHizmetleriYukle() {
    try {
        const res = await fetch("/api/ek-hizmetler");
        ekHizmetListesi = await res.json();
        const box = document.getElementById("ekHizmetSecimKutusu");
        if (!box) return;
        box.innerHTML = ekHizmetListesi.map(h => `
            <label style="display:flex;align-items:center;justify-content:space-between;font-weight:400;cursor:pointer;">
                <span><input type="checkbox" class="ek-hizmet-cb" value="${h.id}" data-fiyat="${h.fiyat}" onchange="tutarHesapla()" style="width:auto;margin-right:6px;"> ${h.ad}</span>
                <strong>+${h.fiyat} ₺</strong>
            </label>
        `).join("");
    } catch (e) {}
}

document.addEventListener("DOMContentLoaded", ekHizmetleriYukle);

tutarHesapla = function() {
    if (!odaData) return;
    const g = new Date(document.getElementById("detayGiris").value);
    const c = new Date(document.getElementById("detayCikis").value);
    const gece = Math.max(1, Math.round((c - g) / (1000 * 60 * 60 * 24)));
    let ekTutar = 0;
    document.querySelectorAll(".ek-hizmet-cb:checked").forEach(cb => {
        ekTutar += parseFloat(cb.dataset.fiyat || "0");
    });
    const odaToplam = gece * odaData.temelFiyat;
    const genelToplam = odaToplam + ekTutar;
    document.getElementById("fiyatHesapKutusu").innerHTML = `
        <strong>Konaklama (${gece} Gece):</strong> ${odaToplam} ₺<br>
        <strong>Ek Hizmetler:</strong> ${ekTutar} ₺<br>
        <strong>Genel Toplam:</strong> <span style="font-size:1.12rem;font-weight:800;color:var(--navy);">${genelToplam} ₺</span>
    `;
};

detaydanRezerveEt = async function(e) {
    e.preventDefault();
    if (!token) {
        showToast("Rezervasyon yapmak için ana sayfadan giriş yapmalısınız.", true);
        setTimeout(() => window.location.href = "/", 1400);
        return;
    }

    const seciliHizmetler = [];
    document.querySelectorAll(".ek-hizmet-cb:checked").forEach(cb => seciliHizmetler.push(parseInt(cb.value)));

    const payload = {
        misafirId: parseInt(misafirId) || 1,
        odaId: odaData.id,
        girisTarihi: document.getElementById("detayGiris").value,
        cikisTarihi: document.getElementById("detayCikis").value,
        kisiSayisi: parseInt(document.getElementById("detayKisi").value),
        ekHizmetIds: seciliHizmetler
    };

    try {
        const res = await fetch("/api/rezervasyonlar/detayli", {
            method: "POST",
            headers: { "Content-Type": "application/json", "Authorization": "Bearer " + token },
            body: JSON.stringify(payload)
        });
        const data = await res.json();
        if (!res.ok) throw new Error(data.message || "Rezervasyon oluşturulamadı.");

        showToast(`Rezervasyon onaylandı! (No: #${data.id} • Toplam: ${data.toplamTutar} ₺)`);
        odaDetayYukle(odaData.id);
    } catch (err) {
        showToast(err.message, true);
    }
};
let ekHizmetListesi = [];

async function ekHizmetleriYukle() {
    try {
        const res = await fetch("/api/ek-hizmetler");
        ekHizmetListesi = await res.json();
        const box = document.getElementById("ekHizmetSecimKutusu");
        if (!box) return;
        box.innerHTML = ekHizmetListesi.map(h => `
            <label style="display:flex;align-items:center;justify-content:space-between;font-weight:400;cursor:pointer;">
                <span><input type="checkbox" class="ek-hizmet-cb" value="${h.id}" data-fiyat="${h.fiyat}" onchange="tutarHesapla()" style="width:auto;margin-right:6px;"> ${h.ad}</span>
                <strong>+${h.fiyat} ₺</strong>
            </label>
        `).join("");
    } catch (e) {}
}

document.addEventListener("DOMContentLoaded", ekHizmetleriYukle);

tutarHesapla = function() {
    if (!odaData) return;
    const g = new Date(document.getElementById("detayGiris").value);
    const c = new Date(document.getElementById("detayCikis").value);
    const gece = Math.max(1, Math.round((c - g) / (1000 * 60 * 60 * 24)));
    let ekTutar = 0;
    document.querySelectorAll(".ek-hizmet-cb:checked").forEach(cb => {
        ekTutar += parseFloat(cb.dataset.fiyat || "0");
    });
    const odaToplam = gece * odaData.temelFiyat;
    const genelToplam = odaToplam + ekTutar;
    document.getElementById("fiyatHesapKutusu").innerHTML = `
        <strong>Konaklama (${gece} Gece):</strong> ${odaToplam} ₺<br>
        <strong>Ek Hizmetler:</strong> ${ekTutar} ₺<br>
        <strong>Genel Toplam:</strong> <span style="font-size:1.12rem;font-weight:800;color:var(--navy);">${genelToplam} ₺</span>
    `;
};

detaydanRezerveEt = async function(e) {
    e.preventDefault();
    if (!token) {
        showToast("Rezervasyon yapmak için ana sayfadan giriş yapmalısınız.", true);
        setTimeout(() => window.location.href = "/", 1400);
        return;
    }

    const seciliHizmetler = [];
    document.querySelectorAll(".ek-hizmet-cb:checked").forEach(cb => seciliHizmetler.push(parseInt(cb.value)));

    const payload = {
        misafirId: parseInt(misafirId) || 1,
        odaId: odaData.id,
        girisTarihi: document.getElementById("detayGiris").value,
        cikisTarihi: document.getElementById("detayCikis").value,
        kisiSayisi: parseInt(document.getElementById("detayKisi").value),
        ekHizmetIds: seciliHizmetler
    };

    try {
        const res = await fetch("/api/rezervasyonlar/detayli", {
            method: "POST",
            headers: { "Content-Type": "application/json", "Authorization": "Bearer " + token },
            body: JSON.stringify(payload)
        });
        const data = await res.json();
        if (!res.ok) throw new Error(data.message || "Rezervasyon oluşturulamadı.");

        showToast(`Rezervasyon onaylandı! (No: #${data.id} • Toplam: ${data.toplamTutar} ₺)`);
        odaDetayYukle(odaData.id);
    } catch (err) {
        showToast(err.message, true);
    }
};
let aktifIndirimOrani = 0;
let sonHesaplananToplam = 0;

async function kuponUygula() {
    if (!odaData) return;
    const giris = document.getElementById("detayGiris").value;
    const cikis = document.getElementById("detayCikis").value;
    const kupon = document.getElementById("kuponKoduInput").value.trim();
    if (!kupon) return showToast("Lütfen bir kampanya kodu girin.", true);

    try {
        const res = await fetch(`/api/odalar/dinamik-fiyat?odaId=${odaData.id}&giris=${giris}&cikis=${cikis}&kuponKodu=${encodeURIComponent(kupon)}`);
        const data = await res.json();
        if (!res.ok) throw new Error(data.message || "Kupon geçersiz.");
        aktifIndirimOrani = data.indirimOrani;
        showToast(`Kupon uygulandı! %${aktifIndirimOrani} indirim kazandınız.`);
        tutarHesapla();
    } catch (err) {
        aktifIndirimOrani = 0;
        showToast(err.message, true);
        tutarHesapla();
    }
}

tutarHesapla = function() {
    if (!odaData) return;
    const g = new Date(document.getElementById("detayGiris").value);
    const c = new Date(document.getElementById("detayCikis").value);
    const gece = Math.max(1, Math.round((c - g) / (1000 * 60 * 60 * 24)));
    let ekTutar = 0;
    document.querySelectorAll(".ek-hizmet-cb:checked").forEach(cb => {
        ekTutar += parseFloat(cb.dataset.fiyat || "0");
    });
    const hamOda = gece * odaData.temelFiyat;
    const indirimTutar = Math.round((hamOda * aktifIndirimOrani) / 100);
    sonHesaplananToplam = (hamOda - indirimTutar) + ekTutar;

    document.getElementById("fiyatHesapKutusu").innerHTML = `
        <strong>Konaklama (${gece} Gece):</strong> ${hamOda} ₺<br>
        ${aktifIndirimOrani > 0 ? `<span style="color:#16a34a;"><strong>Kampanya İndirimi (%${aktifIndirimOrani}):</strong> -${indirimTutar} ₺</span><br>` : ''}
        <strong>Ek Hizmetler:</strong> ${ekTutar} ₺<br>
        <strong>Ödenecek Toplam:</strong> <span style="font-size:1.15rem;font-weight:800;color:var(--navy);">${sonHesaplananToplam} ₺</span>
    `;
};

detaydanRezerveEt = async function(e) {
    e.preventDefault();
    if (!token) {
        showToast("Rezervasyon yapmak için ana sayfadan giriş yapmalısınız.", true);
        setTimeout(() => window.location.href = "/", 1400);
        return;
    }

    const seciliHizmetler = [];
    document.querySelectorAll(".ek-hizmet-cb:checked").forEach(cb => seciliHizmetler.push(parseInt(cb.value)));

    const payload = {
        misafirId: parseInt(misafirId) || 1,
        odaId: odaData.id,
        girisTarihi: document.getElementById("detayGiris").value,
        cikisTarihi: document.getElementById("detayCikis").value,
        kisiSayisi: parseInt(document.getElementById("detayKisi").value),
        ekHizmetIds: seciliHizmetler
    };

    try {
        const res = await fetch("/api/rezervasyonlar/detayli", {
            method: "POST",
            headers: { "Content-Type": "application/json", "Authorization": "Bearer " + token },
            body: JSON.stringify(payload)
        });
        const data = await res.json();
        if (!res.ok) throw new Error(data.message || "Rezervasyon oluşturulamadı.");

        // Ödeme & Fatura oluştur
        const odemeRes = await fetch("/api/odemeler/fatura", {
            method: "POST",
            headers: { "Content-Type": "application/json", "Authorization": "Bearer " + token },
            body: JSON.stringify({
                rezervasyonId: data.id,
                tutar: sonHesaplananToplam || data.toplamTutar,
                yontem: document.getElementById("odemeYontemiSec").value
            })
        });
        const fatura = await odemeRes.json();

        showToast(`Rezervasyon & Ödeme Tamamlandı! Fatura No: ${fatura.faturaNo || '#' + data.id}`);
        odaDetayYukle(odaData.id);
    } catch (err) {
        showToast(err.message, true);
    }
};
