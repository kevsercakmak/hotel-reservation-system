let token = localStorage.getItem("jwt_token") || "";
let currentUser = localStorage.getItem("jwt_user") || "";
let currentRole = localStorage.getItem("jwt_role") || "";
let currentMisafirId = localStorage.getItem("jwt_misafir_id") || "";
let tumOdalar = [];

// Odaya ait özel görsel yoksa kullanılacak yerel yedek görsel havuzu
const ODA_GORSELLERI = {
    Standart: [
        "/images/otel/Gemini_Generated_Image_3de41ba31445af29 (1).jpeg",
        "/images/otel/Gemini_Generated_Image_3de41ba31445af29 (5).jpeg"
    ],
    Deluxe: [
        "/images/otel/Gemini_Generated_Image_3de41ba31445af29 (2).jpeg",
        "/images/otel/Gemini_Generated_Image_3de41ba31445af29 (7).jpeg"
    ],
    Suit: [
        "/images/otel/Gemini_Generated_Image_3de41ba31445af29 (3).jpeg",
        "/images/otel/Gemini_Generated_Image_3de41ba31445af29 (8).jpeg"
    ],
    "Aile Odası": [
        "/images/otel/Gemini_Generated_Image_3de41ba31445af29 (4).jpeg",
        "/images/otel/Gemini_Generated_Image_3de41ba31445af29 (9).jpeg"
    ],
    "Engelli Odası": [
        "/images/otel/Gemini_Generated_Image_3de41ba31445af29.jpeg"
    ]
};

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
    const y = now.getFullYear();
    const m = String(now.getMonth() + 1).padStart(2, "0");
    const d = String(now.getDate()).padStart(2, "0");
    return `${y}-${m}-${d}`;
}

function getVarsayilanTarihler() {
    const today = new Date();
    const out = new Date(today);
    out.setDate(out.getDate() + 2);
    const fmt = (dt) => `${dt.getFullYear()}-${String(dt.getMonth() + 1).padStart(2, "0")}-${String(dt.getDate()).padStart(2, "0")}`;
    return {
        giris: fmt(today),
        cikis: fmt(out)
    };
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
    const { giris, cikis } = getVarsayilanTarihler();
    ["girisTarihi", "homeGiris"].forEach(id => {
        const el = document.getElementById(id);
        if (el) { el.value = giris; el.min = giris; }
    });
    ["cikisTarihi", "homeCikis"].forEach(id => {
        const el = document.getElementById(id);
        if (el) { el.value = cikis; el.min = giris; }
    });

    misafirIdInputlariniSenkronizeEt();
    renderAuthAndWorkspace();
    odalarGetir();
    degerlendirmeleriGetir();
    initHeroSlider();
});

function misafirIdInputlariniSenkronizeEt() {
    const isGuest = token && !currentRole.toLowerCase().includes("yonetici") && !currentRole.toLowerCase().includes("resepsiyon");
    const modalMis = document.getElementById("modalMisafirId");
    const guestMis = document.getElementById("guestMisafirId");
    if (currentMisafirId) {
        if (modalMis) modalMis.value = currentMisafirId;
        if (guestMis) guestMis.value = currentMisafirId;
    }
    if (modalMis) modalMis.readOnly = Boolean(isGuest && currentMisafirId);
    if (guestMis) guestMis.readOnly = Boolean(isGuest && currentMisafirId);
}

function showToast(msg, isError = false) {
    const t = document.getElementById("toast");
    if (!t) return alert(msg);
    t.textContent = msg;
    t.style.borderLeftColor = isError ? "#dc2626" : "#d4af37";
    t.classList.remove("hidden");
    setTimeout(() => t.classList.add("hidden"), 4000);
}

// ============================================================
// ROL VE EKRAN YÖNETİMİ (KULLANICI vs YÖNETİCİ)
// ============================================================
function renderAuthAndWorkspace() {
    const authBox = document.getElementById("authStatus");
    if (authBox) {
        if (token) {
            const rolLower = currentRole.toLowerCase();
            const rolEtiket = rolLower.includes("yonetici")
                ? "Yönetici"
                : (rolLower.includes("resepsiyon") || rolLower.includes("personel"))
                    ? "Ön Büro Personeli"
                    : "Misafir";

            authBox.innerHTML = `
                <div style="margin-bottom:8px;">
                    <div style="font-size:0.84rem;color:#ffffff;font-weight:600;">${escapeHtml(currentUser)}</div>
                    <span style="font-size:0.72rem;color:#d4af37;display:block;">${escapeHtml(rolEtiket)}</span>
                </div>
                <button class="btn-outline" style="width:100%;padding:0.45rem;border-radius:6px;" onclick="logout()">Çıkış Yap</button>
            `;
        } else {
            authBox.innerHTML = `
                <button class="btn-outline" onclick="openAuthModal('login')">Giriş Yap</button>
                <button class="btn-gold" style="margin-left:6px;padding:0.5rem 1rem;" onclick="openAuthModal('register')">Kayıt Ol</button>
            `;
        }
    }

    const rol = currentRole.toLowerCase();
    if (token && (rol.includes("yonetici") || rol.includes("admin"))) {
        window.location.href = "/admin";
    } else if (token && (rol.includes("resepsiyon") || rol.includes("personel"))) {
        window.location.href = "/resepsiyon";
    } else {
        switchMode("guest");
    }
}

function switchMode(mode) {
    const guestWs = document.getElementById("guestWorkspace");
    const adminWs = document.getElementById("adminWorkspace");
    const navMenu = document.getElementById("navMenu");
    if (!guestWs || !adminWs || !navMenu) return;

    if (mode === "admin") {
        guestWs.classList.add("hidden");
        adminWs.classList.remove("hidden");
        navMenu.innerHTML = `
            <button class="nav-btn active" onclick="window.location.href='/admin'">Yönetim Paneli</button>
            <button class="nav-btn" onclick="switchMode('guest')">Otel Vitrini</button>
        `;
        aylikRaporGetir();
        temizlikRaporuGetir();
        gunlukHareketGetir();
        personelleriGetir();
    } else {
        adminWs.classList.add("hidden");
        guestWs.classList.remove("hidden");
        const adminBtn = (token && currentRole.toLowerCase().includes("yonetici"))
            ? `<button class="nav-btn" style="color:#d4af37;" onclick="window.location.href='/admin'">⚙ Yönetici Paneli</button>`
            : "";
        navMenu.innerHTML = `
            <button class="nav-btn" data-tab="anasayfa" onclick="showGuestTab('anasayfa', this)">Ana Sayfa</button>
            <button class="nav-btn" data-tab="odalar" onclick="showGuestTab('odalar', this)">Odalarımız</button>
            <button class="nav-btn" data-tab="rezervasyonlar" onclick="showGuestTab('rezervasyonlar', this)">Rezervasyonlarım</button>
            <button class="nav-btn" data-tab="yorumlar" onclick="showGuestTab('yorumlar', this)">Puan &amp; Yorumlar</button>
            ${adminBtn}
        `;
        const hashTab = (window.location.hash || "").replace("#", "");
        const savedTab = ["anasayfa", "odalar", "rezervasyonlar", "yorumlar"].includes(hashTab)
            ? hashTab
            : (sessionStorage.getItem("guest_active_tab") || "anasayfa");
        const activeBtn = navMenu.querySelector(`.nav-btn[data-tab="${savedTab}"]`) || navMenu.querySelector(".nav-btn");
        showGuestTab(savedTab, activeBtn);
    }
}

function showGuestTab(tab, btn) {
    const gecerliSekmeler = ["anasayfa", "odalar", "rezervasyonlar", "yorumlar"];
    const hedefSekme = gecerliSekmeler.includes(tab) ? tab : "anasayfa";

    document.querySelectorAll(".sub-view").forEach(v => v.classList.remove("active"));
    document.querySelectorAll(".nav-btn").forEach(b => b.classList.remove("active"));
    const target = document.getElementById("guest-tab-" + hedefSekme);
    if (target) target.classList.add("active");
    const activeBtn = btn || document.querySelector(`#navMenu .nav-btn[data-tab="${hedefSekme}"]`);
    if (activeBtn) activeBtn.classList.add("active");

    try {
        sessionStorage.setItem("guest_active_tab", hedefSekme);
        if (window.location.hash !== "#" + hedefSekme) {
            history.replaceState(null, "", "#" + hedefSekme);
        }
    } catch (e) {}

    if (hedefSekme === "odalar" && (!Array.isArray(tumOdalar) || !tumOdalar.length)) odalarGetir();
    if (hedefSekme === "rezervasyonlar" && token) misafirRezervasyonlariGetir();
    if (hedefSekme === "yorumlar") degerlendirmeleriGetir();
}

function showAdminSub(sub, btn) {
    document.querySelectorAll(".admin-sub").forEach(v => v.classList.remove("active"));
    document.querySelectorAll(".admin-tab-btn").forEach(b => b.classList.remove("active"));
    const target = document.getElementById("admin-sub-" + sub);
    if (target) target.classList.add("active");
    if (btn) btn.classList.add("active");
}

// ============================================================
// AUTH: GİRİŞ YAP & KAYIT OL
// ============================================================
function openAuthModal(type = "login") {
    document.getElementById("authModal").classList.remove("hidden");
    switchAuthForm(type);
}
function closeAuthModal() { document.getElementById("authModal").classList.add("hidden"); }

function switchAuthForm(type) {
    const loginF = document.getElementById("loginForm");
    const regF = document.getElementById("registerForm");
    const btnL = document.getElementById("tabBtnLogin");
    const btnR = document.getElementById("tabBtnRegister");

    if (type === "register") {
        loginF.classList.add("hidden");
        regF.classList.remove("hidden");
        btnR.classList.add("active");
        btnL.classList.remove("active");
    } else {
        regF.classList.add("hidden");
        loginF.classList.remove("hidden");
        btnL.classList.add("active");
        btnR.classList.remove("active");
    }
}

async function loginYap(e) {
    e.preventDefault();
    const kullaniciAdi = document.getElementById("loginUser").value.trim();
    const sifre = document.getElementById("loginPass").value;

    try {
        const res = await fetch("/api/auth/login", {
            method: "POST",
            headers: { "Content-Type": "application/json" },
            body: JSON.stringify({ kullaniciAdi, sifre })
        });
        const data = await res.json().catch(() => ({}));
        if (!res.ok) throw new Error(data.message || "Kullanıcı adı veya şifre hatalı.");

        token = data.token;
        currentUser = data.kullaniciAdi || kullaniciAdi;
        currentRole = data.rol || "misafir";
        currentMisafirId = data.misafirId ? String(data.misafirId) : "";

        localStorage.setItem("jwt_token", token);
        localStorage.setItem("jwt_user", currentUser);
        localStorage.setItem("jwt_role", currentRole);
        if (currentMisafirId) {
            localStorage.setItem("jwt_misafir_id", currentMisafirId);
        } else {
            localStorage.removeItem("jwt_misafir_id");
        }
        if (data.personelId) {
            localStorage.setItem("jwt_personel_id", String(data.personelId));
        }

        misafirIdInputlariniSenkronizeEt();
        closeAuthModal();
        renderAuthAndWorkspace();
        showToast("Hoş geldiniz, " + currentUser);
    } catch (err) {
        showToast(err.message, true);
    }
}

async function registerYap(e) {
    e.preventDefault();
    const kullaniciAdi = document.getElementById("regUser").value.trim();
    const sifre = document.getElementById("regPass").value;
    const rol = document.getElementById("regRol").value;

    try {
        const res = await fetch("/api/auth/register", {
            method: "POST",
            headers: { "Content-Type": "application/json" },
            body: JSON.stringify({
                kullaniciAdi,
                sifre,
                rol,
                misafirId: null
            })
        });
        const data = await res.json().catch(() => ({}));
        if (!res.ok) throw new Error(data.message || "Kayıt işlemi başarısız.");

        token = data.token;
        currentUser = data.kullaniciAdi || kullaniciAdi;
        currentRole = data.rol || rol;
        currentMisafirId = data.misafirId ? String(data.misafirId) : "";

        localStorage.setItem("jwt_token", token);
        localStorage.setItem("jwt_user", currentUser);
        localStorage.setItem("jwt_role", currentRole);
        if (currentMisafirId) {
            localStorage.setItem("jwt_misafir_id", currentMisafirId);
        }

        misafirIdInputlariniSenkronizeEt();
        closeAuthModal();
        renderAuthAndWorkspace();
        showToast("Hesabınız oluşturuldu! Hoş geldiniz, " + currentUser);
    } catch (err) {
        showToast(err.message, true);
    }
}

function logout() {
    token = "";
    currentUser = "";
    currentRole = "";
    currentMisafirId = "";
    localStorage.removeItem("jwt_token");
    localStorage.removeItem("jwt_user");
    localStorage.removeItem("jwt_role");
    localStorage.removeItem("jwt_misafir_id");
    localStorage.removeItem("jwt_personel_id");
    misafirIdInputlariniSenkronizeEt();
    renderAuthAndWorkspace();
    showToast("Oturum kapatıldı.");
}

// ============================================================
// ODALAR VİTRİNİ & REZERVASYON
// ============================================================
async function odalarGetir() {
    try {
        const res = await fetch("/api/odalar");
        if (!res.ok) throw new Error("Odalar alınamadı.");
        tumOdalar = await res.json();
        const statEl = document.getElementById("statOdaSayisi");
        if (statEl) statEl.textContent = tumOdalar.length;
        odalarFiltrele();
        adminOdalariRender();
    } catch (err) {
        showToast("Odalar yüklenirken hata oluştu.", true);
    }
}

async function odalariTariheGoreAra() {
    const giris = document.getElementById("girisTarihi")?.value;
    const cikis = document.getElementById("cikisTarihi")?.value;
    const tip = document.getElementById("filtreOdaTipi")?.value || "ALL";
    const durum = document.getElementById("filtreDurum")?.value || "ALL";

    if ((giris || cikis) && !tarihleriDogrula(giris, cikis, true)) {
        return;
    }

    const params = new URLSearchParams();
    if (giris) params.append("giris", giris);
    if (cikis) params.append("cikis", cikis);
    if (tip && tip !== "ALL") params.append("tip", tip);
    if (durum && durum !== "ALL") params.append("durum", durum);

    try {
        const res = await fetch(`/api/odalar/ara?${params.toString()}`);
        const data = await res.json().catch(() => []);
        if (!res.ok) throw new Error(data.message || "Müsait odalar aranamadı.");
        tumOdalar = Array.isArray(data) ? data : [];
        odalarFiltrele();
    } catch (err) {
        showToast(err.message, true);
    }
}

function odaDetayinaGit(odaId) {
    window.location.href = `/oda-detay.html?id=${odaId}`;
}

function resolveOdaGorseli(oda, tip) {
    const ozelGorsel = (Array.isArray(oda.gorseller) && oda.gorseller.length > 0 && oda.gorseller[0].url)
        ? oda.gorseller[0].url
        : (oda.kapakUrl || oda.kapakGorselUrl || oda.gorselUrl || "");
    if (ozelGorsel) return ozelGorsel;

    const havuz = ODA_GORSELLERI[tip] || ODA_GORSELLERI.Standart;
    const idx = Math.abs(Number(oda.id) || 0) % havuz.length;
    return havuz[idx];
}

function odalarFiltrele() {
    const tipFiltre = document.getElementById("filtreOdaTipi")?.value || "ALL";
    const durumFiltre = document.getElementById("filtreDurum")?.value || "ALL";

    const filtreli = (Array.isArray(tumOdalar) ? tumOdalar : []).filter(o => {
        const tipAd = o.tipAdi || (o.odaTipi ? o.odaTipi.tipAdi : "Standart");
        const tipUygun = tipFiltre === "ALL" || tipAd.toLowerCase().includes(tipFiltre.toLowerCase());
        const durumUygun = durumFiltre === "ALL" || o.durum === durumFiltre;
        return tipUygun && durumUygun;
    });

    const badge = document.getElementById("odaSayisiBadge");
    if (badge) badge.textContent = filtreli.length + " Oda Listeleniyor";
    const grid = document.getElementById("roomsGrid");
    if (!grid) return;

    if (!filtreli.length) {
        grid.innerHTML = `<div class="card" style="grid-column:1/-1;text-align:center;"><p class="muted">Seçilen kriterlere uygun müsait oda bulunamadı.</p></div>`;
        return;
    }

    grid.innerHTML = filtreli.map(o => {
        const tip = o.tipAdi || (o.odaTipi ? o.odaTipi.tipAdi : "Standart");
        const fiyat = o.temelFiyat ?? (o.odaTipi ? o.odaTipi.temelFiyat : 1500);
        const kapasite = o.kapasite ?? (o.odaTipi ? o.odaTipi.kapasite : 2);
        const aciklama = o.aciklama || o.odaTipi?.aciklama || "Modern tasarımlı, konforlu ve ferah otel odası.";
        const imgUrl = resolveOdaGorseli(o, tip);
        const bosMu = o.durum === "bos";

        return `
        <div class="room-card" style="cursor:pointer;" onclick="odaDetayinaGit(${Number(o.id)})">
            <div class="room-img-wrap">
                <img src="${escapeHtml(imgUrl)}" alt="Oda ${escapeHtml(o.odaNumarasi)}">
                <span class="room-badge ${bosMu ? 'status-bos' : 'status-dolu'}">
                    ${bosMu ? 'Müsait' : escapeHtml(o.durum)}
                </span>
            </div>
            <div class="room-body">
                <div>
                    <div class="room-title-row">
                        <h4>Oda ${escapeHtml(o.odaNumarasi)} • ${escapeHtml(tip)}</h4>
                        <small style="color:#64748b;">${escapeHtml(o.kat)}. Kat</small>
                    </div>
                    <p style="color:#64748b;font-size:0.84rem;margin:6px 0;">
                        ${escapeHtml(aciklama)}
                    </p>
                    <div class="amenities">
                        <span class="amenity-tag">Maks. ${escapeHtml(kapasite)} Kişi</span>
                        <span class="amenity-tag">Ücretsiz Wi-Fi</span>
                        <span class="amenity-tag">Kahvaltı Dahil</span>
                    </div>
                </div>
                <div class="room-footer" style="display:flex;align-items:center;justify-content:space-between;gap:8px;">
                    <span class="price">${escapeHtml(fiyat)} ₺ <small style="font-weight:400;font-size:0.75rem;">/ gece</small></span>
                    <div style="display:flex;gap:6px;">
                        <button type="button" class="btn-outline" style="padding:0.45rem 0.8rem;" onclick="event.stopPropagation(); odaDetayinaGit(${Number(o.id)})">
                            Detaylar
                        </button>
                        <button type="button" class="btn-gold" style="padding:0.45rem 0.9rem;" onclick="event.stopPropagation(); rezModalAc(${Number(o.id)}, '${escapeHtml(o.odaNumarasi)}', '${escapeHtml(tip)}', ${Number(fiyat)}, ${Number(kapasite)})">
                            Rezerve Et
                        </button>
                    </div>
                </div>
            </div>
        </div>`;
    }).join("");
}

function rezModalAc(odaId, odaNo, tip, fiyat, kapasite = 6) {
    if (!token) {
        openAuthModal("login");
        showToast("Rezervasyon yapmak için lütfen giriş yapın veya kayıt olun.", true);
        return;
    }
    const varsayilan = getVarsayilanTarihler();
    const giris = document.getElementById("girisTarihi")?.value || document.getElementById("homeGiris")?.value || varsayilan.giris;
    const cikis = document.getElementById("cikisTarihi")?.value || document.getElementById("homeCikis")?.value || varsayilan.cikis;

    document.getElementById("seciliOdaId").value = odaId;
    document.getElementById("seciliOdaFiyat").value = fiyat;
    document.getElementById("modalGirisTarihi").value = giris;
    document.getElementById("modalGirisTarihi").min = varsayilan.giris;
    document.getElementById("modalCikisTarihi").value = cikis;
    document.getElementById("modalCikisTarihi").min = varsayilan.giris;

    const kisiInput = document.getElementById("modalKisiSayisi");
    kisiInput.max = kapasite;
    if (Number(kisiInput.value) > kapasite) kisiInput.value = kapasite;

    misafirIdInputlariniSenkronizeEt();
    document.getElementById("rezModalBaslik").textContent = `Oda ${odaNo} (${tip}) Rezervasyonu`;
    const telEl = document.getElementById("modalTelefon");
    const epEl = document.getElementById("modalEposta");
    const adrEl = document.getElementById("modalAdres");
    if (telEl) telEl.value = "";
    if (epEl) epEl.value = "";
    if (adrEl) adrEl.value = "";

    modalEkHizmetleriYukle();
    rezModalOzetGuncelle();
    document.getElementById("rezModal").classList.remove("hidden");
}

async function modalEkHizmetleriYukle() {
    const box = document.getElementById("modalEkHizmetKutusu");
    if (!box) return;
    try {
        const res = await fetch("/api/ek-hizmetler");
        if (!res.ok) {
            box.innerHTML = `<span class="muted">Ek hizmetler yüklenemedi.</span>`;
            return;
        }
        const list = await res.json();
        if (!Array.isArray(list) || !list.length) {
            box.innerHTML = `<span class="muted">Ekstra hizmet bulunmuyor.</span>`;
            return;
        }
        box.innerHTML = list.map(h => `
            <label style="display:flex;align-items:center;justify-content:space-between;font-weight:400;cursor:pointer;">
                <span><input type="checkbox" class="modal-ek-hizmet-cb" value="${Number(h.id)}" data-fiyat="${Number(h.fiyat)}" onchange="rezModalOzetGuncelle()" style="width:auto;margin-right:6px;"> ${escapeHtml(h.ad)}</span>
                <strong>+${escapeHtml(h.fiyat)} ₺</strong>
            </label>
        `).join("");
        rezModalOzetGuncelle();
    } catch (e) {
        box.innerHTML = `<span class="muted">Ek hizmetler yüklenemedi.</span>`;
    }
}

function rezModalOzetGuncelle() {
    const giris = document.getElementById("modalGirisTarihi").value;
    const cikis = document.getElementById("modalCikisTarihi").value;
    const fiyat = parseFloat(document.getElementById("seciliOdaFiyat").value || "0");
    if (!tarihleriDogrula(giris, cikis, false)) {
        const mesaj = (giris && giris < getBugunStr())
            ? "Giriş tarihi bugünden önce olamaz!"
            : "Çıkış tarihi giriş tarihinden sonra olmalıdır!";
        document.getElementById("rezOzetKutu").innerHTML = `<span style="color:#dc2626;font-weight:600;">${mesaj}</span>`;
        return;
    }
    const gun = Math.round((new Date(cikis) - new Date(giris)) / (1000 * 60 * 60 * 24));
    const odaToplam = gun * fiyat;
    let ekToplam = 0;
    document.querySelectorAll(".modal-ek-hizmet-cb:checked").forEach(cb => {
        ekToplam += parseFloat(cb.dataset.fiyat || "0");
    });
    const genelToplam = odaToplam + ekToplam;
    document.getElementById("rezOzetKutu").innerHTML = `
        <strong>Giriş:</strong> ${escapeHtml(giris)} &nbsp;|&nbsp; <strong>Çıkış:</strong> ${escapeHtml(cikis)}<br>
        <strong>Konaklama (${gun} Gece):</strong> ${odaToplam.toFixed(2)} ₺<br>
        <strong>Ek Hizmetler:</strong> ${ekToplam.toFixed(2)} ₺<br>
        <strong>Toplam Tutar:</strong> <span style="color:#0b132b;font-weight:700;">${genelToplam.toFixed(2)} ₺</span>
    `;
}

function closeRezModal() { document.getElementById("rezModal").classList.add("hidden"); }

async function rezervasyonOnayla(e) {
    e.preventDefault();
    const girisTarihi = document.getElementById("modalGirisTarihi").value;
    const cikisTarihi = document.getElementById("modalCikisTarihi").value;
    if (!tarihleriDogrula(girisTarihi, cikisTarihi, true)) {
        return;
    }

    const telefon = document.getElementById("modalTelefon")?.value?.trim() || "";
    const eposta = document.getElementById("modalEposta")?.value?.trim() || "";
    const adres = document.getElementById("modalAdres")?.value?.trim() || "";
    if (!telefon || !eposta || !adres) {
        showToast("Lütfen telefon numarası, e-posta ve adres bilgilerinizi eksiksiz girin.", true);
        return;
    }

    const ekHizmetIds = [];
    document.querySelectorAll(".modal-ek-hizmet-cb:checked").forEach(cb => ekHizmetIds.push(parseInt(cb.value, 10)));

    const payload = {
        misafirId: parseInt(document.getElementById("modalMisafirId").value, 10),
        odaId: parseInt(document.getElementById("seciliOdaId").value, 10),
        girisTarihi,
        cikisTarihi,
        kisiSayisi: parseInt(document.getElementById("modalKisiSayisi").value, 10),
        telefon,
        eposta,
        adres,
        ekHizmetIds
    };

    try {
        const res = await fetch("/api/rezervasyonlar", {
            method: "POST",
            headers: {
                "Content-Type": "application/json",
                "Authorization": "Bearer " + token
            },
            body: JSON.stringify(payload)
        });
        const data = await res.json().catch(() => ({}));
        if (!res.ok) throw new Error(data.message || "Rezervasyon oluşturulamadı.");

        closeRezModal();
        showToast("Rezervasyonunuz oluşturuldu! (Rezervasyon No: #" + data.id + ")");
        odalarGetir();
    } catch (err) {
        showToast(err.message, true);
    }
}

async function misafirRezervasyonlariGetir() {
    if (!token) return showToast("Önce giriş yapmalısınız.", true);
    const id = currentMisafirId || document.getElementById("guestMisafirId").value;

    try {
        const res = await fetch("/api/rezervasyonlar/misafir/" + encodeURIComponent(id), {
            headers: { "Authorization": "Bearer " + token }
        });
        const data = await res.json().catch(() => ({}));
        if (!res.ok) throw new Error(data.message || "Rezervasyonlar alınamadı.");

        const tbody = document.getElementById("rezTableBody");
        if (!Array.isArray(data) || !data.length) {
            tbody.innerHTML = `<tr><td colspan="8" class="muted">Bu misafire ait rezervasyon bulunamadı.</td></tr>`;
            return;
        }

        tbody.innerHTML = data.map(r => `
            <tr>
                <td>#${escapeHtml(r.id)}</td>
                <td>${escapeHtml(r.misafirAdSoyad)}</td>
                <td><strong>Oda ${escapeHtml(r.odaNumarasi)}</strong>${r.odaTipi ? ` <small>(${escapeHtml(r.odaTipi)})</small>` : ''}</td>
                <td>${escapeHtml(r.girisTarihi)}</td>
                <td>${escapeHtml(r.cikisTarihi)}</td>
                <td>${escapeHtml(r.kisiSayisi)}</td>
                <td>${escapeHtml(r.durum)}</td>
                <td>
                    ${(r.durum === 'beklemede' || r.durum === 'onayli')
                        ? `<button class="btn-danger" onclick="rezervasyonIptal(${Number(r.id)})">İptal Et</button>`
                        : '-'}
                </td>
            </tr>
        `).join("");
    } catch (err) {
        showToast(err.message || "Rezervasyonlar alınamadı.", true);
    }
}

async function rezervasyonIptal(id) {
    try {
        const res = await fetch(`/api/rezervasyonlar/${id}/iptal`, {
            method: "PUT",
            headers: { "Authorization": "Bearer " + token }
        });
        if (!res.ok) {
            const errData = await res.json().catch(() => ({}));
            throw new Error(errData.message || "İptal işlemi başarısız.");
        }
        showToast("Rezervasyon #" + id + " iptal edildi.");
        misafirRezervasyonlariGetir();
        odalarGetir();
    } catch (err) {
        showToast(err.message, true);
    }
}

// ============================================================
// OTEL DEĞERLENDİRME & PUANLAMA
// ============================================================
async function degerlendirmeleriGetir() {
    try {
        const res = await fetch("/api/degerlendirmeler");
        const container = document.getElementById("yorumlarListesi");
        if (!container) return;

        if (!res.ok) {
            container.innerHTML = `<p class="muted">Değerlendirmeler şu an yüklenemiyor.</p>`;
            return;
        }

        const list = await res.json();
        if (!Array.isArray(list) || !list.length) {
            container.innerHTML = `<p class="muted">Henüz değerlendirme yapılmamış.</p>`;
            return;
        }

        const ort = (list.reduce((acc, item) => acc + Number(item.puan || 0), 0) / list.length).toFixed(1);
        const badge = document.getElementById("ortalamaPuanBadge");
        if (badge) badge.textContent = `★ ${ort} / 5.0 (${list.length} Yorum)`;

        container.innerHTML = list.map(y => {
            const puan = Math.max(1, Math.min(5, Number(y.puan) || 5));
            return `
            <div class="review-item">
                <div class="review-head">
                    <strong>${escapeHtml(y.kullaniciAdi)} ${y.odaNumarasi ? `(Oda ${escapeHtml(y.odaNumarasi)})` : ''}</strong>
                    <span class="stars">${"★".repeat(puan)}${"☆".repeat(5 - puan)}</span>
                </div>
                <p style="font-size:0.88rem;color:#334155;">${escapeHtml(y.yorum)}</p>
                ${y.yoneticiYaniti ? `<div style="margin-top:0.5rem;padding:0.45rem 0.65rem;background:#e2e8f0;border-radius:6px;font-size:0.82rem;"><strong>Otel Yanıtı:</strong> ${escapeHtml(y.yoneticiYaniti)}</div>` : ''}
            </div>
        `;
        }).join("");
    } catch (err) {
        console.error(err);
    }
}

async function degerlendirmeGonder(e) {
    e.preventDefault();
    if (!token) {
        openAuthModal("login");
        showToast("Yorum ve puan göndermek için giriş yapmalısınız.", true);
        return;
    }

    const payload = {
        puan: parseInt(document.getElementById("yorumPuan").value, 10),
        odaNumarasi: document.getElementById("yorumOdaNo").value.trim(),
        yorum: document.getElementById("yorumMetin").value.trim()
    };

    try {
        const res = await fetch("/api/degerlendirmeler", {
            method: "POST",
            headers: {
                "Content-Type": "application/json",
                "Authorization": "Bearer " + token
            },
            body: JSON.stringify(payload)
        });
        const data = await res.json().catch(() => ({}));
        if (!res.ok) throw new Error(data.message || "Değerlendirme gönderilemedi.");

        e.target.reset();
        showToast("Değerlendirmeniz için teşekkür ederiz!");
        degerlendirmeleriGetir();
    } catch (err) {
        showToast(err.message, true);
    }
}

// ============================================================
// YÖNETİCİ PANELİ İŞLEMLERİ (YEDEK ÇALIŞMA ALANI)
// ============================================================
async function aylikRaporGetir() {
    if (!token) return;
    const yil = document.getElementById("raporYil").value;
    const ay = document.getElementById("raporAy").value;

    try {
        const res = await fetch(`/api/raporlar/aylik-gelir?yil=${yil}&ay=${ay}`, {
            headers: { "Authorization": "Bearer " + token }
        });
        if (!res.ok) return;
        const data = await res.json();
        if (data && data.length > 0) {
            document.getElementById("statToplamRez").textContent = data[0].toplamRezervasyon;
            document.getElementById("statToplamGelir").textContent = data[0].toplamGelir + " ₺";
            document.getElementById("statDoluluk").textContent = "%" + data[0].dolulukOrani;
        }
    } catch (err) {}
}

async function temizlikRaporuGetir() {
    if (!token) return;
    try {
        const res = await fetch("/api/raporlar/oda-temizlik-durumu", {
            headers: { "Authorization": "Bearer " + token }
        });
        if (!res.ok) return;
        const list = await res.json();
        document.getElementById("temizlikTableBody").innerHTML = list.map(o => `
            <tr>
                <td><strong>${escapeHtml(o.odaNumarasi)}</strong></td>
                <td>${escapeHtml(o.kat)}</td>
                <td>${escapeHtml(o.odaTipi)}</td>
                <td>${escapeHtml(o.durum)}</td>
            </tr>
        `).join("");
    } catch (err) {}
}

async function gunlukHareketGetir() {
    if (!token) return;
    try {
        const res = await fetch("/api/raporlar/gunluk-giris-cikis", {
            headers: { "Authorization": "Bearer " + token }
        });
        if (!res.ok) return;
        const list = await res.json();
        const tbody = document.getElementById("gunlukHareketBody");
        if (!list.length) {
            tbody.innerHTML = `<tr><td colspan="4" class="muted">Bugün planlı giriş/çıkış yok.</td></tr>`;
            return;
        }
        tbody.innerHTML = list.map(r => `
            <tr><td>#${escapeHtml(r.rezervasyonId)}</td><td>${escapeHtml(r.misafirAdSoyad)}</td><td>${escapeHtml(r.odaNumarasi)}</td><td>${escapeHtml(r.durum)}</td></tr>
        `).join("");
    } catch (err) {}
}

function adminOdalariRender() {
    const tbody = document.getElementById("adminOdalarBody");
    if (!tbody) return;
    tbody.innerHTML = tumOdalar.map(o => `
        <tr>
            <td>${escapeHtml(o.id)}</td>
            <td><strong>${escapeHtml(o.odaNumarasi)}</strong></td>
            <td>${escapeHtml(o.kat)}</td>
            <td>${escapeHtml(o.tipAdi || (o.odaTipi ? o.odaTipi.tipAdi : '-'))}</td>
            <td>${escapeHtml(o.durum)}</td>
            <td><button class="btn-danger" onclick="odaSil(${Number(o.id)})">Sil</button></td>
        </tr>
    `).join("");
}

async function yeniOdaEkle(e) {
    e.preventDefault();
    const payload = {
        odaNumarasi: document.getElementById("yeniOdaNo").value.trim(),
        kat: parseInt(document.getElementById("yeniOdaKat").value, 10),
        odaTipiId: parseInt(document.getElementById("yeniOdaTipi").value, 10),
        durum: "bos"
    };
    try {
        const res = await fetch("/api/yonetici/odalar", {
            method: "POST",
            headers: { "Content-Type": "application/json", "Authorization": "Bearer " + token },
            body: JSON.stringify(payload)
        });
        const data = await res.json().catch(() => ({}));
        if (!res.ok) throw new Error(data.message || "Oda eklenemedi.");
        showToast("Oda eklendi: " + data.odaNumarasi);
        e.target.reset();
        odalarGetir();
        temizlikRaporuGetir();
    } catch (err) {
        showToast(err.message, true);
    }
}

async function odaSil(id) {
    try {
        const res = await fetch("/api/yonetici/odalar/" + id, {
            method: "DELETE",
            headers: { "Authorization": "Bearer " + token }
        });
        if (!res.ok) throw new Error("Oda silinemedi (ilişkili rezervasyon olabilir).");
        showToast("Oda silindi.");
        odalarGetir();
        temizlikRaporuGetir();
    } catch (err) {
        showToast(err.message, true);
    }
}

async function personelleriGetir() {
    if (!token) return;
    try {
        const res = await fetch("/api/personeller", {
            headers: { "Authorization": "Bearer " + token }
        });
        if (!res.ok) return;
        const list = await res.json();
        document.getElementById("personelTableBody").innerHTML = list.map(p => `
            <tr>
                <td>${escapeHtml(p.id)}</td>
                <td>${escapeHtml(p.ad)} ${escapeHtml(p.soyad)}</td>
                <td>${escapeHtml(p.gorev)}</td>
                <td>${escapeHtml(p.telefon || '-')}</td>
                <td><button class="btn-danger" onclick="personelSil(${Number(p.id)})">Sil</button></td>
            </tr>
        `).join("");
    } catch (err) {}
}

async function yeniPersonelEkle(e) {
    e.preventDefault();
    const payload = {
        ad: document.getElementById("persAd").value.trim(),
        soyad: document.getElementById("persSoyad").value.trim(),
        gorev: document.getElementById("persGorev").value,
        telefon: document.getElementById("persTel").value.trim()
    };
    try {
        const res = await fetch("/api/yonetici/personeller", {
            method: "POST",
            headers: { "Content-Type": "application/json", "Authorization": "Bearer " + token },
            body: JSON.stringify(payload)
        });
        const data = await res.json().catch(() => ({}));
        if (!res.ok) throw new Error(data.message || "Personel eklenemedi.");
        showToast("Personel kaydedildi.");
        e.target.reset();
        personelleriGetir();
    } catch (err) {
        showToast(err.message, true);
    }
}

async function personelSil(id) {
    try {
        const res = await fetch("/api/yonetici/personeller/" + id, {
            method: "DELETE",
            headers: { "Authorization": "Bearer " + token }
        });
        if (!res.ok) throw new Error("Personel silinemedi.");
        showToast("Personel silindi.");
        personelleriGetir();
    } catch (err) {
        showToast(err.message, true);
    }
}

// ===== ANA SAYFA SLIDER (Otomatik + Ok + Kaydırma) =====
let aktifSlide = 0;
let slideTimer = null;

function initHeroSlider() {
    const slider = document.getElementById("heroFullSlider");
    const slides = document.querySelectorAll("#heroFullSlider .hero-slide");
    const dotsBox = document.getElementById("heroDots");
    if (!slider || !slides.length || !dotsBox) return;

    dotsBox.innerHTML = "";
    slides.forEach((_, idx) => {
        const dot = document.createElement("button");
        dot.className = "hero-dot" + (idx === 0 ? " active" : "");
        dot.onclick = () => {
            slideGoster(idx);
            otomatikSlideSifirla();
        };
        dotsBox.appendChild(dot);
    });

    let startX = 0;
    let isDragging = false;

    slider.addEventListener("mousedown", (e) => {
        startX = e.clientX;
        isDragging = true;
    });
    slider.addEventListener("mouseup", (e) => {
        if (!isDragging) return;
        isDragging = false;
        const diff = e.clientX - startX;
        if (Math.abs(diff) > 50) slideDegistir(diff < 0 ? 1 : -1);
    });
    slider.addEventListener("mouseleave", () => { isDragging = false; });

    slider.addEventListener("touchstart", (e) => { startX = e.touches[0].clientX; }, { passive: true });
    slider.addEventListener("touchend", (e) => {
        const diff = e.changedTouches[0].clientX - startX;
        if (Math.abs(diff) > 50) slideDegistir(diff < 0 ? 1 : -1);
    }, { passive: true });

    otomatikSlideSifirla();
}

function otomatikSlideSifirla() {
    if (slideTimer) clearInterval(slideTimer);
    const slides = document.querySelectorAll("#heroFullSlider .hero-slide");
    if (!slides.length) return;
    slideTimer = setInterval(() => slideGoster((aktifSlide + 1) % slides.length), 5000);
}

function slideDegistir(yon) {
    const slides = document.querySelectorAll("#heroFullSlider .hero-slide");
    if (!slides.length) return;
    const yeniIndex = (aktifSlide + yon + slides.length) % slides.length;
    slideGoster(yeniIndex);
    otomatikSlideSifirla();
}

function slideGoster(index) {
    const slides = document.querySelectorAll("#heroFullSlider .hero-slide");
    const dots = document.querySelectorAll("#heroDots .hero-dot");
    slides.forEach((s, i) => s.classList.toggle("active", i === index));
    dots.forEach((d, i) => d.classList.toggle("active", i === index));
    aktifSlide = index;
}

function anaSayfadanOdaAra() {
    const g = document.getElementById("homeGiris")?.value;
    const c = document.getElementById("homeCikis")?.value;
    const t = document.getElementById("homeOdaTipi")?.value;

    if (!tarihleriDogrula(g, c, true)) {
        return;
    }

    if (g && document.getElementById("girisTarihi")) document.getElementById("girisTarihi").value = g;
    if (c && document.getElementById("cikisTarihi")) document.getElementById("cikisTarihi").value = c;
    if (t && document.getElementById("filtreOdaTipi")) document.getElementById("filtreOdaTipi").value = t;

    const odalarBtn = document.querySelector('#navMenu .nav-btn[data-tab="odalar"]');
    showGuestTab("odalar", odalarBtn);
    odalariTariheGoreAra();
}

const DENEYIM_DETAYLARI = {
    restoran: {
        title: "Restoran & Kafe",
        img: "/images/otel/Gemini_Generated_Image_3de41ba31445af29 (4).jpeg",
        desc: "Güne zengin açık büfe kahvaltıyla başlayabileceğiniz ana restoranımız, öğle ve akşam yemeklerinde taze yerel ve uluslararası lezzetler sunar. Gün boyu açık kafe & teras alanımızda özel kahve ve tatlı çeşitlerimiz sizi bekliyor.",
        info: "<strong>Kahvaltı:</strong> 07:00 – 10:30<br><strong>Akşam Yemeği:</strong> 19:00 – 22:30<br><strong>Kafe & Bar:</strong> 08:00 – 00:00<br><strong>Konum:</strong> Bahçe Katı & Deniz Terası"
    },
    spa: {
        title: "Spa & Masaj Merkezi",
        img: "/images/otel/Gemini_Generated_Image_3de41ba31445af29 (6).jpeg",
        desc: "Günün yorgunluğunu geride bırakabileceğiniz spa merkezimizde ısıtmalı kapalı havuz, sauna, buhar odası ve profesyonel terapistler eşliğinde masaj odaları bulunmaktadır.",
        info: "<strong>Çalışma Saatleri:</strong> 09:00 – 21:00<br><strong>Hizmetler:</strong> İsveç & Aromaterapi Masajı, Sauna, Buhar Odası<br><strong>Not:</strong> Masaj randevularınızı resepsiyondan oluşturabilirsiniz."
    },
    havuz: {
        title: "Havuz & Dinlenme Alanı",
        img: "/images/otel/Gemini_Generated_Image_3de41ba31445af29 (2).jpeg",
        desc: "Panoramik manzaralı havuzumuz, şezlong alanlarımız ve ferah oturma salonumuzla hem yaz tatilinin hem de şehirden uzak huzurlu bir molanın tadını çıkarabilirsiniz.",
        info: "<strong>Havuz Saatleri:</strong> 08:00 – 20:00<br><strong>Oturma Alanı:</strong> 24 Saat Açık<br><strong>Olanaklar:</strong> Ücretsiz havlu hizmeti, şezlong & şemsiye, içecek servisi"
    }
};

function deneyimDetayAc(tip) {
    const d = DENEYIM_DETAYLARI[tip];
    if (!d) return;
    document.getElementById("dmImg").src = d.img;
    document.getElementById("dmImg").alt = d.title;
    document.getElementById("dmTitle").textContent = d.title;
    document.getElementById("dmDesc").textContent = d.desc;
    document.getElementById("dmInfo").innerHTML = d.info;
    document.getElementById("deneyimModal").classList.remove("hidden");
}

function deneyimDetayKapat() {
    document.getElementById("deneyimModal").classList.add("hidden");
}
