const urlGozetimParam = new URLSearchParams(window.location.search).get("gozetim") === "1";
const adminGozetimToken = localStorage.getItem("admin_jwt_token") || "";
const adminGozetimRole = localStorage.getItem("admin_jwt_role") || "";
const adminGozetimUser = localStorage.getItem("admin_jwt_user") || "admin";
const adminOturumGecerli = Boolean(adminGozetimToken && adminGozetimRole.toLowerCase().includes("yonetici"));
if (urlGozetimParam && adminOturumGecerli) {
    try { sessionStorage.setItem("admin_musteri_gozetim", "1"); } catch (e) {}
} else if (!adminOturumGecerli) {
    try { sessionStorage.removeItem("admin_musteri_gozetim"); } catch (e) {}
}
const adminMusteriModu = adminOturumGecerli && (urlGozetimParam || sessionStorage.getItem("admin_musteri_gozetim") === "1");

let token = adminMusteriModu ? "" : (localStorage.getItem("guest_jwt_token") || "");
let currentUser = adminMusteriModu ? "" : (localStorage.getItem("guest_jwt_user") || "");
let currentRole = adminMusteriModu ? "" : (localStorage.getItem("guest_jwt_role") || "");
let currentMisafirId = adminMusteriModu ? "" : (localStorage.getItem("guest_misafir_id") || "");
let tumOdalar = [];

function adminPanelineDon() {
    try { sessionStorage.removeItem("admin_musteri_gozetim"); } catch (e) {}
    window.location.href = "/admin";
}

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

let guestOnayCallback = null;

function toggleGuestSidebar(force) {
    const sb = document.getElementById("guestSidebar");
    const bd = document.getElementById("guestSidebarBackdrop");
    if (!sb) return;
    const ac = typeof force === "boolean" ? force : !sb.classList.contains("open");
    sb.classList.toggle("open", ac);
    bd?.classList.toggle("hidden", !ac);
}

function guestOnayIste(baslik, mesaj, onConfirm) {
    guestOnayCallback = onConfirm;
    document.getElementById("gcModalBaslik").textContent = baslik;
    document.getElementById("gcModalMesaj").textContent = mesaj;
    document.getElementById("guestConfirmModal")?.classList.remove("hidden");
}

function guestConfirmKapat() {
    document.getElementById("guestConfirmModal")?.classList.add("hidden");
    guestOnayCallback = null;
}

async function guestConfirmCalistir() {
    const cb = guestOnayCallback;
    guestConfirmKapat();
    if (typeof cb === "function") await cb();
}

async function withSubmitLock(form, asyncFn) {
    const btn = form?.querySelector('button[type="submit"]');
    const eski = btn ? btn.textContent : "";
    if (btn) {
        if (btn.disabled) return;
        btn.disabled = true;
        btn.textContent = "İşleniyor...";
    }
    try {
        return await asyncFn();
    } finally {
        if (btn) {
            btn.disabled = false;
            btn.textContent = eski;
        }
    }
}

document.addEventListener("keydown", (e) => {
    if (e.key === "Escape") {
        closeAuthModal();
        closeRezModal();
        closeKvkkModal();
        deneyimDetayKapat();
        guestConfirmKapat();
        toggleGuestSidebar(false);
    }
});

function misafirIdInputlariniSenkronizeEt() {
    const isGuest = Boolean(token && (currentRole || "").toLowerCase() === "misafir");
    const modalMis = document.getElementById("modalMisafirId");
    const guestMis = document.getElementById("guestMisafirId");
    const wrap = document.getElementById("misafirIdKontrolWrap");
    if (wrap) wrap.classList.add("hidden");
    if (isGuest && currentMisafirId) {
        if (modalMis) modalMis.value = currentMisafirId;
        if (guestMis) guestMis.value = currentMisafirId;
    } else {
        if (modalMis) modalMis.value = "";
        if (guestMis) guestMis.value = "";
    }
    if (modalMis) modalMis.readOnly = Boolean(isGuest && currentMisafirId);
    if (guestMis) guestMis.readOnly = Boolean(isGuest && currentMisafirId);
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

// ============================================================
// ROL VE EKRAN YÖNETİMİ (KULLANICI vs YÖNETİCİ)
// ============================================================
function renderAuthAndWorkspace() {
    if (token && (currentRole || "").toLowerCase() !== "misafir") {
        token = "";
        currentUser = "";
        currentRole = "";
        currentMisafirId = "";
        localStorage.removeItem("guest_jwt_token");
        localStorage.removeItem("guest_jwt_user");
        localStorage.removeItem("guest_jwt_role");
        localStorage.removeItem("guest_misafir_id");
    }

    const adminBanner = document.getElementById("guestAdminBanner");
    const adminNavWrap = document.getElementById("guestAdminNavWrap");
    const adminActorLabel = document.getElementById("guestAdminActorLabel");
    if (adminBanner) adminBanner.style.display = adminMusteriModu ? "flex" : "none";
    adminBanner?.classList.toggle("hidden", !adminMusteriModu);
    adminNavWrap?.classList.toggle("hidden", !adminMusteriModu);
    if (adminActorLabel) adminActorLabel.textContent = adminGozetimUser;

    const authBox = document.getElementById("authStatus");
    if (authBox) {
        if (adminMusteriModu) {
            authBox.innerHTML = `
                <div>
                    <div style="font-size:0.84rem;color:#ffffff;font-weight:600;">${escapeHtml(adminGozetimUser)}</div>
                    <span style="font-size:0.72rem;color:#d4af37;display:block;">Yönetici (Müşteri Önizleme)</span>
                </div>
            `;
        } else if (token) {
            authBox.innerHTML = `
                <div style="margin-bottom:8px;">
                    <div style="font-size:0.84rem;color:#ffffff;font-weight:600;">${escapeHtml(currentUser)}</div>
                    <span style="font-size:0.72rem;color:#d4af37;display:block;">Misafir</span>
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

    switchMode("guest");
}

function switchMode(mode) {
    const guestWs = document.getElementById("guestWorkspace");
    const navMenu = document.getElementById("navMenu");
    if (!guestWs || !navMenu) return;

    guestWs.classList.remove("hidden");
    const profilBtn = (token && (currentRole || "").toLowerCase() === "misafir")
        ? `<button class="nav-btn" data-tab="profil" onclick="showGuestTab('profil', this)">Profilim &amp; KVKK</button>`
        : "";
    navMenu.innerHTML = `
        <button class="nav-btn" data-tab="anasayfa" onclick="showGuestTab('anasayfa', this)">Ana Sayfa</button>
        <button class="nav-btn" data-tab="odalar" onclick="showGuestTab('odalar', this)">Odalarımız</button>
        <button class="nav-btn" data-tab="fiyatlar" onclick="showGuestTab('fiyatlar', this)">Fiyat Politikası</button>
        <button class="nav-btn" data-tab="rezervasyonlar" onclick="showGuestTab('rezervasyonlar', this)">Rezervasyonlarım</button>
        <button class="nav-btn" data-tab="yorumlar" onclick="showGuestTab('yorumlar', this)">Puan &amp; Yorumlar</button>
        ${profilBtn}
    `;
    const gecerliSekmeler = ["anasayfa", "odalar", "fiyatlar", "rezervasyonlar", "yorumlar", "profil"];
    const hashTab = (window.location.hash || "").replace("#", "");
    const savedTab = gecerliSekmeler.includes(hashTab)
        ? hashTab
        : (sessionStorage.getItem("guest_active_tab") || "anasayfa");
    const activeBtn = navMenu.querySelector(`.nav-btn[data-tab="${savedTab}"]`) || navMenu.querySelector(".nav-btn");
    showGuestTab(savedTab, activeBtn);
}

function showGuestTab(tab, btn) {
    const gecerliSekmeler = ["anasayfa", "odalar", "fiyatlar", "rezervasyonlar", "yorumlar", "profil"];
    const hedefSekme = gecerliSekmeler.includes(tab) ? tab : "anasayfa";

    document.querySelectorAll(".sub-view").forEach(v => v.classList.remove("active"));
    document.querySelectorAll(".nav-btn").forEach(b => b.classList.remove("active"));
    const target = document.getElementById("guest-tab-" + hedefSekme);
    if (target) target.classList.add("active");
    const activeBtn = btn || document.querySelector(`#navMenu .nav-btn[data-tab="${hedefSekme}"]`);
    if (activeBtn) activeBtn.classList.add("active");

    toggleGuestSidebar(false);
    try { window.scrollTo({ top: 0, behavior: "smooth" }); } catch (e) {}

    try {
        sessionStorage.setItem("guest_active_tab", hedefSekme);
        if (window.location.hash !== "#" + hedefSekme) {
            history.replaceState(null, "", window.location.pathname + window.location.search + "#" + hedefSekme);
        }
    } catch (e) {}

    if (hedefSekme === "odalar" && (!Array.isArray(tumOdalar) || !tumOdalar.length)) odalarGetir();
    if (hedefSekme === "fiyatlar") fiyatPolitikasiYukle();
    if (hedefSekme === "rezervasyonlar") misafirRezervasyonlariGetir();
    if (hedefSekme === "yorumlar") degerlendirmeleriGetir();
    if (hedefSekme === "profil" && token) profilYukle();
}

// ============================================================
// AUTH: GİRİŞ YAP & KAYIT OL
// ============================================================
function authFormlariniTemizle() {
    document.getElementById("loginForm")?.reset();
    document.getElementById("registerForm")?.reset();
    const rolEl = document.getElementById("regRol");
    if (rolEl) rolEl.value = "misafir";
    const kvkkEl = document.getElementById("regKvkkOnay");
    if (kvkkEl) kvkkEl.checked = false;
}

function openAuthModal(type = "login") {
    authFormlariniTemizle();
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
    await withSubmitLock(e.target, async () => {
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

            if ((data.rol || "").toLowerCase() !== "misafir") {
                throw new Error("Bu ekran yalnızca misafir girişi içindir. Resepsiyon için /resepsiyon, yönetici için /admin adresini kullanın.");
            }

            token = data.token;
            currentUser = data.kullaniciAdi || kullaniciAdi;
            currentRole = data.rol || "misafir";
            currentMisafirId = data.misafirId ? String(data.misafirId) : "";

            localStorage.setItem("guest_jwt_token", token);
            localStorage.setItem("guest_jwt_user", currentUser);
            localStorage.setItem("guest_jwt_role", currentRole);
            if (currentMisafirId) {
                localStorage.setItem("guest_misafir_id", currentMisafirId);
            } else {
                localStorage.removeItem("guest_misafir_id");
            }

            misafirIdInputlariniSenkronizeEt();
            authFormlariniTemizle();
            closeAuthModal();
            renderAuthAndWorkspace();
            showToast("Hoş geldiniz, " + currentUser);
        } catch (err) {
            showToast(err.message, true);
        }
    });
}

async function registerYap(e) {
    e.preventDefault();
    const ad = document.getElementById("regAd").value.trim();
    const soyad = document.getElementById("regSoyad").value.trim();
    const kimlikNo = document.getElementById("regKimlikNo").value.trim();
    const telefon = document.getElementById("regTelefon").value.trim();
    const dogumTarihi = document.getElementById("regDogumTarihi").value;
    const eposta = document.getElementById("regEposta").value.trim();
    const adres = document.getElementById("regAdres").value.trim();
    const kullaniciAdi = document.getElementById("regUser").value.trim();
    const sifre = document.getElementById("regPass").value;
    const rol = document.getElementById("regRol").value;
    const kvkkOnay = Boolean(document.getElementById("regKvkkOnay")?.checked);

    if (!tcKimlikGecerliMi(kimlikNo)) {
        showToast("Lütfen 11 haneli bir T.C. Kimlik Numarası girin.", true);
        return;
    }
    if (!kvkkOnay) {
        showToast("Kayıt olabilmek için KVKK Aydınlatma Metni'ni onaylamalısınız.", true);
        return;
    }

    await withSubmitLock(e.target, async () => {
        try {
            const res = await fetch("/api/auth/register", {
                method: "POST",
                headers: { "Content-Type": "application/json" },
                body: JSON.stringify({
                    ad,
                    soyad,
                    kimlikNo,
                    telefon,
                    eposta,
                    dogumTarihi,
                    adres,
                    kullaniciAdi,
                    sifre,
                    rol,
                    kvkkOnay,
                    misafirId: null
                })
            });
            const data = await res.json().catch(() => ({}));
            if (!res.ok) throw new Error(data.message || "Kayıt işlemi başarısız.");

            token = data.token;
            currentUser = data.kullaniciAdi || kullaniciAdi;
            currentRole = data.rol || rol;
            currentMisafirId = data.misafirId ? String(data.misafirId) : "";

            localStorage.setItem("guest_jwt_token", token);
            localStorage.setItem("guest_jwt_user", currentUser);
            localStorage.setItem("guest_jwt_role", currentRole);
            if (currentMisafirId) {
                localStorage.setItem("guest_misafir_id", currentMisafirId);
            }

            misafirIdInputlariniSenkronizeEt();
            authFormlariniTemizle();
            closeAuthModal();
            renderAuthAndWorkspace();
            showToast("Hesabınız oluşturuldu! Hoş geldiniz, " + currentUser);
        } catch (err) {
            showToast(err.message, true);
        }
    });
}

function logout() {
    token = "";
    currentUser = "";
    currentRole = "";
    currentMisafirId = "";
    localStorage.removeItem("guest_jwt_token");
    localStorage.removeItem("guest_jwt_user");
    localStorage.removeItem("guest_jwt_role");
    localStorage.removeItem("guest_misafir_id");
    authFormlariniTemizle();
    ["profilTel", "profilEposta", "profilAdres", "modalTelefon", "modalEposta", "modalAdres"].forEach(id => {
        const el = document.getElementById(id);
        if (el) el.value = "";
    });
    const profilOzet = document.getElementById("profilOzetKutu");
    if (profilOzet) profilOzet.textContent = "Profil bilgilerinizi görmek için lütfen giriş yapın.";
    misafirIdInputlariniSenkronizeEt();
    renderAuthAndWorkspace();
    showToast("Oturum kapatıldı.");
}

// ============================================================
// ODALAR VİTRİNİ & REZERVASYON
// ============================================================
async function odalarGetir() {
    const grid = document.getElementById("roomsGrid");
    if (grid) {
        grid.innerHTML = `<div class="loading-state"><span class="spinner-inline"></span><span>Odalar yükleniyor...</span></div>`;
    }
    try {
        const res = await fetch("/api/odalar");
        if (!res.ok) throw new Error("Odalar alınamadı.");
        tumOdalar = await res.json();
        odalarFiltrele();
    } catch (err) {
        if (grid) {
            grid.innerHTML = `<div class="error-state"><p>Odalar yüklenirken bir sorun oluştu.</p><button type="button" class="btn-outline-dark" onclick="odalarGetir()">Tekrar Dene</button></div>`;
        }
        showToast("Odalar yüklenirken hata oluştu.", true);
    }
}

async function tumOdalariGoster() {
    const tipEl = document.getElementById("filtreOdaTipi");
    const durumEl = document.getElementById("filtreDurum");
    if (tipEl) tipEl.value = "ALL";
    if (durumEl) durumEl.value = "ALL";
    await odalarGetir();
}

async function odalariTariheGoreAra() {
    const giris = document.getElementById("girisTarihi")?.value;
    const cikis = document.getElementById("cikisTarihi")?.value;
    const tip = document.getElementById("filtreOdaTipi")?.value || "ALL";
    const durum = document.getElementById("filtreDurum")?.value || "ALL";

    if ((giris || cikis) && !tarihleriDogrula(giris, cikis, true)) {
        return;
    }

    const grid = document.getElementById("roomsGrid");
    if (grid) {
        grid.innerHTML = `<div class="loading-state"><span class="spinner-inline"></span><span>Müsait odalar aranıyor...</span></div>`;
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
        if (grid) {
            grid.innerHTML = `<div class="error-state"><p>${escapeHtml(err.message)}</p><button type="button" class="btn-outline-dark" onclick="odalarGetir()">Tüm Odaları Göster</button></div>`;
        }
        showToast(err.message, true);
    }
}

function odaDetayinaGit(odaId) {
    window.location.href = `/oda-detay.html?id=${odaId}`;
}

function resolveOdaGorseli(oda) {
    return (Array.isArray(oda.gorseller) && oda.gorseller.length > 0 && oda.gorseller[0].url)
        ? oda.gorseller[0].url
        : (oda.kapakUrl || oda.kapakGorselUrl || oda.gorselUrl || "");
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
        const taban = Number(o.temelFiyat ?? (o.odaTipi ? o.odaTipi.temelFiyat : 1500));
        const kat = Number(o.kat || 1);
        const katFarki = Number(o.katFarki ?? (kat > 1 ? (kat - 1) * 200 : 0));
        const manzara = o.manzara || "";
        const manzaraFarki = Number(o.manzaraFarki ?? (manzara.toLowerCase().includes("deniz") ? 300 : 0));
        const fiyat = Number(o.guncelFiyat ?? (taban + katFarki + manzaraFarki));
        const kapasite = o.kapasite ?? (o.odaTipi ? o.odaTipi.kapasite : 2);
        const aciklama = o.aciklama || o.odaTipi?.aciklama || "Modern tasarımlı, konforlu ve ferah otel odası.";
        const imgUrl = resolveOdaGorseli(o);
        const durumKod = String(o.durum || "bos").toLowerCase();
        const durumEtiketler = { bos: "Boş / Müsait", dolu: "Dolu", temizlikte: "Temizlikte", bakimda: "Bakımda" };
        const durumSinif = ["bos", "dolu", "temizlikte", "bakimda"].includes(durumKod) ? `status-${durumKod}` : "status-bos";

        return `
        <div class="room-card" style="cursor:pointer;" onclick="odaDetayinaGit(${Number(o.id)})">
            <div class="room-img-wrap">
                ${imgUrl
                    ? `<img src="${escapeHtml(imgUrl)}" alt="Oda ${escapeHtml(o.odaNumarasi)}">`
                    : `<div class="room-no-photo">Bu oda için henüz fotoğraf yüklenmemiş.</div>`}
                <span class="room-badge ${durumSinif}">
                    ${escapeHtml(durumEtiketler[durumKod] || o.durum)}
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
                        ${manzara ? `<span class="amenity-tag">${escapeHtml(manzara)}</span>` : ''}
                        <span class="amenity-tag">Ücretsiz Wi-Fi</span>
                    </div>
                </div>
                <div class="room-footer" style="display:flex;align-items:center;justify-content:space-between;gap:8px;">
                    <span class="price">${fiyat.toFixed(0)} ₺ <small style="font-weight:400;font-size:0.75rem;">/ gece</small></span>
                    <div style="display:flex;gap:6px;">
                        <button type="button" class="btn-outline" style="padding:0.45rem 0.8rem;" onclick="event.stopPropagation(); odaDetayinaGit(${Number(o.id)})">
                            Detaylar
                        </button>
                        ${durumKod === 'bakimda'
                            ? `<button type="button" class="btn-outline" style="padding:0.45rem 0.9rem;" disabled>Bakımda</button>`
                            : `<button type="button" class="btn-gold" style="padding:0.45rem 0.9rem;" onclick="event.stopPropagation(); rezModalAcById(${Number(o.id)})">Rezerve Et</button>`}
                    </div>
                </div>
            </div>
        </div>`;
    }).join("");
}

let fpPolitikaData = null;

async function fiyatPolitikasiYukle() {
    const container = document.getElementById("guestFiyatPolitikasiIcerik");
    if (!container) return;
    container.innerHTML = `<div class="card"><div class="loading-state"><span class="spinner-inline"></span><span>Fiyat politikası yükleniyor...</span></div></div>`;
    try {
        const res = await fetch("/api/odalar/fiyat-politikasi");
        const data = await res.json().catch(() => ({}));
        if (!res.ok) throw new Error(data.message || "Fiyat politikası alınamadı.");
        fpPolitikaData = data;

        const katFark = Number(data.katBasinaFark ?? 200);
        const denizFark = Number(data.denizManzaraFarki ?? 300);
        const ormanFark = Number(data.ormanManzaraFarki ?? 0);
        const katOdaSayisi = Number(data.katBasinaOdaSayisi ?? 8);
        const yazYuzde = Number(data.yazCarpaniYuzde ?? 20);
        const hsYuzde = Number(data.haftaSonuCarpaniYuzde ?? 15);
        const tipler = Array.isArray(data.odaTipleri) ? data.odaTipleri : [];
        const sezonlar = Array.isArray(data.sezonFiyatlari) ? data.sezonFiyatlari : [];
        const hizmetler = Array.isArray(data.ekHizmetler) ? data.ekHizmetler : [];

        const tipSatirlari = tipler.map(t => {
            const taban = Number(t.temelFiyat || 0);
            const denizTaban = taban + denizFark;
            return `<tr>
                <td><strong>${escapeHtml(t.tipAdi)}</strong></td>
                <td>Maks. ${Number(t.kapasite || 2)} Kişi</td>
                <td><strong>${taban.toFixed(0)} ₺</strong></td>
                <td><strong>${denizTaban.toFixed(0)} ₺</strong></td>
                <td>+${katFark.toFixed(0)} ₺ / kat</td>
            </tr>`;
        }).join("");

        const tipOpts = tipler.map(t =>
            `<option value="${Number(t.id)}" data-taban="${Number(t.temelFiyat || 0)}">${escapeHtml(t.tipAdi)}</option>`
        ).join("");

        const sezonHtml = sezonlar.length
            ? `<table>
                <thead><tr><th>Oda Tipi</th><th>Başlangıç</th><th>Bitiş</th><th>Sezon Taban Fiyatı</th></tr></thead>
                <tbody>${sezonlar.map(s => `
                    <tr>
                        <td><strong>${escapeHtml(s.tipAdi)}</strong></td>
                        <td><span class="date-badge">${escapeHtml(s.baslangicTarihi)}</span></td>
                        <td><span class="date-badge">${escapeHtml(s.bitisTarihi)}</span></td>
                        <td><strong>${Number(s.gecelikFiyat || 0).toFixed(2)} ₺</strong></td>
                    </tr>`).join("")}
                </tbody>
               </table>`
            : `<p class="muted" style="text-align:left;padding:0.5rem 0;">Şu an tanımlı özel sezon fiyatı bulunmamaktadır.</p>`;

        const hizmetHtml = hizmetler.length
            ? `<table>
                <thead><tr><th>Ek Hizmet</th><th>Birim Ücret</th></tr></thead>
                <tbody>${hizmetler.map(h => `
                    <tr>
                        <td><strong>${escapeHtml(h.hizmetAdi)}</strong></td>
                        <td>${Number(h.birimFiyat || 0).toFixed(2)} ₺</td>
                    </tr>`).join("")}
                </tbody>
               </table>`
            : `<p class="muted" style="text-align:left;padding:0.5rem 0;">Ek hizmet kaydı bulunamadı.</p>`;

        container.innerHTML = `
            <div class="card" style="margin-bottom:1.25rem;">
                <h4 style="margin-bottom:0.5rem;color:var(--navy);">Fiyat Hesaplama Formülü</h4>
                <div class="summary-box" style="margin-bottom:1rem;font-size:0.95rem;">
                    <strong>Gecelik Oda Fiyatı</strong> = Oda Tipi Taban Fiyatı + (Kat - 1) × ${katFark.toFixed(0)} ₺ + Cephe Farkı
                </div>
                <div class="stats-grid" style="margin-bottom:0;">
                    <div class="stat-card">
                        <span>1. Kural: Kat Farkı</span>
                        <strong style="font-size:1.35rem;">+${katFark.toFixed(0)} ₺ / kat</strong>
                        <small style="color:#64748b;display:block;margin-top:4px;">1. kat taban fiyattadır. Kat sayısı kaç olursa olsun her üst kat için (Kat - 1) × ${katFark.toFixed(0)} ₺ eklenir.</small>
                    </div>
                    <div class="stat-card">
                        <span>2. Kural: Ön Cephe (Deniz)</span>
                        <strong style="font-size:1.35rem;">+${denizFark.toFixed(0)} ₺</strong>
                        <small style="color:#64748b;display:block;margin-top:4px;">Her katta ${katOdaSayisi} oda bulunur; ilk 4 oda (x01–x04) ön cephe deniz manzaralıdır.</small>
                    </div>
                    <div class="stat-card">
                        <span>3. Kural: Arka Cephe (Orman)</span>
                        <strong style="font-size:1.35rem;">+${ormanFark.toFixed(0)} ₺</strong>
                        <small style="color:#64748b;display:block;margin-top:4px;">Kalan 4 oda (x05–x08) arka cephe orman manzaralıdır; ek cephe ücreti yoktur.</small>
                    </div>
                </div>
            </div>

            <div class="card" style="margin-bottom:1.25rem;">
                <h4 style="margin-bottom:0.35rem;color:var(--navy);">Oda Tipi Taban Fiyatları</h4>
                <p class="subtitle" style="margin-bottom:0.85rem;">Aşağıdaki tutarlar 1. kat başlangıç fiyatlarıdır; üst katlara çıkıldıkça her kat için otomatik olarak +${katFark.toFixed(0)} ₺ eklenir.</p>
                <div class="table-wrap">
                    <table>
                        <thead>
                            <tr>
                                <th>Oda Tipi</th>
                                <th>Kapasite</th>
                                <th>Taban Fiyat (1. Kat — Orman)</th>
                                <th>1. Kat — Ön Cephe (Deniz)</th>
                                <th>Üst Kat Artışı</th>
                            </tr>
                        </thead>
                        <tbody>${tipSatirlari}</tbody>
                    </table>
                </div>
            </div>

            <div class="card" style="margin-bottom:1.25rem;">
                <h4 style="margin-bottom:0.35rem;color:var(--navy);">Gecelik Fiyat Hesaplayıcı</h4>
                <p class="subtitle" style="margin-bottom:0.85rem;">İstediğiniz oda tipini, kat numarasını (sınır yok) ve cepheyi seçerek gecelik fiyatı anında görebilirsiniz.</p>
                <div class="search-widget" style="box-shadow:none;padding:0;grid-template-columns:repeat(auto-fit,minmax(180px,1fr));">
                    <div class="widget-field">
                        <label for="fpCalcTip">Oda Tipi</label>
                        <select id="fpCalcTip" onchange="guestFiyatHesapla()">${tipOpts}</select>
                    </div>
                    <div class="widget-field">
                        <label for="fpCalcKat">Kat</label>
                        <input type="number" id="fpCalcKat" min="1" value="1" oninput="guestFiyatHesapla()" onchange="guestFiyatHesapla()">
                    </div>
                    <div class="widget-field">
                        <label for="fpCalcCephe">Cephe / Manzara</label>
                        <select id="fpCalcCephe" onchange="guestFiyatHesapla()">
                            <option value="orman">Arka Cephe — Orman (x05–x08)</option>
                            <option value="deniz">Ön Cephe — Deniz (x01–x04)</option>
                        </select>
                    </div>
                </div>
                <div id="fpCalcSonuc" class="summary-box" style="margin-top:0.9rem;"></div>
            </div>

            <div class="two-col">
                <div class="card">
                    <h4 style="margin-bottom:0.5rem;color:var(--navy);">Sezon, Hafta Sonu ve Kampanya Kuralları</h4>
                    <ul style="font-size:0.88rem;color:#334155;line-height:1.7;padding-left:1.2rem;margin-bottom:1rem;">
                        <li>Tanımlı bir <strong>sezon fiyatı</strong> varsa ilgili tarihlerde oda tipinin taban fiyatı yerine sezon taban fiyatı kullanılır; kat ve cephe farkları yine eklenir.</li>
                        <li>Sezon fiyatı tanımlı değilse <strong>yaz döneminde</strong> (Haziran – Ağustos) taban fiyata <strong>+%${yazYuzde}</strong> uygulanır.</li>
                        <li><strong>Hafta sonu</strong> gecelerinde (Cuma ve Cumartesi) taban fiyata <strong>+%${hsYuzde}</strong> uygulanır.</li>
                        <li>Geçerli <strong>kampanya / indirim kodu</strong> kullanıldığında toplam konaklama tutarı üzerinden indirim düşülür.</li>
                    </ul>
                    <h5 style="margin-bottom:0.4rem;color:var(--navy);">Tanımlı Özel Sezon Fiyatları</h5>
                    <div class="table-wrap">${sezonHtml}</div>
                </div>

                <div class="card">
                    <h4 style="margin-bottom:0.5rem;color:var(--navy);">Ek Hizmet Ücretleri</h4>
                    <p class="subtitle" style="margin-bottom:0.75rem;">İsteğe bağlı olarak rezervasyon sırasında veya konaklama esnasında eklenebilen hizmetlerin güncel ücretleridir.</p>
                    <div class="table-wrap">${hizmetHtml}</div>
                </div>
            </div>
        `;
        guestFiyatHesapla();
    } catch (err) {
        container.innerHTML = `<div class="card"><div class="error-state"><p>${escapeHtml(err.message)}</p><button type="button" class="btn-outline-dark" onclick="fiyatPolitikasiYukle()">Tekrar Dene</button></div></div>`;
    }
}

function guestFiyatHesapla() {
    const tipSel = document.getElementById("fpCalcTip");
    const katEl = document.getElementById("fpCalcKat");
    const cepheEl = document.getElementById("fpCalcCephe");
    const sonucEl = document.getElementById("fpCalcSonuc");
    if (!tipSel || !katEl || !cepheEl || !sonucEl) return;

    const katFarkBirim = Number(fpPolitikaData?.katBasinaFark ?? 200);
    const denizFarkBirim = Number(fpPolitikaData?.denizManzaraFarki ?? 300);
    const ormanFarkBirim = Number(fpPolitikaData?.ormanManzaraFarki ?? 0);

    const opt = tipSel.options[tipSel.selectedIndex];
    const taban = parseFloat(opt?.dataset?.taban || "0");
    const katHam = parseInt(katEl.value || "1", 10);
    const kat = isNaN(katHam) || katHam < 1 ? 1 : katHam;
    const katFarki = (kat - 1) * katFarkBirim;
    const cepheFarki = cepheEl.value === "deniz" ? denizFarkBirim : ormanFarkBirim;
    const toplam = taban + katFarki + cepheFarki;

    sonucEl.innerHTML = `Taban <strong>${taban.toFixed(0)} ₺</strong> + Kat Farkı ((${kat} - 1) × ${katFarkBirim.toFixed(0)} ₺ = <strong>${katFarki.toFixed(0)} ₺</strong>) + Cephe Farkı <strong>${cepheFarki.toFixed(0)} ₺</strong> = <strong style="font-size:1.05rem;color:var(--navy);">Gecelik ${toplam.toFixed(0)} ₺</strong>`;
}

function rezModalAcById(odaId) {
    const o = (Array.isArray(tumOdalar) ? tumOdalar : []).find(x => Number(x.id) === Number(odaId));
    if (!o) return;
    if (String(o.durum || "").toLowerCase() === "bakimda") {
        showToast("Bakımda olan odaya rezervasyon yapılamaz.", true);
        return;
    }
    const tip = o.tipAdi || (o.odaTipi ? o.odaTipi.tipAdi : "Standart");
    const taban = Number(o.temelFiyat ?? (o.odaTipi ? o.odaTipi.temelFiyat : 1500));
    const kat = Number(o.kat || 1);
    const katFarki = Number(o.katFarki ?? (kat > 1 ? (kat - 1) * 200 : 0));
    const manzara = o.manzara || "";
    const manzaraFarki = Number(o.manzaraFarki ?? (manzara.toLowerCase().includes("deniz") ? 300 : 0));
    const fiyat = Number(o.guncelFiyat ?? (taban + katFarki + manzaraFarki));
    const kapasite = o.kapasite ?? (o.odaTipi ? o.odaTipi.kapasite : 2);
    const bilgiEl = document.getElementById("modalOdaFiyatBilgi");
    if (bilgiEl) {
        bilgiEl.innerHTML = `<strong>${escapeHtml(kat)}. Kat</strong>${manzara ? ` • ${escapeHtml(manzara)}` : ''}<br>` +
            `Taban <strong>${taban.toFixed(0)} ₺</strong> + Kat Farkı <strong>${katFarki.toFixed(0)} ₺</strong> + Cephe Farkı <strong>${manzaraFarki.toFixed(0)} ₺</strong> = <strong>Gecelik ${fiyat.toFixed(0)} ₺</strong>`;
    }
    rezModalAc(Number(o.id), String(o.odaNumarasi || ""), String(tip), fiyat, Number(kapasite));
}

function rezModalAc(odaId, odaNo, tip, fiyat, kapasite = 6) {
    if (adminMusteriModu) {
        showToast("Yönetici önizleme modundasınız; bu ekran yalnızca müşteri görünümünü incelemek içindir.", true);
        return;
    }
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
            <label style="display:flex;align-items:center;gap:6px;font-weight:400;cursor:pointer;">
                <input type="checkbox" class="modal-ek-hizmet-cb" value="${Number(h.id)}" data-fiyat="${Number(h.fiyat)}" onchange="rezModalOzetGuncelle()" style="width:auto;">
                <span>${escapeHtml(h.ad)}</span>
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
    if (!document.getElementById("rezKvkkOnay")?.checked) {
        showToast("Lütfen KVKK Aydınlatma Metni ve iptal koşullarını onaylayın.", true);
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

    await withSubmitLock(e.target, async () => {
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
    });
}

async function misafirRezervasyonlariGetir() {
    const tbody = document.getElementById("rezTableBody");
    if (!tbody) return;
    if (adminMusteriModu) {
        tbody.innerHTML = `<tr><td colspan="10" class="muted" style="padding:1.5rem;">Yönetici önizleme modundasınız; bu ekran yalnızca müşteri görünümünü incelemek içindir. Rezervasyon kayıtlarını <button type="button" class="btn-gold" style="padding:0.35rem 0.85rem;margin-left:6px;" onclick="adminPanelineDon()">Yönetici Paneli</button> üzerinden inceleyebilirsiniz.</td></tr>`;
        return;
    }
    if (!token) {
        tbody.innerHTML = `<tr><td colspan="10" class="muted" style="padding:1.5rem;">Rezervasyonlarınızı görüntülemek için <button type="button" class="btn-gold" style="padding:0.35rem 0.85rem;margin-left:6px;" onclick="openAuthModal('login')">Giriş Yapın</button></td></tr>`;
        return;
    }
    const id = currentMisafirId || document.getElementById("guestMisafirId")?.value || "";
    tbody.innerHTML = `<tr><td colspan="10" class="muted"><span class="spinner-inline" style="width:18px;height:18px;vertical-align:middle;margin-right:6px;"></span>Yükleniyor...</td></tr>`;

    try {
        const res = await fetch("/api/rezervasyonlar/misafir/" + encodeURIComponent(id), {
            headers: { "Authorization": "Bearer " + token }
        });
        const data = await res.json().catch(() => ({}));
        if (!res.ok) throw new Error(data.message || "Rezervasyonlar alınamadı.");

        if (!Array.isArray(data) || !data.length) {
            tbody.innerHTML = `<tr><td colspan="10" class="muted">Henüz bir rezervasyon kaydınız bulunmuyor.</td></tr>`;
            return;
        }

        const durumSinifMap = { onayli: "status-bos", aktif: "status-bos", beklemede: "status-temizlikte", iptal: "status-dolu", tamamlandi: "status-bakimda" };
        tbody.innerHTML = data.map(r => {
            const dKey = String(r.durum || "").toLowerCase();
            const pillClass = durumSinifMap[dKey] || "status-temizlikte";
            const olusturma = r.olusturmaTarihi ? String(r.olusturmaTarihi).replace("T", " ").slice(0, 16) : "-";
            return `
            <tr>
                <td>#${escapeHtml(r.id)}</td>
                <td>${escapeHtml(r.misafirAdSoyad)}</td>
                <td><strong>Oda ${escapeHtml(r.odaNumarasi)}</strong>${r.odaTipi ? ` <small>(${escapeHtml(r.odaTipi)})</small>` : ''}</td>
                <td><span class="date-badge">${escapeHtml(r.girisTarihi)}</span></td>
                <td><span class="date-badge">${escapeHtml(r.cikisTarihi)}</span></td>
                <td style="white-space:nowrap;font-size:0.8rem;color:#475569;">${escapeHtml(olusturma)}</td>
                <td>${escapeHtml(r.kisiSayisi)}</td>
                <td><strong>${Number(r.toplamTutar ?? 0).toFixed(2)} ₺</strong></td>
                <td><span class="status-pill ${pillClass}">${escapeHtml(r.durum)}</span></td>
                <td>
                    ${(r.durum === 'beklemede' || r.durum === 'onayli')
                        ? `<button class="btn-danger" onclick="rezervasyonIptal(${Number(r.id)})">İptal Et</button>`
                        : '-'}
                </td>
            </tr>`;
        }).join("");
    } catch (err) {
        tbody.innerHTML = `<tr><td colspan="10" class="muted" style="color:#991b1b;">${escapeHtml(err.message)} <button type="button" class="btn-outline-dark" style="padding:0.25rem 0.6rem;margin-left:6px;" onclick="misafirRezervasyonlariGetir()">Tekrar Dene</button></td></tr>`;
        showToast(err.message || "Rezervasyonlar alınamadı.", true);
    }
}

function rezervasyonIptal(id) {
    guestOnayIste("Rezervasyon İptali", `Rezervasyon #${id} iptal edilsin mi? Ödenmiş bir tutar varsa iade olarak işaretlenir.`, async () => {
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
    });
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
        const container = document.getElementById("yorumlarListesi");
        if (container) {
            container.innerHTML = `<div class="error-state"><p>Yorumlar şu an yüklenemedi.</p><button type="button" class="btn-outline-dark" onclick="degerlendirmeleriGetir()">Tekrar Dene</button></div>`;
        }
    }
}

async function degerlendirmeGonder(e) {
    e.preventDefault();
    if (adminMusteriModu) {
        showToast("Yönetici önizleme modundasınız; bu ekran yalnızca müşteri görünümünü incelemek içindir.", true);
        return;
    }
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

    await withSubmitLock(e.target, async () => {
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
    });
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

function openKvkkModal() {
    document.getElementById("kvkkModal")?.classList.remove("hidden");
}

function closeKvkkModal() {
    document.getElementById("kvkkModal")?.classList.add("hidden");
}

function tcKimlikGecerliMi(tc) {
    return /^\d{11}$/.test(tc);
}

async function profilYukle() {
    const ozet = document.getElementById("profilOzetKutu");
    if (!ozet) return;
    if (!token) {
        ozet.textContent = "Profil bilgilerinizi görmek için lütfen giriş yapın.";
        return;
    }
    try {
        const res = await fetch("/api/misafir/profil", {
            headers: { "Authorization": "Bearer " + token }
        });
        const data = await res.json().catch(() => ({}));
        if (!res.ok) throw new Error(data.message || "Profil bilgileri alınamadı.");

        ozet.innerHTML = `
            <strong>Ad Soyad:</strong> ${escapeHtml(data.ad || "")} ${escapeHtml(data.soyad || "")}<br>
            <strong>T.C. Kimlik No (Maskeli):</strong> ${escapeHtml(data.kimlikNoMaskeli || "-")}<br>
            <strong>Sadakat Puanı:</strong> ${escapeHtml(data.sadakatPuani ?? 0)} Puan<br>
            <strong>KVKK Onayı:</strong> ${data.kvkkOnay ? `Onaylandı (${escapeHtml(data.kvkkVersiyon || "v1.0")})` : "Kayıtlı onay yok"}
        `;
        const telEl = document.getElementById("profTelefon");
        const epEl = document.getElementById("profEposta");
        const adrEl = document.getElementById("profAdres");
        if (telEl) telEl.value = data.telefon || "";
        if (epEl) epEl.value = data.eposta || "";
        if (adrEl) adrEl.value = data.adres || "";
    } catch (err) {
        ozet.textContent = err.message;
        showToast(err.message, true);
    }
}

async function profilGuncelle(e) {
    e.preventDefault();
    const telefon = document.getElementById("profTelefon")?.value?.trim() || "";
    const eposta = document.getElementById("profEposta")?.value?.trim() || "";
    const adres = document.getElementById("profAdres")?.value?.trim() || "";
    await withSubmitLock(e.target, async () => {
        try {
            const res = await fetch("/api/misafir/profil", {
                method: "PUT",
                headers: { "Content-Type": "application/json", "Authorization": "Bearer " + token },
                body: JSON.stringify({ telefon, eposta, adres })
            });
            const data = await res.json().catch(() => ({}));
            if (!res.ok) throw new Error(data.message || "Profil güncellenemedi.");
            showToast(data.mesaj || "Profil güncellendi.");
            profilYukle();
        } catch (err) {
            showToast(err.message, true);
        }
    });
}

async function kvkkVeriIndir() {
    try {
        const res = await fetch("/api/misafir/kvkk-veri-indir", {
            headers: { "Authorization": "Bearer " + token }
        });
        const data = await res.json().catch(() => ({}));
        if (!res.ok) throw new Error(data.message || "Veri dışa aktarımı alınamadı.");
        const blob = new Blob([JSON.stringify(data, null, 2)], { type: "application/json;charset=utf-8" });
        const url = URL.createObjectURL(blob);
        const a = document.createElement("a");
        a.href = url;
        a.download = `grand-aurelia-kvkk-verilerim.json`;
        document.body.appendChild(a);
        a.click();
        a.remove();
        setTimeout(() => URL.revokeObjectURL(url), 1000);
        showToast("Kişisel verileriniz JSON dosyası olarak indirildi.");
    } catch (err) {
        showToast(err.message, true);
    }
}

function kvkkAnonimlestir() {
    guestOnayIste(
        "Hesabı Anonimleştir",
        "Dikkat! Hesabınız ve kişisel verileriniz 6698 sayılı KVKK kapsamında geri döndürülemez biçimde anonimleştirilecektir. Devam etmek istiyor musunuz?",
        async () => {
            try {
                const res = await fetch("/api/misafir/kvkk-anonimlestir", {
                    method: "POST",
                    headers: { "Authorization": "Bearer " + token }
                });
                const data = await res.json().catch(() => ({}));
                if (!res.ok) throw new Error(data.message || "Anonimleştirme işlemi yapılamadı.");
                showToast(data.mesaj || "Hesabınız anonimleştirildi.");
                setTimeout(() => {
                    localStorage.removeItem("guest_jwt_token");
                    localStorage.removeItem("guest_jwt_user");
                    localStorage.removeItem("guest_jwt_role");
                    localStorage.removeItem("guest_misafir_id");
                    window.location.href = "/";
                }, 1200);
            } catch (err) {
                showToast(err.message, true);
            }
        }
    );
}
