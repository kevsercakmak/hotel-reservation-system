let token = localStorage.getItem("jwt_token") || "";
let currentUser = localStorage.getItem("jwt_user") || "";
let currentRole = localStorage.getItem("jwt_role") || "";
let tumOdalar = [];

// Odaya ait özel görsel yoksa kullanılacak yedek görsel havuzu
const ODA_GORSELLERI = {
    Standart: [
        "https://images.unsplash.com/photo-1631049307264-da0ec9d70304?auto=format&fit=crop&w=800&q=80",
        "https://images.unsplash.com/photo-1595576508898-0ad5c879a061?auto=format&fit=crop&w=800&q=80"
    ],
    Deluxe: [
        "https://images.unsplash.com/photo-1618773928121-c32242e63f39?auto=format&fit=crop&w=800&q=80",
        "https://images.unsplash.com/photo-1590490360182-c33d57733427?auto=format&fit=crop&w=800&q=80"
    ],
    Suit: [
        "https://images.unsplash.com/photo-1582719478250-c89cae4dc85b?auto=format&fit=crop&w=800&q=80",
        "https://images.unsplash.com/photo-1578683010236-d716f9a3f461?auto=format&fit=crop&w=800&q=80"
    ]
};

document.addEventListener("DOMContentLoaded", () => {
    const today = new Date();
    const out = new Date(today);
    out.setDate(out.getDate() + 2);
    const girisEl = document.getElementById("girisTarihi");
    const cikisEl = document.getElementById("cikisTarihi");
    if (girisEl) girisEl.value = today.toISOString().split("T")[0];
    if (cikisEl) cikisEl.value = out.toISOString().split("T")[0];

    renderAuthAndWorkspace();
    odalarGetir();
    degerlendirmeleriGetir();
});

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
            const rolEtiket = currentRole.toLowerCase().includes("yonetici") ? "Yönetici" : "Misafir";
            authBox.innerHTML = `
                <span style="margin-right:10px;color:#d4af37;font-size:0.88rem;">● ${currentUser} (${rolEtiket})</span>
                <button class="btn-outline" onclick="logout()">Çıkış Yap</button>
            `;
        } else {
            authBox.innerHTML = `
                <button class="btn-outline" onclick="openAuthModal('login')">Giriş Yap</button>
                <button class="btn-gold" style="margin-left:6px;padding:0.5rem 1rem;" onclick="openAuthModal('register')">Kayıt Ol</button>
            `;
        }
    }

    if (token && currentRole.toLowerCase().includes("yonetici")) {
        window.location.href = "/admin";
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
            <button class="nav-btn active" onclick="showGuestTab('odalar', this)">Odalarımız</button>
            <button class="nav-btn" onclick="showGuestTab('rezervasyonlar', this)">Rezervasyonlarım</button>
            <button class="nav-btn" onclick="showGuestTab('yorumlar', this)">Puan & Yorumlar</button>
            ${adminBtn}
        `;
    }
}

function showGuestTab(tab, btn) {
    document.querySelectorAll(".sub-view").forEach(v => v.classList.remove("active"));
    document.querySelectorAll(".nav-btn").forEach(b => b.classList.remove("active"));
    const target = document.getElementById("guest-tab-" + tab);
    if (target) target.classList.add("active");
    if (btn) btn.classList.add("active");

    if (tab === "rezervasyonlar" && token) misafirRezervasyonlariGetir();
    if (tab === "yorumlar") degerlendirmeleriGetir();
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
        const data = await res.json();
        if (!res.ok) throw new Error(data.message || "Kullanıcı adı veya şifre hatalı.");

        token = data.token;
        currentUser = data.kullaniciAdi || kullaniciAdi;
        currentRole = data.rol || (kullaniciAdi.includes("admin") ? "yonetici" : "misafir");

        localStorage.setItem("jwt_token", token);
        localStorage.setItem("jwt_user", currentUser);
        localStorage.setItem("jwt_role", currentRole);
        if (data.misafirId) {
            localStorage.setItem("jwt_misafir_id", data.misafirId);
            const modalMis = document.getElementById("modalMisafirId");
            const guestMis = document.getElementById("guestMisafirId");
            if (modalMis) modalMis.value = data.misafirId;
            if (guestMis) guestMis.value = data.misafirId;
        }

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
        const data = await res.json();
        if (!res.ok) throw new Error(data.message || "Kayıt işlemi başarısız.");

        token = data.token;
        currentUser = data.kullaniciAdi || kullaniciAdi;
        currentRole = data.rol || rol;

        localStorage.setItem("jwt_token", token);
        localStorage.setItem("jwt_user", currentUser);
        localStorage.setItem("jwt_role", currentRole);
        if (data.misafirId) {
            localStorage.setItem("jwt_misafir_id", data.misafirId);
            const modalMis = document.getElementById("modalMisafirId");
            const guestMis = document.getElementById("guestMisafirId");
            if (modalMis) modalMis.value = data.misafirId;
            if (guestMis) guestMis.value = data.misafirId;
        }

        closeAuthModal();
        renderAuthAndWorkspace();
        showToast("Hesabınız oluşturuldu! Hoş geldiniz, " + currentUser);
    } catch (err) {
        showToast(err.message, true);
    }
}

function logout() {
    token = ""; currentUser = ""; currentRole = "";
    localStorage.removeItem("jwt_token");
    localStorage.removeItem("jwt_user");
    localStorage.removeItem("jwt_role");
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

function odaDetayinaGit(odaId) {
    window.location.href = `/oda-detay.html?id=${odaId}`;
}

function odalarFiltrele() {
    const tipFiltre = document.getElementById("filtreOdaTipi")?.value || "ALL";
    const durumFiltre = document.getElementById("filtreDurum")?.value || "ALL";

    const filtreli = (Array.isArray(tumOdalar) ? tumOdalar : []).filter(o => {
        const tipAd = o.odaTipi ? o.odaTipi.tipAdi : "Standart";
        const tipUygun = tipFiltre === "ALL" || tipAd.toLowerCase().includes(tipFiltre.toLowerCase());
        const durumUygun = durumFiltre === "ALL" || o.durum === durumFiltre;
        return tipUygun && durumUygun;
    });

    const badge = document.getElementById("odaSayisiBadge");
    if (badge) badge.textContent = filtreli.length + " Oda Listeleniyor";
    const grid = document.getElementById("roomsGrid");
    if (!grid) return;

    grid.innerHTML = filtreli.map(o => {
        const tip = o.odaTipi ? o.odaTipi.tipAdi : "Standart";
        const fiyat = o.odaTipi ? o.odaTipi.temelFiyat : 1500;
        const kapasite = o.odaTipi ? o.odaTipi.kapasite : 2;
        const gorselHavuzu = ODA_GORSELLERI[tip] || ODA_GORSELLERI.Standart;
        const ozelGorsel = (Array.isArray(o.gorseller) && o.gorseller.length > 0 && o.gorseller[0].url)
            ? o.gorseller[0].url
            : (o.kapakGorselUrl || o.gorselUrl || "");
        const imgUrl = ozelGorsel || gorselHavuzu[o.id % gorselHavuzu.length];
        const bosMu = o.durum === "bos";

        return `
        <div class="room-card" style="cursor:pointer;" onclick="odaDetayinaGit(${o.id})">
            <div class="room-img-wrap">
                <img src="${imgUrl}" alt="Oda ${o.odaNumarasi}">
                <span class="room-badge ${bosMu ? 'status-bos' : 'status-dolu'}">
                    ${bosMu ? 'Müsait' : o.durum}
                </span>
            </div>
            <div class="room-body">
                <div>
                    <div class="room-title-row">
                        <h4>Oda ${o.odaNumarasi} • ${tip}</h4>
                        <small style="color:#64748b;">${o.kat}. Kat</small>
                    </div>
                    <p style="color:#64748b;font-size:0.84rem;margin:6px 0;">
                        ${o.aciklama || o.odaTipi?.aciklama || 'Modern tasarımlı, konforlu ve ferah otel odası.'}
                    </p>
                    <div class="amenities">
                        <span class="amenity-tag">Maks. ${kapasite} Kişi</span>
                        <span class="amenity-tag">Ücretsiz Wi-Fi</span>
                        <span class="amenity-tag">Kahvaltı Dahil</span>
                    </div>
                </div>
                <div class="room-footer" style="display:flex;align-items:center;justify-content:space-between;gap:8px;">
                    <span class="price">${fiyat} ₺ <small style="font-weight:400;font-size:0.75rem;">/ gece</small></span>
                    <div style="display:flex;gap:6px;">
                        <button type="button" class="btn-outline" style="padding:0.45rem 0.8rem;" onclick="event.stopPropagation(); odaDetayinaGit(${o.id})">
                            Detaylar
                        </button>
                        <button type="button" class="btn-gold" style="padding:0.45rem 0.9rem;" onclick="event.stopPropagation(); rezModalAc(${o.id}, '${o.odaNumarasi}', '${tip}', ${fiyat})">
                            Rezerve Et
                        </button>
                    </div>
                </div>
            </div>
        </div>`;
    }).join("");
}

function rezModalAc(odaId, odaNo, tip, fiyat) {
    if (!token) {
        openAuthModal("login");
        showToast("Rezervasyon yapmak için lütfen giriş yapın veya kayıt olun.", true);
        return;
    }
    const giris = document.getElementById("girisTarihi").value;
    const cikis = document.getElementById("cikisTarihi").value;
    const gun = Math.max(1, Math.round((new Date(cikis) - new Date(giris)) / (1000 * 60 * 60 * 24)));
    const toplam = gun * fiyat;

    document.getElementById("seciliOdaId").value = odaId;
    document.getElementById("rezModalBaslik").textContent = `Oda ${odaNo} (${tip}) Rezervasyonu`;
    document.getElementById("rezOzetKutu").innerHTML = `
        <strong>Giriş:</strong> ${giris} &nbsp;|&nbsp; <strong>Çıkış:</strong> ${cikis}<br>
        <strong>Konaklama Süresi:</strong> ${gun} Gece<br>
        <strong>Tahmini Toplam Tutar:</strong> <span style="color:#0b132b;font-weight:700;">${toplam} ₺</span>
    `;
    document.getElementById("rezModal").classList.remove("hidden");
}

function closeRezModal() { document.getElementById("rezModal").classList.add("hidden"); }

async function rezervasyonOnayla(e) {
    e.preventDefault();
    const payload = {
        misafirId: parseInt(document.getElementById("modalMisafirId").value),
        odaId: parseInt(document.getElementById("seciliOdaId").value),
        girisTarihi: document.getElementById("girisTarihi").value,
        cikisTarihi: document.getElementById("cikisTarihi").value,
        kisiSayisi: parseInt(document.getElementById("modalKisiSayisi").value)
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
        const data = await res.json();
        if (!res.ok) throw new Error(data.message || "Rezervasyon oluşturulamadı.");

        closeRezModal();
        showToast("Rezervasyonunuz onaylandı! (Rezervasyon No: #" + data.id + ")");
        odalarGetir();
    } catch (err) {
        showToast(err.message, true);
    }
}

async function misafirRezervasyonlariGetir() {
    if (!token) return showToast("Önce giriş yapmalısınız.", true);
    const id = document.getElementById("guestMisafirId").value;

    try {
        const res = await fetch("/api/rezervasyonlar/misafir/" + id, {
            headers: { "Authorization": "Bearer " + token }
        });
        const list = await res.json();
        const tbody = document.getElementById("rezTableBody");

        if (!Array.isArray(list) || !list.length) {
            tbody.innerHTML = `<tr><td colspan="8" class="muted">Bu misafire ait rezervasyon bulunamadı.</td></tr>`;
            return;
        }

        tbody.innerHTML = list.map(r => `
            <tr>
                <td>#${r.id}</td>
                <td>${r.misafirAdSoyad}</td>
                <td><strong>Oda ${r.odaNumarasi}</strong></td>
                <td>${r.girisTarihi}</td>
                <td>${r.cikisTarihi}</td>
                <td>${r.kisiSayisi}</td>
                <td>${r.durum}</td>
                <td>
                    ${(r.durum === 'beklemede' || r.durum === 'onayli')
                        ? `<button class="btn-danger" onclick="rezervasyonIptal(${r.id})">İptal Et</button>`
                        : '-'}
                </td>
            </tr>
        `).join("");
    } catch (err) {
        showToast("Rezervasyonlar alınamadı.", true);
    }
}

async function rezervasyonIptal(id) {
    try {
        const res = await fetch(`/api/rezervasyonlar/${id}/iptal`, {
            method: "PUT",
            headers: { "Authorization": "Bearer " + token }
        });
        if (!res.ok) throw new Error("İptal işlemi başarısız.");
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

        const ort = (list.reduce((acc, item) => acc + item.puan, 0) / list.length).toFixed(1);
        const badge = document.getElementById("ortalamaPuanBadge");
        if (badge) badge.textContent = `★ ${ort} / 5.0 (${list.length} Yorum)`;

        container.innerHTML = list.map(y => `
            <div class="review-item">
                <div class="review-head">
                    <strong>${y.kullaniciAdi} ${y.odaNumarasi ? `(Oda ${y.odaNumarasi})` : ''}</strong>
                    <span class="stars">${"★".repeat(y.puan)}${"☆".repeat(5 - y.puan)}</span>
                </div>
                <p style="font-size:0.88rem;color:#334155;">${y.yorum}</p>
            </div>
        `).join("");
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
        puan: parseInt(document.getElementById("yorumPuan").value),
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
        const data = await res.json();
        if (!res.ok) throw new Error(data.message || "Değerlendirme gönderilemedi.");

        e.target.reset();
        showToast("Değerlendirmeniz için teşekkür ederiz!");
        degerlendirmeleriGetir();
    } catch (err) {
        showToast(err.message, true);
    }
}

// ============================================================
// YÖNETİCİ PANELİ İŞLEMLERİ
// ============================================================
async function aylikRaporGetir() {
    if (!token) return;
    const yil = document.getElementById("raporYil").value;
    const ay = document.getElementById("raporAy").value;

    try {
        const res = await fetch(`/api/raporlar/aylik-gelir?yil=${yil}&ay=${ay}`, {
            headers: { "Authorization": "Bearer " + token }
        });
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
        const list = await res.json();
        document.getElementById("temizlikTableBody").innerHTML = list.map(o => `
            <tr>
                <td><strong>${o.odaNumarasi}</strong></td>
                <td>${o.kat}</td>
                <td>${o.odaTipi}</td>
                <td>${o.durum}</td>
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
        const list = await res.json();
        const tbody = document.getElementById("gunlukHareketBody");
        if (!list.length) {
            tbody.innerHTML = `<tr><td colspan="4" class="muted">Bugün planlı giriş/çıkış yok.</td></tr>`;
            return;
        }
        tbody.innerHTML = list.map(r => `
            <tr><td>#${r.rezervasyonId}</td><td>${r.misafirAdSoyad}</td><td>${r.odaNumarasi}</td><td>${r.durum}</td></tr>
        `).join("");
    } catch (err) {}
}

function adminOdalariRender() {
    const tbody = document.getElementById("adminOdalarBody");
    if (!tbody) return;
    tbody.innerHTML = tumOdalar.map(o => `
        <tr>
            <td>${o.id}</td>
            <td><strong>${o.odaNumarasi}</strong></td>
            <td>${o.kat}</td>
            <td>${o.odaTipi ? o.odaTipi.tipAdi : '-'}</td>
            <td>${o.durum}</td>
            <td><button class="btn-danger" onclick="odaSil(${o.id})">Sil</button></td>
        </tr>
    `).join("");
}

async function yeniOdaEkle(e) {
    e.preventDefault();
    const payload = {
        odaNumarasi: document.getElementById("yeniOdaNo").value.trim(),
        kat: parseInt(document.getElementById("yeniOdaKat").value),
        odaTipiId: parseInt(document.getElementById("yeniOdaTipi").value),
        durum: "bos"
    };
    try {
        const res = await fetch("/api/yonetici/odalar", {
            method: "POST",
            headers: { "Content-Type": "application/json", "Authorization": "Bearer " + token },
            body: JSON.stringify(payload)
        });
        const data = await res.json();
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
        const list = await res.json();
        document.getElementById("personelTableBody").innerHTML = list.map(p => `
            <tr>
                <td>${p.id}</td>
                <td>${p.ad} ${p.soyad}</td>
                <td>${p.gorev}</td>
                <td>${p.telefon || '-'}</td>
                <td><button class="btn-danger" onclick="personelSil(${p.id})">Sil</button></td>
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
        if (!res.ok) throw new Error("Personel eklenemedi.");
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