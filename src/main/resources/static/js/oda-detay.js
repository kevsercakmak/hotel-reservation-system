const adminGozetimToken = localStorage.getItem("admin_jwt_token") || "";
const adminGozetimRole = localStorage.getItem("admin_jwt_role") || "";
const adminGozetimUser = localStorage.getItem("admin_jwt_user") || "admin";
const adminMusteriModu = Boolean(
    adminGozetimToken &&
    adminGozetimRole.toLowerCase().includes("yonetici") &&
    sessionStorage.getItem("admin_musteri_gozetim") === "1"
);

let token = adminMusteriModu ? "" : (localStorage.getItem("guest_jwt_token") || "");
let currentUser = adminMusteriModu ? "" : (localStorage.getItem("guest_jwt_user") || "");
let misafirId = adminMusteriModu ? "" : (localStorage.getItem("guest_misafir_id") || "");

function adminPanelineDon() {
    try { sessionStorage.removeItem("admin_musteri_gozetim"); } catch (e) {}
    window.location.href = "/admin";
}

let odaData = null;
let aktifGorseller = [];
let aktifIndex = 0;
let takvimTarih = new Date();
let ekHizmetListesi = [];
let aktifIndirimOrani = 0;
let uygulananKuponKodu = "";
let sonHesaplananToplam = 0;

function escapeHtml(value) {
    if (value === null || value === undefined) return "";
    return String(value)
        .replace(/&/g, "&amp;")
        .replace(/</g, "&lt;")
        .replace(/>/g, "&gt;")
        .replace(/"/g, "&quot;")
        .replace(/'/g, "&#39;");
}

function getBugunStr() {
    const now = new Date();
    return `${now.getFullYear()}-${String(now.getMonth() + 1).padStart(2, "0")}-${String(now.getDate()).padStart(2, "0")}`;
}

function tarihleriDogrula(giris, cikis, uyariGoster = true) {
    const bugun = getBugunStr();
    if (!giris || !cikis) {
        if (uyariGoster) showToast("Lütfen giriş ve çıkış tarihlerini seçin.", true);
        return false;
    }
    if (giris < bugun) {
        if (uyariGoster) showToast("Giriş tarihi bugünden önce olamaz!", true);
        return false;
    }
    if (cikis <= giris) {
        if (uyariGoster) showToast("Çıkış tarihi giriş tarihinden sonra olmalıdır!", true);
        return false;
    }
    return true;
}

document.addEventListener("DOMContentLoaded", () => {
    const authBox = document.getElementById("authStatus");
    if (authBox) {
        if (adminMusteriModu) {
            authBox.innerHTML = `
                <div style="display:flex;align-items:center;gap:0.75rem;">
                    <span style="color:#d4af37;font-size:0.86rem;">${escapeHtml(adminGozetimUser)} (Önizleme)</span>
                    <button class="btn-gold" style="padding:0.35rem 0.75rem;font-size:0.8rem;" onclick="adminPanelineDon()">← Yönetici Paneline Dön</button>
                </div>`;
        } else if (token) {
            authBox.innerHTML = `
                <div style="display:flex;align-items:center;gap:0.75rem;">
                    <span style="color:#d4af37;font-size:0.88rem;">● ${escapeHtml(currentUser)}</span>
                    <button class="btn-outline" style="padding:0.35rem 0.75rem;font-size:0.8rem;" onclick="detayLogout()">Çıkış</button>
                </div>`;
        } else {
            authBox.innerHTML = `<button class="btn-outline" onclick="window.location.href='/'">Giriş Yap / Kayıt Ol</button>`;
        }
    }

    const today = new Date();
    const out = new Date(today);
    out.setDate(out.getDate() + 2);
    const fmtLocal = (d) => `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, "0")}-${String(d.getDate()).padStart(2, "0")}`;
    const todayStr = fmtLocal(today);
    const outStr = fmtLocal(out);
    const girisEl = document.getElementById("detayGiris");
    const cikisEl = document.getElementById("detayCikis");
    if (girisEl) { girisEl.value = todayStr; girisEl.min = todayStr; }
    if (cikisEl) { cikisEl.value = outStr; cikisEl.min = todayStr; }

    const pathParts = window.location.pathname.split("/").filter(Boolean);
    const urlParams = new URLSearchParams(window.location.search);
    const odaId = urlParams.get("id") || pathParts[pathParts.length - 1];

    if (odaId && !isNaN(odaId)) {
        odaDetayYukle(odaId);
    }

    ekHizmetleriYukle();
    odemeYontemiDegisti();
});

function kartNoFormatla(el) {
    const rakamlar = String(el.value || "").replace(/\D/g, "").slice(0, 16);
    el.value = rakamlar.replace(/(\d{4})(?=\d)/g, "$1 ").trim();
}

function kartSktFormatla(el) {
    const rakamlar = String(el.value || "").replace(/\D/g, "").slice(0, 4);
    el.value = rakamlar.length > 2 ? `${rakamlar.slice(0, 2)}/${rakamlar.slice(2)}` : rakamlar;
}

function odemeYontemiDegisti() {
    const yontem = document.getElementById("odemeYontemiSec")?.value || "kapida_odeme";
    const baslikEl = document.getElementById("odemeBilgiBaslik");
    const metinEl = document.getElementById("odemeBilgiMetni");
    const kartAlani = document.getElementById("kartBilgiAlani");
    const kartMi = (yontem === "kredi_karti" || yontem === "kapora_30");

    if (kartAlani) {
        kartAlani.classList.toggle("hidden", !kartMi);
    }
    ["kartSahibi", "kartNo", "kartSkt", "kartCvv"].forEach(id => {
        const el = document.getElementById(id);
        if (el) el.required = kartMi;
    });

    if (!baslikEl || !metinEl) return;
    if (yontem === "kapida_odeme") {
        baslikEl.textContent = "Otelde / Kapıda Ödeme";
        metinEl.textContent = "Rezervasyonunuz onaylanır; ödemenizi yalnızca otele giriş tarihinde resepsiyonda nakit veya kart ile yapabilirsiniz. Giriş tarihinden önce ödeme alınmaz.";
    } else if (yontem === "havale") {
        baslikEl.textContent = "Banka Havalesi / EFT";
        metinEl.textContent = "Ödemenizi banka havalesi / EFT ile gerçekleştirebilirsiniz. Transfer açıklamasına rezervasyon numaranızı yazınız.";
    } else if (yontem === "kapora_30") {
        const kaporaTutar = (sonHesaplananToplam * 0.30).toFixed(2);
        baslikEl.textContent = "%30 Kapora (Kart ile Ödeme)";
        metinEl.textContent = `Toplam tutarın %30'u (${kaporaTutar} ₺) kartınızdan tahsil edilir; kalan %70'i otelde ödenir.`;
    } else {
        baslikEl.textContent = "Kredi / Banka Kartı";
        metinEl.textContent = "Ödemenizi kredi veya banka kartınızla güvenle tamamlayabilirsiniz.";
    }
}

function openKvkkModal() {
    document.getElementById("kvkkModal")?.classList.remove("hidden");
}

function closeKvkkModal() {
    document.getElementById("kvkkModal")?.classList.add("hidden");
}

function detayLogout() {
    localStorage.removeItem("guest_jwt_token");
    localStorage.removeItem("guest_jwt_user");
    localStorage.removeItem("guest_jwt_role");
    localStorage.removeItem("guest_misafir_id");
    window.location.href = "/";
}

function showToast(msg, isError = false) {
    const t = document.getElementById("toast");
    if (!t) { console.warn(msg); return; }
    t.textContent = msg;
    t.style.borderLeftColor = isError ? "#dc2626" : "#d4af37";
    t.classList.remove("hidden");
    clearTimeout(t._timer);
    t._timer = setTimeout(() => t.classList.add("hidden"), 4000);
}

document.addEventListener("keydown", (e) => {
    if (e.key === "Escape") {
        lightboxKapat();
        closeKvkkModal();
    }
});

function kuponInputDegisti() {
    const val = (document.getElementById("kuponKoduInput")?.value || "").trim().toUpperCase();
    if (!val || val !== uygulananKuponKodu) {
        uygulananKuponKodu = "";
        aktifIndirimOrani = 0;
        tutarHesapla();
    }
}

async function odaDetayYukle(id) {
    try {
        const res = await fetch(`/api/odalar/${id}/detay`);
        const data = await res.json().catch(() => ({}));
        if (!res.ok) throw new Error(data.message || "Oda bilgileri alınamadı.");
        odaData = data;

        document.title = `Oda ${odaData.odaNumarasi} (${odaData.tipAdi}) | Grand Aurelia`;
        document.getElementById("odaBaslik").textContent = `Oda ${odaData.odaNumarasi} — ${odaData.tipAdi}`;
        document.getElementById("odaAltBaslik").textContent = `${odaData.kat}. Kat • ${odaData.manzara} • ${odaData.metrekare} m²`;
        const gercekGecelik = Number(odaData.guncelFiyat ?? odaData.temelFiyat ?? 0);
        const katFarki = Number(odaData.katFarki ?? 0);
        const manzaraFarki = Number(odaData.manzaraFarki ?? 0);
        document.getElementById("gecelikFiyatYazi").innerHTML = `${gercekGecelik.toFixed(0)} ₺ <small style="font-size:0.8rem;font-weight:400;">/ gece</small>` +
            `<div style="font-size:0.74rem;font-weight:400;color:var(--muted);margin-top:2px;">Taban ${Number(odaData.temelFiyat ?? 0).toFixed(0)} ₺ + Kat Farkı ${katFarki.toFixed(0)} ₺ + Cephe Farkı ${manzaraFarki.toFixed(0)} ₺</div>`;
        document.getElementById("odaAciklama").textContent = odaData.aciklama || "Modern tasarımlı, konforlu ve ferah otel odası.";

        const kisiInput = document.getElementById("detayKisi");
        if (kisiInput && odaData.kapasite) {
            kisiInput.max = odaData.kapasite;
            if (Number(kisiInput.value) > Number(odaData.kapasite)) {
                kisiInput.value = odaData.kapasite;
            }
        }

        const durumBadge = document.getElementById("odaDurumRozet");
        const dKod = String(odaData.durum || "bos").toLowerCase();
        const dEtiket = { bos: "Boş / Müsait", dolu: "Dolu", temizlikte: "Temizlikte", bakimda: "Bakımda" };
        const dSinif = ["bos", "dolu", "temizlikte", "bakimda"].includes(dKod) ? `status-${dKod}` : "status-bos";
        durumBadge.textContent = dEtiket[dKod] || odaData.durum;
        durumBadge.className = "status-pill " + dSinif;

        const rezBtn = document.getElementById("detayRezBtn");
        if (rezBtn) {
            if (dKod === "bakimda") {
                rezBtn.disabled = true;
                rezBtn.textContent = "Oda Bakımda — Rezerve Edilemez";
            } else {
                rezBtn.disabled = false;
                rezBtn.textContent = "Rezervasyon Yap";
            }
        }

        document.getElementById("odaOzellikKutusu").innerHTML = `
            <div class="spec-box"><span>Alan</span><strong>${escapeHtml(odaData.metrekare)} m²</strong></div>
            <div class="spec-box"><span>Yatak Tipi</span><strong>${escapeHtml(odaData.yatakTipi)}</strong></div>
            <div class="spec-box"><span>Kapasite</span><strong>Maks. ${escapeHtml(odaData.kapasite)} Kişi</strong></div>
            <div class="spec-box"><span>Manzara</span><strong>${escapeHtml(odaData.manzara)}</strong></div>
            <div class="spec-box"><span>Kat</span><strong>${escapeHtml(odaData.kat)}. Kat</strong></div>
        `;

        document.getElementById("odaOlanakListesi").innerHTML = (odaData.olanaklar || []).map(ol =>
            `<span class="amenity-tag" style="font-size:0.84rem;padding:0.35rem 0.75rem;">${escapeHtml(ol.ad)}</span>`
        ).join("");

        aktifGorseller = odaData.gorseller || [];
        aktifIndex = 0;
        galeriRender();
        takvimRender();
        yorumlarRender();
        tutarHesapla();
    } catch (err) {
        const baslik = document.getElementById("odaBaslik");
        const alt = document.getElementById("odaAltBaslik");
        if (baslik) baslik.textContent = "Oda Bilgileri Yüklenemedi";
        if (alt) {
            alt.innerHTML = `<span style="color:#dc2626;">${escapeHtml(err.message || "Bir hata oluştu.")}</span>
                <div style="display:flex;gap:0.6rem;margin-top:0.75rem;flex-wrap:wrap;">
                    <button type="button" class="btn-outline-dark" onclick="window.location.href='/#odalar'">← Tüm Odalara Dön</button>
                    <button type="button" class="btn-primary" onclick="odaDetayYukle(${Number(id)})">Tekrar Dene</button>
                </div>`;
        }
        showToast(err.message, true);
    }
}

function galeriRender() {
    const anaImg = document.getElementById("anaGorsel");
    const bosAlan = document.getElementById("bosGorselAlani");
    const etiket = document.getElementById("gorselEtiket");
    const strip = document.getElementById("kucukResimler");
    const prevBtn = document.getElementById("btnPrevPhoto");
    const nextBtn = document.getElementById("btnNextPhoto");
    const kutu = document.getElementById("anaGorselKutu");
    if (!anaImg || !etiket || !strip) return;

    if (!aktifGorseller.length) {
        anaImg.classList.add("hidden");
        anaImg.src = "";
        if (bosAlan) bosAlan.classList.remove("hidden");
        etiket.classList.add("hidden");
        if (prevBtn) prevBtn.classList.add("hidden");
        if (nextBtn) nextBtn.classList.add("hidden");
        if (kutu) kutu.style.cursor = "default";
        strip.innerHTML = "";
        return;
    }

    const secili = aktifGorseller[aktifIndex] || aktifGorseller[0];
    if (bosAlan) bosAlan.classList.add("hidden");
    anaImg.classList.remove("hidden");
    anaImg.src = secili.url;
    if (kutu) kutu.style.cursor = "zoom-in";
    etiket.classList.remove("hidden");
    etiket.textContent = `Fotoğraf ${aktifIndex + 1} / ${aktifGorseller.length} — Büyütmek için tıklayın`;

    const coklu = aktifGorseller.length > 1;
    if (prevBtn) prevBtn.classList.toggle("hidden", !coklu);
    if (nextBtn) nextBtn.classList.toggle("hidden", !coklu);

    strip.innerHTML = aktifGorseller.map((g, idx) => `
        <div class="thumb-item ${idx === aktifIndex ? 'active' : ''}" onclick="gorselSec(${idx})">
            <img src="${escapeHtml(g.url)}" alt="Oda Fotoğrafı ${idx + 1}">
        </div>
    `).join("");
}

function gorselGez(yon) {
    if (!aktifGorseller.length) return;
    aktifIndex = (aktifIndex + yon + aktifGorseller.length) % aktifGorseller.length;
    galeriRender();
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

function lightboxKapat() {
    document.getElementById("lightboxModal").classList.add("hidden");
}

function lbGez(yon) {
    if (!aktifGorseller.length) return;
    aktifIndex = (aktifIndex + yon + aktifGorseller.length) % aktifGorseller.length;
    galeriRender();
    lbGuncelle();
}

function lbGuncelle() {
    const g = aktifGorseller[aktifIndex];
    document.getElementById("lbResim").src = g.url;
    document.getElementById("lbBilgi").textContent = `Fotoğraf ${aktifIndex + 1} / ${aktifGorseller.length}`;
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
        const doluMu = (odaData && odaData.doluTarihler ? odaData.doluTarihler : []).some(r => tarihStr >= r.giris && tarihStr < r.cikis);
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

    box.innerHTML = yorumlar.map(y => {
        const puan = Math.max(1, Math.min(5, Number(y.puan) || 5));
        return `
        <div class="review-item">
            <div class="review-head">
                <strong>${escapeHtml(y.kullaniciAdi)}</strong>
                <span class="stars">${"★".repeat(puan)}${"☆".repeat(5 - puan)}</span>
            </div>
            <p style="font-size:0.88rem;color:#334155;">${escapeHtml(y.yorum)}</p>
            ${y.yoneticiYaniti ? `<div style="margin-top:0.5rem;padding:0.5rem;background:#e2e8f0;border-radius:6px;font-size:0.82rem;"><strong>Otel Yanıtı:</strong> ${escapeHtml(y.yoneticiYaniti)}</div>` : ''}
        </div>
    `;
    }).join("");
}

async function ekHizmetleriYukle() {
    try {
        const res = await fetch("/api/ek-hizmetler");
        if (!res.ok) return;
        ekHizmetListesi = await res.json();
        const box = document.getElementById("ekHizmetSecimKutusu");
        if (!box) return;
        if (!ekHizmetListesi.length) {
            box.innerHTML = `<span class="muted">Ekstra hizmet bulunmuyor.</span>`;
            return;
        }
        box.innerHTML = ekHizmetListesi.map(h => `
            <label style="display:flex;align-items:center;gap:6px;font-weight:400;cursor:pointer;">
                <input type="checkbox" class="ek-hizmet-cb" value="${Number(h.id)}" data-fiyat="${Number(h.fiyat)}" onchange="tutarHesapla()" style="width:auto;">
                <span>${escapeHtml(h.ad)}</span>
            </label>
        `).join("");
    } catch (e) {
        console.warn("Ek hizmetler yüklenemedi:", e);
    }
}

async function kuponUygula() {
    if (!odaData) return;
    const giris = document.getElementById("detayGiris").value;
    const cikis = document.getElementById("detayCikis").value;
    if (!tarihleriDogrula(giris, cikis, true)) {
        return;
    }
    const kuponInput = document.getElementById("kuponKoduInput");
    const kupon = kuponInput ? kuponInput.value.trim() : "";
    if (!kupon) return showToast("Lütfen bir kampanya kodu girin.", true);

    try {
        const res = await fetch(`/api/odalar/dinamik-fiyat?odaId=${odaData.id}&giris=${encodeURIComponent(giris)}&cikis=${encodeURIComponent(cikis)}&kuponKodu=${encodeURIComponent(kupon)}`);
        const data = await res.json().catch(() => ({}));
        if (!res.ok) throw new Error(data.message || "Kupon geçersiz.");
        aktifIndirimOrani = Number(data.indirimOrani || 0);
        uygulananKuponKodu = kupon.toUpperCase();
        showToast(`Kupon uygulandı! %${aktifIndirimOrani} indirim kazandınız.`);
        tutarHesapla();
    } catch (err) {
        aktifIndirimOrani = 0;
        uygulananKuponKodu = "";
        showToast(err.message, true);
        tutarHesapla();
    }
}

async function tutarHesapla() {
    if (!odaData) return;
    const giris = document.getElementById("detayGiris").value;
    const cikis = document.getElementById("detayCikis").value;
    const kutu = document.getElementById("fiyatHesapKutusu");

    if (!tarihleriDogrula(giris, cikis, false)) {
        sonHesaplananToplam = 0;
        const msg = (giris && giris < getBugunStr())
            ? "Giriş tarihi bugünden önce olamaz!"
            : "Çıkış tarihi giriş tarihinden en az 1 gün sonra olmalıdır!";
        kutu.innerHTML = `<span style="color:#dc2626;font-weight:600;">${msg}</span>`;
        return;
    }

    const gece = Math.round((new Date(cikis) - new Date(giris)) / (1000 * 60 * 60 * 24));
    let ekTutar = 0;
    document.querySelectorAll(".ek-hizmet-cb:checked").forEach(cb => {
        ekTutar += parseFloat(cb.dataset.fiyat || "0");
    });

    try {
        const q = `/api/odalar/dinamik-fiyat?odaId=${odaData.id}&giris=${encodeURIComponent(giris)}&cikis=${encodeURIComponent(cikis)}` +
            (uygulananKuponKodu ? `&kuponKodu=${encodeURIComponent(uygulananKuponKodu)}` : "");
        const res = await fetch(q);
        const data = await res.json().catch(() => ({}));
        if (!res.ok) throw new Error(data.message || "Fiyat hesaplanamadı.");

        const hamOda = Number(data.hamToplam ?? (gece * Number(odaData.guncelFiyat ?? odaData.temelFiyat ?? 0)));
        const indirimTutari = Number(data.indirimTutari ?? 0);
        const dinamikOda = Number(data.dinamikToplam ?? hamOda);
        sonHesaplananToplam = Number((dinamikOda + ekTutar).toFixed(2));

        kutu.innerHTML = `
            <strong>Konaklama (${gece} Gece, Sezon/Hafta Sonu Dahil):</strong> ${hamOda.toFixed(2)} ₺<br>
            ${aktifIndirimOrani > 0 ? `<span style="color:#16a34a;"><strong>Kampanya İndirimi (${escapeHtml(uygulananKuponKodu)} - %${aktifIndirimOrani}):</strong> -${indirimTutari.toFixed(2)} ₺</span><br>` : ''}
            <strong>Ek Hizmetler:</strong> ${ekTutar.toFixed(2)} ₺<br>
            <strong>Ödenecek Toplam:</strong> <span style="font-size:1.15rem;font-weight:800;color:var(--navy);">${sonHesaplananToplam.toFixed(2)} ₺</span>
        `;
        odemeYontemiDegisti();
    } catch (err) {
        const hamOda = gece * Number(odaData.guncelFiyat ?? odaData.temelFiyat ?? 0);
        sonHesaplananToplam = Number((hamOda + ekTutar).toFixed(2));
        kutu.innerHTML = `
            <strong>Konaklama (${gece} Gece):</strong> ${hamOda.toFixed(2)} ₺<br>
            <strong>Ek Hizmetler:</strong> ${ekTutar.toFixed(2)} ₺<br>
            <strong>Ödenecek Toplam:</strong> <span style="font-size:1.15rem;font-weight:800;color:var(--navy);">${sonHesaplananToplam.toFixed(2)} ₺</span>
        `;
        odemeYontemiDegisti();
    }
}

async function detaydanRezerveEt(e) {
    e.preventDefault();
    if (adminMusteriModu) {
        showToast("Yönetici önizleme modundasınız; bu ekran yalnızca müşteri görünümünü incelemek içindir.", true);
        return;
    }
    if (!token) {
        showToast("Rezervasyon yapmak için ana sayfadan giriş yapmalısınız.", true);
        setTimeout(() => window.location.href = "/", 1400);
        return;
    }

    const girisTarihi = document.getElementById("detayGiris").value;
    const cikisTarihi = document.getElementById("detayCikis").value;
    if (!tarihleriDogrula(girisTarihi, cikisTarihi, true)) {
        return;
    }

    const telefon = document.getElementById("detayTelefon")?.value?.trim() || "";
    const eposta = document.getElementById("detayEposta")?.value?.trim() || "";
    const adres = document.getElementById("detayAdres")?.value?.trim() || "";
    if (!telefon || !eposta || !adres) {
        showToast("Lütfen telefon numarası, e-posta ve adres bilgilerinizi eksiksiz girin.", true);
        return;
    }

    if (!document.getElementById("detayKvkkOnay")?.checked) {
        showToast("Lütfen KVKK Aydınlatma Metni ve iptal koşullarını onaylayın.", true);
        return;
    }

    const odemeYontemi = document.getElementById("odemeYontemiSec")?.value || "kapida_odeme";
    if (odemeYontemi === "kredi_karti" || odemeYontemi === "kapora_30") {
        const kartSahibi = (document.getElementById("kartSahibi")?.value || "").trim();
        const kartNo = (document.getElementById("kartNo")?.value || "").replace(/\D/g, "");
        const kartSkt = (document.getElementById("kartSkt")?.value || "").trim();
        const kartCvv = (document.getElementById("kartCvv")?.value || "").replace(/\D/g, "");
        if (kartSahibi.length < 3) {
            showToast("Lütfen kart üzerindeki ad soyadı girin.", true);
            return;
        }
        if (kartNo.length !== 16) {
            showToast("Lütfen 16 haneli geçerli bir kart numarası girin.", true);
            return;
        }
        if (!/^(0[1-9]|1[0-2])\/\d{2}$/.test(kartSkt)) {
            showToast("Lütfen son kullanma tarihini AA/YY formatında girin.", true);
            return;
        }
        if (kartCvv.length < 3 || kartCvv.length > 4) {
            showToast("Lütfen 3 veya 4 haneli CVV kodunu girin.", true);
            return;
        }
    }

    const seciliHizmetler = [];
    document.querySelectorAll(".ek-hizmet-cb:checked").forEach(cb => seciliHizmetler.push(parseInt(cb.value, 10)));

    const payload = {
        misafirId: misafirId ? parseInt(misafirId, 10) : null,
        odaId: odaData.id,
        girisTarihi,
        cikisTarihi,
        kisiSayisi: parseInt(document.getElementById("detayKisi").value, 10),
        ekHizmetIds: seciliHizmetler,
        kuponKodu: uygulananKuponKodu || null,
        telefon,
        eposta,
        adres
    };

    const rezBtn = document.getElementById("detayRezBtn");
    const prevBtnText = rezBtn ? rezBtn.textContent : "Rezervasyon Yap";
    if (rezBtn) {
        rezBtn.disabled = true;
        rezBtn.textContent = "İşleniyor...";
    }

    try {
        const res = await fetch("/api/rezervasyonlar/detayli", {
            method: "POST",
            headers: { "Content-Type": "application/json", "Authorization": "Bearer " + token },
            body: JSON.stringify(payload)
        });
        const data = await res.json().catch(() => ({}));
        if (!res.ok) throw new Error(data.message || "Rezervasyon oluşturulamadı.");

        // Tutar sunucu tarafında rezervasyon kaydından hesaplanır
        const odemeRes = await fetch("/api/odemeler/fatura", {
            method: "POST",
            headers: { "Content-Type": "application/json", "Authorization": "Bearer " + token },
            body: JSON.stringify({
                rezervasyonId: data.id,
                yontem: odemeYontemi
            })
        });
        const fatura = await odemeRes.json().catch(() => ({}));

        if (!odemeRes.ok) {
            showToast(`Rezervasyon #${data.id} oluşturuldu fakat ödeme kaydı alınamadı: ${fatura.message || ''}`, true);
        } else if (odemeYontemi === "kapida_odeme") {
            showToast(`Rezervasyonunuz (#${data.id}) oluşturuldu! Ödemenizi otele giriş (check-in) sırasında yapabilirsiniz. Fatura No: ${fatura.faturaNo}`);
        } else if (odemeYontemi === "havale") {
            showToast(`Rezervasyonunuz (#${data.id}) oluşturuldu! Havale/EFT ödemesi bekleniyor. Fatura No: ${fatura.faturaNo}`);
        } else if (odemeYontemi === "kapora_30") {
            showToast(`Rezervasyonunuz (#${data.id}) onaylandı ve %30 kapora ödemesi (${Number(fatura.tutar || 0).toFixed(2)} ₺) alındı! Kalan tutar otelde ödenecektir. Fatura No: ${fatura.faturaNo}`);
        } else {
            showToast(`Rezervasyonunuz (#${data.id}) ve ödemeniz (${Number(fatura.tutar || 0).toFixed(2)} ₺) tamamlandı! Fatura No: ${fatura.faturaNo}`);
        }

        ["kartSahibi", "kartNo", "kartSkt", "kartCvv"].forEach(id => {
            const el = document.getElementById(id);
            if (el) el.value = "";
        });
        odaDetayYukle(odaData.id);
    } catch (err) {
        showToast(err.message, true);
    } finally {
        if (rezBtn && (!odaData || String(odaData.durum || "").toLowerCase() !== "bakimda")) {
            rezBtn.disabled = false;
            rezBtn.textContent = prevBtnText;
        }
    }
}
