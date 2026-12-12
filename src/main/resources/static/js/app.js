let token = localStorage.getItem("jwt_token") || "";
let currentUser = localStorage.getItem("jwt_user") || "";

document.addEventListener("DOMContentLoaded", () => {
    const today = new Date();
    const tomorrow = new Date(today);
    tomorrow.setDate(tomorrow.getDate() + 2);
    document.getElementById("filterGiris").value = today.toISOString().split("T")[0];
    document.getElementById("filterCikis").value = tomorrow.toISOString().split("T")[0];

    updateAuthUI();
    odalarGetir();
});

function showToast(msg, isError = false) {
    const t = document.getElementById("toast");
    t.textContent = msg;
    t.style.borderLeftColor = isError ? "#dc2626" : "#d4af37";
    t.classList.remove("hidden");
    setTimeout(() => t.classList.add("hidden"), 4000);
}

function showTab(tabName) {
    document.querySelectorAll(".tab-section").forEach(s => s.classList.remove("active"));
    document.querySelectorAll(".nav-btn").forEach(b => b.classList.remove("active"));
    document.getElementById("tab-" + tabName).classList.add("active");
    event.target.classList.add("active");

    if (tabName === "yonetici" && token) {
        aylikRaporGetir();
        temizlikRaporuGetir();
    }
    if (tabName === "rezervasyonlarim" && token) {
        misafirRezervasyonlariGetir();
    }
}

function openAuthModal() { document.getElementById("authModal").classList.remove("hidden"); }
function closeAuthModal() { document.getElementById("authModal").classList.add("hidden"); }

function updateAuthUI() {
    const box = document.getElementById("authStatus");
    if (token) {
        box.innerHTML = `<span style="margin-right:10px;color:#d4af37;">● ${currentUser}</span>
                         <button class="btn-outline" onclick="logout()">Çıkış</button>`;
    } else {
        box.innerHTML = `<button class="btn-outline" onclick="openAuthModal()">Giriş Yap / Kayıt Ol</button>`;
    }
}

function logout() {
    token = "";
    currentUser = "";
    localStorage.removeItem("jwt_token");
    localStorage.removeItem("jwt_user");
    updateAuthUI();
    showToast("Oturum kapatıldı.");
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
        if (!res.ok) throw new Error(data.message || "Giriş başarısız.");

        token = data.token;
        currentUser = kullaniciAdi;
        localStorage.setItem("jwt_token", token);
        localStorage.setItem("jwt_user", currentUser);
        updateAuthUI();
        closeAuthModal();
        showToast("Hoş geldiniz, " + currentUser);
    } catch (err) {
        showToast(err.message, true);
    }
}

async function odalarGetir() {
    try {
        const res = await fetch("/api/odalar");
        const odalar = await res.json();
        document.getElementById("odaSayisiBadge").textContent = odalar.length + " Oda";

        const grid = document.getElementById("roomsGrid");
        grid.innerHTML = odalar.map(o => {
            const tip = o.odaTipi ? o.odaTipi.tipAdi : "Standart";
            const fiyat = o.odaTipi ? o.odaTipi.temelFiyat : 1500;
            const kapasite = o.odaTipi ? o.odaTipi.kapasite : 2;
            const bosMu = o.durum === "bos";

            return `
            <div class="room-card">
                <div class="room-top">
                    <span class="room-no">Oda ${o.odaNumarasi}</span>
                    <span class="status-pill ${bosMu ? 'status-bos' : 'status-dolu'}">${o.durum}</span>
                </div>
                <div>
                    <strong>${tip}</strong> • ${o.kat}. Kat • Maks. ${kapasite} Kişi
                    <p style="color:#64748b;font-size:0.85rem;margin-top:4px;">${o.odaTipi?.aciklama || ''}</p>
                </div>
                <div class="room-top">
                    <span class="price">${fiyat} ₺ <small style="font-weight:400;font-size:0.75rem;">/ gece</small></span>
                    <button class="btn-primary" onclick="rezervasyonOlustur(${o.id})">Rezerve Et</button>
                </div>
            </div>`;
        }).join("");
    } catch (err) {
        showToast("Odalar yüklenirken hata oluştu.", true);
    }
}

async function rezervasyonOlustur(odaId) {
    if (!token) {
        openAuthModal();
        showToast("Rezervasyon için önce giriş yapmalısınız.", true);
        return;
    }

    const payload = {
        misafirId: parseInt(document.getElementById("rezMisafirId").value),
        odaId: odaId,
        girisTarihi: document.getElementById("filterGiris").value,
        cikisTarihi: document.getElementById("filterCikis").value,
        kisiSayisi: parseInt(document.getElementById("rezKisiSayisi").value)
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

        showToast("Rezervasyon oluşturuldu! (ID: " + data.id + ")");
        odalarGetir();
    } catch (err) {
        showToast(err.message, true);
    }
}

async function misafirRezervasyonlariGetir() {
    if (!token) return showToast("Önce giriş yapmalısınız.", true);
    const id = document.getElementById("searchMisafirId").value;

    try {
        const res = await fetch("/api/rezervasyonlar/misafir/" + id, {
            headers: { "Authorization": "Bearer " + token }
        });
        const list = await res.json();
        const tbody = document.getElementById("rezTableBody");

        if (!list.length) {
            tbody.innerHTML = `<tr><td colspan="8" class="muted">Kayıt bulunamadı.</td></tr>`;
            return;
        }

        tbody.innerHTML = list.map(r => `
            <tr>
                <td>#${r.id}</td>
                <td>${r.misafirAdSoyad}</td>
                <td>${r.odaNumarasi}</td>
                <td>${r.girisTarihi}</td>
                <td>${r.cikisTarihi}</td>
                <td>${r.kisiSayisi}</td>
                <td><strong>${r.durum}</strong></td>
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
    } catch (err) {
        showToast("Aylık rapor alınamadı.", true);
    }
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
    } catch (err) {
        showToast("Temizlik durumu yüklenemedi.", true);
    }
}

async function yeniOdaEkle(e) {
    e.preventDefault();
    if (!token) return showToast("Yönetici girişi yapmalısınız.", true);

    const payload = {
        odaNumarasi: document.getElementById("yeniOdaNo").value.trim(),
        kat: parseInt(document.getElementById("yeniOdaKat").value),
        odaTipiId: parseInt(document.getElementById("yeniOdaTipi").value),
        durum: "bos"
    };

    try {
        const res = await fetch("/api/yonetici/odalar", {
            method: "POST",
            headers: {
                "Content-Type": "application/json",
                "Authorization": "Bearer " + token
            },
            body: JSON.stringify(payload)
        });
        const data = await res.json();
        if (!res.ok) throw new Error(data.message || "Oda eklenemedi.");

        showToast("Yeni oda eklendi: " + data.odaNumarasi);
        e.target.reset();
        odalarGetir();
        temizlikRaporuGetir();
    } catch (err) {
        showToast(err.message, true);
    }
}
