let token = localStorage.getItem("admin_jwt_token") || "";
let user = localStorage.getItem("admin_jwt_user") || "";
let role = localStorage.getItem("admin_jwt_role") || "";
let sonRaporVerisi = [];
let sonYillikRaporVerisi = [];
let sonOdalarListesi = [];
let sonCrmListesi = [];
let sonYorumListesi = [];
let gelirChartInstance = null;
let dolulukChartInstance = null;
let admOnayCallback = null;

function admModalAc(baslik, html) {
    const m = document.getElementById("admModal");
    if (!m) return;
    document.getElementById("admModalBaslik").textContent = baslik;
    document.getElementById("admModalIcerik").innerHTML = html;
    m.classList.remove("hidden");
}

function admModalKapat() {
    document.getElementById("admModal")?.classList.add("hidden");
    admOnayCallback = null;
}

function admOnayIste(baslik, mesaj, onConfirm) {
    admOnayCallback = onConfirm;
    admModalAc(baslik, `
        <p style="font-size:0.92rem;color:#334155;line-height:1.55;margin-bottom:1.25rem;">${escapeHtml(mesaj)}</p>
        <div style="display:flex;justify-content:flex-end;gap:0.6rem;">
            <button type="button" class="btn-outline" style="color:var(--navy);border-color:var(--navy);" onclick="admModalKapat()">Vazgeç</button>
            <button type="button" class="btn-danger" onclick="admOnayCalistir()">Onayla</button>
        </div>
    `);
}

async function admOnayCalistir() {
    const cb = admOnayCallback;
    admModalKapat();
    if (typeof cb === "function") await cb();
}

document.addEventListener("keydown", (e) => {
    if (e.key === "Escape") admModalKapat();
});

function odaDurumRozetHtml(durum) {
    const d = String(durum || "bos").toLowerCase();
    const etiketler = { bos: "Boş", dolu: "Dolu", temizlikte: "Temizlikte", bakimda: "Bakımda" };
    const sinif = ["bos", "dolu", "temizlikte", "bakimda"].includes(d) ? `status-${d}` : "status-bos";
    return `<span class="status-pill ${sinif}">${escapeHtml(etiketler[d] || durum)}</span>`;
}

function tarihRozetHtml(tarih) {
    if (!tarih) return "-";
    return `<span class="date-badge">${escapeHtml(String(tarih).slice(0, 10))}</span>`;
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

function authHeaders(json = true) {
    const h = { "Authorization": "Bearer " + token };
    if (json) h["Content-Type"] = "application/json";
    return h;
}

async function apiFetch(url, options = {}) {
    const res = await fetch(url, options);
    const data = await res.json().catch(() => ({}));
    if (!res.ok) {
        if (res.status === 401) {
            if (url !== "/api/auth/login") {
                adminLogout(false);
            }
            throw new Error(data.message || "Oturum süresi dolmuş. Lütfen tekrar giriş yapın.");
        }
        throw new Error(data.message || data.error || "İşlem başarısız (" + res.status + ").");
    }
    return data;
}

document.addEventListener("DOMContentLoaded", () => {
    try { sessionStorage.removeItem("admin_musteri_gozetim"); } catch (e) {}
    const now = new Date();
    const yilEl = document.getElementById("rYil");
    const ayEl = document.getElementById("rAy");
    if (yilEl) yilEl.value = now.getFullYear();
    if (ayEl) ayEl.value = now.getMonth() + 1;
    const pIseGirisEl = document.getElementById("pIseGiris");
    if (pIseGirisEl) {
        pIseGirisEl.value = `${now.getFullYear()}-${String(now.getMonth() + 1).padStart(2, "0")}-${String(now.getDate()).padStart(2, "0")}`;
    }
    kontrolEt();
});

function showToast(msg, isError = false) {
    const t = document.getElementById("toast");
    if (!t) { console.warn(msg); return; }
    t.textContent = msg;
    t.style.borderLeftColor = isError ? "#dc2626" : "#d4af37";
    t.classList.remove("hidden");
    clearTimeout(t._timer);
    t._timer = setTimeout(() => t.classList.add("hidden"), 4000);
}

function kontrolEt() {
    const gate = document.getElementById("adminLoginGate");
    const root = document.getElementById("adminPanelRoot");

    if (token && role.toLowerCase().includes("yonetici")) {
        gate.classList.add("hidden");
        root.classList.remove("hidden");
        const userEl = document.getElementById("adminUserName");
        if (userEl) userEl.textContent = user || "admin";
        aylikRaporYukle();
        temizlikYukle();
        bugunHareketYukle();
        odalarYukle();
        odaTipleriYukle();

        const hashTab = (window.location.hash || "").replace("#", "");
        const gecerli = ["dashboard", "odalar", "rezervasyonlar", "personel", "crm", "operasyon", "kampanya", "yorumlar", "audit"];
        const savedTab = gecerli.includes(hashTab)
            ? hashTab
            : (sessionStorage.getItem("admin_active_tab") || "dashboard");
        if (savedTab && savedTab !== "dashboard" && gecerli.includes(savedTab)) {
            const btn = document.querySelector(`.side-btn[onclick*="'${savedTab}'"]`);
            openAdminTab(savedTab, btn);
        }
    } else {
        root.classList.add("hidden");
        gate.classList.remove("hidden");
    }
}

async function adminLogin(e) {
    e.preventDefault();
    const kullaniciAdi = document.getElementById("admUser").value.trim();
    const sifre = document.getElementById("admPass").value;

    try {
        const data = await apiFetch("/api/auth/login", {
            method: "POST",
            headers: { "Content-Type": "application/json" },
            body: JSON.stringify({ kullaniciAdi, sifre })
        });
        if (!data.rol || !data.rol.toLowerCase().includes("yonetici")) {
            throw new Error("Bu hesap Yönetici yetkisine sahip değil!");
        }

        token = data.token;
        user = data.kullaniciAdi;
        role = data.rol;
        localStorage.setItem("admin_jwt_token", token);
        localStorage.setItem("admin_jwt_user", user);
        localStorage.setItem("admin_jwt_role", role);
        if (data.personelId) localStorage.setItem("admin_personel_id", String(data.personelId));
        kontrolEt();
        showToast("Yönetici paneline hoş geldiniz.");
    } catch (err) {
        showToast(err.message, true);
    }
}

function adminLogout(temizleSekme = true) {
    localStorage.removeItem("admin_jwt_token");
    localStorage.removeItem("admin_jwt_user");
    localStorage.removeItem("admin_jwt_role");
    localStorage.removeItem("admin_personel_id");
    if (temizleSekme) sessionStorage.removeItem("admin_active_tab");
    token = ""; user = ""; role = "";
    kontrolEt();
}

function toggleAdminSidebar(force) {
    const sb = document.querySelector("#adminPanelRoot .sidebar");
    const bd = document.getElementById("adminSidebarBackdrop");
    if (!sb) return;
    const shouldOpen = typeof force === "boolean" ? force : !sb.classList.contains("open");
    sb.classList.toggle("open", shouldOpen);
    if (bd) bd.classList.toggle("hidden", !shouldOpen);
}

function openAdminTab(tab, btn) {
    toggleAdminSidebar(false);
    document.querySelectorAll(".panel-sec").forEach(s => s.classList.remove("active"));
    document.querySelectorAll(".side-btn").forEach(b => b.classList.remove("active"));
    const target = document.getElementById("adm-" + tab);
    if (target) target.classList.add("active");
    if (btn) btn.classList.add("active");

    try {
        sessionStorage.setItem("admin_active_tab", tab);
        if (window.location.hash !== "#" + tab) history.replaceState(null, "", "#" + tab);
    } catch (e) {}

    if (tab === "dashboard") { aylikRaporYukle(); temizlikYukle(); bugunHareketYukle(); }
    if (tab === "odalar") { odalarYukle(); odaTipleriYukle(); sezonlariYukle(); }
    if (tab === "rezervasyonlar") rezListesiYukle();
    if (tab === "personel") { personelYukle(); yetkiliHesaplariYukle(); }
    if (tab === "yorumlar") yorumlarYukle();
    if (tab === "audit") { auditYukle(); epostaLogYukle(); }
    if (tab === "crm") crmYukle();
    if (tab === "operasyon") { operasyonYukle(); operasyonSecenekleriYukle(); }
    if (tab === "kampanya") kampanyaYukle();
}

async function aylikRaporYukle() {
    const yil = document.getElementById("rYil").value;
    const ay = document.getElementById("rAy").value;
    try {
        sonRaporVerisi = await apiFetch(`/api/raporlar/aylik-gelir?yil=${encodeURIComponent(yil)}&ay=${encodeURIComponent(ay)}`, {
            headers: authHeaders(false)
        });
        if (Array.isArray(sonRaporVerisi) && sonRaporVerisi.length > 0) {
            document.getElementById("kGelir").textContent = sonRaporVerisi[0].toplamGelir + " ₺";
            document.getElementById("kRez").textContent = sonRaporVerisi[0].toplamRezervasyon;
            document.getElementById("kDoluluk").textContent = "%" + sonRaporVerisi[0].dolulukOrani;
        }
        yillikGrafikleriYukle(yil);
    } catch (e) {
        showToast(e.message, true);
    }
}

async function yillikGrafikleriYukle(yil) {
    const gelirBadge = document.getElementById("gelirGrafikYilBadge");
    const dolulukBadge = document.getElementById("dolulukGrafikYilBadge");
    if (gelirBadge) gelirBadge.textContent = yil;
    if (dolulukBadge) dolulukBadge.textContent = yil;

    try {
        const list = await apiFetch(`/api/raporlar/yillik-ozet?yil=${encodeURIComponent(yil)}`, {
            headers: authHeaders(false)
        });
        sonYillikRaporVerisi = Array.isArray(list) ? list : [];
        if (!Array.isArray(list) || typeof Chart === "undefined") return;

        const labels = list.map(i => i.ayAdi);
        const gelirData = list.map(i => Number(i.toplamGelir || 0));
        const dolulukData = list.map(i => Number(i.dolulukOrani || 0));

        const gCanvas = document.getElementById("gelirChart");
        if (gCanvas) {
            if (gelirChartInstance) gelirChartInstance.destroy();
            gelirChartInstance = new Chart(gCanvas, {
                type: "bar",
                data: {
                    labels,
                    datasets: [{
                        label: "Aylık Gelir (₺)",
                        data: gelirData,
                        backgroundColor: "rgba(212, 175, 55, 0.78)",
                        borderColor: "#0b132b",
                        borderWidth: 1.5,
                        borderRadius: 6
                    }]
                },
                options: {
                    responsive: true,
                    maintainAspectRatio: false,
                    plugins: { legend: { display: false } },
                    scales: { y: { beginAtZero: true } }
                }
            });
        }

        const dCanvas = document.getElementById("dolulukChart");
        if (dCanvas) {
            if (dolulukChartInstance) dolulukChartInstance.destroy();
            dolulukChartInstance = new Chart(dCanvas, {
                type: "line",
                data: {
                    labels,
                    datasets: [{
                        label: "Doluluk Oranı (%)",
                        data: dolulukData,
                        borderColor: "#15803d",
                        backgroundColor: "rgba(21, 128, 61, 0.16)",
                        fill: true,
                        tension: 0.35,
                        pointRadius: 4,
                        pointBackgroundColor: "#0b132b"
                    }]
                },
                options: {
                    responsive: true,
                    maintainAspectRatio: false,
                    plugins: { legend: { display: false } },
                    scales: { y: { beginAtZero: true, max: 100 } }
                }
            });
        }
    } catch (e) {}
}

async function raporCsvIndir() {
    const yil = document.getElementById("rYil").value || new Date().getFullYear();
    try {
        const res = await fetch(`/api/raporlar/yillik-excel?yil=${encodeURIComponent(yil)}`, {
            headers: authHeaders(false)
        });
        if (!res.ok) {
            const err = await res.json().catch(() => ({}));
            throw new Error(err.message || "Excel raporu oluşturulamadı.");
        }
        const blob = await res.blob();
        const url = URL.createObjectURL(blob);
        const a = document.createElement("a");
        a.href = url;
        a.download = `otel_rapor_${yil}.xlsx`;
        document.body.appendChild(a);
        a.click();
        a.remove();
        setTimeout(() => URL.revokeObjectURL(url), 1000);
        showToast(`${yil} yıllık Excel raporu indirildi.`);
    } catch (e) {
        showToast(e.message, true);
    }
}

async function temizlikYukle() {
    try {
        const list = await apiFetch("/api/raporlar/oda-temizlik-durumu", { headers: authHeaders(false) });
        const sayac = { bos: 0, dolu: 0, temizlikte: 0, bakimda: 0 };
        (list || []).forEach(o => {
            const d = String(o.durum || "bos").toLowerCase();
            if (sayac[d] !== undefined) sayac[d]++;
        });
        const setTxt = (id, v) => { const el = document.getElementById(id); if (el) el.textContent = v; };
        setTxt("sumAdmBos", sayac.bos);
        setTxt("sumAdmDolu", sayac.dolu);
        setTxt("sumAdmTemizlik", sayac.temizlikte);
        setTxt("sumAdmBakim", sayac.bakimda);

        document.getElementById("temizlikBody").innerHTML = (list || []).length
            ? list.map(o =>
                `<tr><td><strong>${escapeHtml(o.odaNumarasi)}</strong></td><td>${escapeHtml(o.kat)}</td><td>${escapeHtml(o.odaTipi)}</td><td>${odaDurumRozetHtml(o.durum)}</td></tr>`
            ).join("")
            : `<tr><td colspan="4" class="muted">Oda kaydı bulunamadı.</td></tr>`;
    } catch (e) {
        showToast(e.message, true);
    }
}

async function bugunHareketYukle() {
    try {
        const list = await apiFetch("/api/raporlar/gunluk-giris-cikis", { headers: authHeaders(false) });
        document.getElementById("bugunHareketBody").innerHTML = list.length
            ? list.map(r => `<tr><td>#${escapeHtml(r.rezervasyonId)}</td><td>${escapeHtml(r.misafirAdSoyad)}</td><td>Oda ${escapeHtml(r.odaNumarasi)}</td><td>${escapeHtml(r.hareketTuru || r.durum)} (${escapeHtml(r.durum)})</td></tr>`).join("")
            : `<tr><td colspan="4" class="muted">Bugün planlı giriş/çıkış bulunmuyor.</td></tr>`;
    } catch (e) {
        showToast(e.message, true);
    }
}

async function odaTipleriYukle() {
    try {
        const list = await apiFetch("/api/odalar/tipler");
        const opts = (Array.isArray(list) ? list : []).map(t =>
            `<option value="${Number(t.id)}">${Number(t.id)} - ${escapeHtml(t.tipAdi)}</option>`
        ).join("");
        const sel = document.getElementById("oTip");
        const sSel = document.getElementById("sezonOdaTipi");
        if (sel && opts) sel.innerHTML = opts;
        if (sSel && opts) sSel.innerHTML = opts;

        const tbody = document.getElementById("admOdaTipleriBody");
        if (tbody) {
            tbody.innerHTML = (Array.isArray(list) && list.length)
                ? list.map(t => `
                    <tr>
                        <td><strong>${escapeHtml(t.tipAdi)}</strong></td>
                        <td><input type="number" id="otKap_${Number(t.id)}" value="${Number(t.kapasite || 2)}" min="1" max="10" style="width:65px;padding:4px;border:1px solid #cbd5e1;border-radius:4px;"></td>
                        <td><input type="number" id="otFiyat_${Number(t.id)}" value="${Number(t.temelFiyat || 0)}" min="1" step="0.01" style="width:105px;padding:4px;border:1px solid #cbd5e1;border-radius:4px;"></td>
                        <td><button class="btn-sm btn-ok" onclick="odaTipiGuncelle(${Number(t.id)})">Kaydet</button></td>
                    </tr>`).join("")
                : `<tr><td colspan="4" class="muted">Oda tipi bulunamadı.</td></tr>`;
        }
    } catch (e) {
        showToast(e.message, true);
    }
}

async function odaTipiGuncelle(id) {
    const kapasite = parseInt(document.getElementById(`otKap_${id}`)?.value || "0", 10);
    const temelFiyat = parseFloat(document.getElementById(`otFiyat_${id}`)?.value || "0");
    if (!temelFiyat || temelFiyat <= 0 || !kapasite || kapasite <= 0) {
        return showToast("Kapasite ve taban fiyat 0'dan büyük olmalıdır.", true);
    }
    try {
        const data = await apiFetch(`/api/yonetici/oda-tipleri/${id}`, {
            method: "PUT",
            headers: authHeaders(true),
            body: JSON.stringify({ kapasite, temelFiyat })
        });
        showToast(data.mesaj || "Oda tipi güncellendi.");
        odaTipleriYukle();
        odalarYukle();
    } catch (e) {
        showToast(e.message, true);
    }
}

async function sezonlariYukle() {
    const tbody = document.getElementById("admSezonBody");
    if (!tbody) return;
    try {
        const list = await apiFetch("/api/yonetici/sezon-fiyatlari", { headers: authHeaders(false) });
        tbody.innerHTML = (Array.isArray(list) && list.length)
            ? list.map(s => `
                <tr>
                    <td><strong>${escapeHtml(s.tipAdi)}</strong></td>
                    <td>${tarihRozetHtml(s.baslangicTarihi)}</td>
                    <td>${tarihRozetHtml(s.bitisTarihi)}</td>
                    <td><strong>${Number(s.gecelikFiyat || 0).toFixed(2)} ₺</strong></td>
                    <td><button class="btn-danger" onclick="sezonSil(${Number(s.id)})">Sil</button></td>
                </tr>`).join("")
            : `<tr><td colspan="5" class="muted">Tanımlı sezon fiyatı bulunmuyor.</td></tr>`;
    } catch (e) {
        showToast(e.message, true);
    }
}

async function sezonEkle(e) {
    e.preventDefault();
    const odaTipiId = parseInt(document.getElementById("sezonOdaTipi").value, 10);
    const baslangicTarihi = document.getElementById("sezonBas").value;
    const bitisTarihi = document.getElementById("sezonBit").value;
    const gecelikFiyat = parseFloat(document.getElementById("sezonFiyat").value);
    if (!baslangicTarihi || !bitisTarihi || bitisTarihi < baslangicTarihi) {
        return showToast("Bitiş tarihi başlangıç tarihinden önce olamaz.", true);
    }
    try {
        const data = await apiFetch("/api/yonetici/sezon-fiyatlari", {
            method: "POST",
            headers: authHeaders(true),
            body: JSON.stringify({ odaTipiId, baslangicTarihi, bitisTarihi, gecelikFiyat })
        });
        showToast(data.mesaj || "Sezon fiyatı eklendi.");
        e.target.reset();
        sezonlariYukle();
    } catch (err) {
        showToast(err.message, true);
    }
}

function sezonSil(id) {
    admOnayIste("Sezon Fiyatını Sil", `Sezon fiyatı #${id} kalıcı olarak silinsin mi?`, async () => {
        try {
            const data = await apiFetch(`/api/yonetici/sezon-fiyatlari/${id}`, {
                method: "DELETE",
                headers: authHeaders(false)
            });
            showToast(data.mesaj || "Sezon fiyatı silindi.");
            sezonlariYukle();
        } catch (e) {
            showToast(e.message, true);
        }
    });
}

async function odalarYukle() {
    try {
        const list = await apiFetch("/api/odalar");
        sonOdalarListesi = Array.isArray(list) ? list : [];
        document.getElementById("kOda").textContent = sonOdalarListesi.length;

        const sel = document.getElementById("gorselOdaSec");
        if (sel) {
            const prev = sel.value;
            sel.innerHTML = sonOdalarListesi.map(o => `<option value="${Number(o.id)}">Oda ${escapeHtml(o.odaNumarasi)} (${escapeHtml(o.odaTipi ? o.odaTipi.tipAdi : '')})</option>`).join("");
            if (prev && sonOdalarListesi.some(o => String(o.id) === String(prev))) sel.value = prev;
            odaGorselleriniYukle();
        }

        document.getElementById("admOdaBody").innerHTML = sonOdalarListesi.length
            ? sonOdalarListesi.map(o => `
                <tr>
                    <td><strong>${escapeHtml(o.odaNumarasi)}</strong><br><small style="color:#64748b;">${escapeHtml(o.kat)}. Kat</small></td>
                    <td>${escapeHtml(o.odaTipi ? o.odaTipi.tipAdi : '-')}<br><small style="color:#475569;">${escapeHtml(o.manzara || '-')}</small></td>
                    <td>${odaDurumRozetHtml(o.durum)}</td>
                    <td>
                        <select onchange="odaDurumDegistir(${Number(o.id)}, this.value)" style="padding:4px;font-size:0.8rem;">
                            <option value="bos" ${o.durum === 'bos' ? 'selected' : ''}>Boş</option>
                            <option value="dolu" ${o.durum === 'dolu' ? 'selected' : ''}>Dolu</option>
                            <option value="temizlikte" ${o.durum === 'temizlikte' ? 'selected' : ''}>Temizlikte</option>
                            <option value="bakimda" ${o.durum === 'bakimda' ? 'selected' : ''}>Bakımda</option>
                        </select>
                    </td>
                    <td style="white-space:nowrap;">
                        <button class="btn-sm btn-info" onclick="odaDetayModalAc(${Number(o.id)})">Düzenle</button>
                        <button class="btn-danger" onclick="odaSil(${Number(o.id)})">Sil</button>
                    </td>
                </tr>
            `).join("")
            : `<tr><td colspan="5" class="muted">Kayıtlı oda bulunamadı.</td></tr>`;
    } catch (e) {
        showToast(e.message, true);
    }
}

async function odaDetayModalAc(id) {
    try {
        const d = await apiFetch(`/api/odalar/${id}/detay`);
        admModalAc(`Oda ${escapeHtml(d.odaNumarasi || id)} — Detay Düzenle`, `
            <form onsubmit="odaDetayKaydet(event, ${Number(id)})" class="stack-form">
                <label>Metrekare (m²)</label>
                <input type="number" id="edOdaM2" min="1" value="${Number(d.metrekare || 32)}" required>
                <label>Yatak Tipi</label>
                <input type="text" id="edOdaYatak" value="${escapeHtml(d.yatakTipi || '')}" placeholder="Örn: Çift Kişilik King Yatak" required>
                <label>Manzara / Cephe</label>
                <select id="edOdaManzara" required>
                    <option value="Ön Cephe — Deniz Manzarası" ${String(d.manzara || '').toLowerCase().includes('deniz') ? 'selected' : ''}>Ön Cephe — Deniz Manzarası</option>
                    <option value="Arka Cephe — Orman Manzarası" ${String(d.manzara || '').toLowerCase().includes('orman') ? 'selected' : ''}>Arka Cephe — Orman Manzarası</option>
                </select>
                <label>Açıklama</label>
                <textarea id="edOdaAciklama" rows="3" placeholder="Oda açıklaması">${escapeHtml(d.aciklama || '')}</textarea>
                <div style="display:flex;justify-content:flex-end;gap:0.6rem;margin-top:0.5rem;">
                    <button type="button" class="btn-outline" style="color:var(--navy);border-color:var(--navy);" onclick="admModalKapat()">İptal</button>
                    <button type="submit" class="btn-gold">Değişiklikleri Kaydet</button>
                </div>
            </form>
        `);
    } catch (e) {
        showToast(e.message, true);
    }
}

async function odaDetayKaydet(e, id) {
    e.preventDefault();
    try {
        const data = await apiFetch(`/api/yonetici/odalar/${id}/detay-guncelle`, {
            method: "PUT",
            headers: authHeaders(true),
            body: JSON.stringify({
                metrekare: parseInt(document.getElementById("edOdaM2").value, 10),
                yatakTipi: document.getElementById("edOdaYatak").value.trim(),
                manzara: document.getElementById("edOdaManzara").value.trim(),
                aciklama: document.getElementById("edOdaAciklama").value.trim()
            })
        });
        showToast(data.mesaj || "Oda detayları güncellendi.");
        admModalKapat();
        odalarYukle();
    } catch (err) {
        showToast(err.message, true);
    }
}

async function odaGorselleriniYukle() {
    const odaId = document.getElementById("gorselOdaSec")?.value;
    const container = document.getElementById("odaGorselListesi");
    if (!container || !odaId) return;
    try {
        const list = await apiFetch(`/api/yonetici/odalar/${odaId}/gorseller`, { headers: authHeaders(false) });
        container.innerHTML = (Array.isArray(list) && list.length)
            ? list.map(g => `
                <div style="position:relative;border:1px solid #e2e8f0;border-radius:8px;overflow:hidden;background:#f8fafc;">
                    <img src="${escapeHtml(g.url)}" alt="Oda görseli" style="width:100%;height:72px;object-fit:cover;display:block;">
                    <button type="button" onclick="gorselSil(${Number(g.id)})" title="Görseli sil" style="position:absolute;top:3px;right:3px;background:rgba(220,38,38,0.9);color:#fff;border:none;border-radius:4px;width:22px;height:22px;cursor:pointer;font-size:0.75rem;line-height:1;">✕</button>
                </div>`).join("")
            : `<small style="color:#64748b;grid-column:1/-1;">Bu odaya henüz görsel yüklenmemiş.</small>`;
    } catch (e) {
        container.innerHTML = `<small style="color:#dc2626;grid-column:1/-1;">${escapeHtml(e.message)}</small>`;
    }
}

function gorselSil(gorselId) {
    admOnayIste("Görseli Sil", "Seçilen oda görseli kalıcı olarak silinsin mi?", async () => {
        try {
            const data = await apiFetch(`/api/yonetici/gorseller/${gorselId}`, {
                method: "DELETE",
                headers: authHeaders(false)
            });
            showToast(data.mesaj || "Görsel silindi.");
            odaGorselleriniYukle();
        } catch (e) {
            showToast(e.message, true);
        }
    });
}

async function odaDurumDegistir(id, yeniDurum) {
    try {
        await apiFetch(`/api/yonetici/odalar/${id}/detay-guncelle`, {
            method: "PUT",
            headers: authHeaders(true),
            body: JSON.stringify({ durum: yeniDurum })
        });
        showToast("Oda durumu güncellendi: " + yeniDurum);
        temizlikYukle();
        odalarYukle();
    } catch (e) {
        showToast(e.message, true);
        odalarYukle();
    }
}

async function odaEkle(e) {
    e.preventDefault();
    const odaNumarasi = document.getElementById("oNo").value.trim();
    const kat = parseInt(document.getElementById("oKat").value, 10);
    const odaTipiId = parseInt(document.getElementById("oTip").value, 10);

    try {
        const data = await apiFetch("/api/yonetici/odalar", {
            method: "POST",
            headers: authHeaders(true),
            body: JSON.stringify({ odaNumarasi, kat, odaTipiId })
        });

        const yeniOdaId = data.id || data.odaId;
        const files = document.getElementById("oGorseller")?.files || [];

        if (yeniOdaId && files.length > 0) {
            for (const file of files) {
                const fd = new FormData();
                fd.append("file", file);
                fd.append("kategori", "genel_gorunum");
                await apiFetch(`/api/yonetici/odalar/${yeniOdaId}/gorsel`, {
                    method: "POST",
                    headers: authHeaders(false),
                    body: fd
                });
            }
        }

        const manzaraBilgi = data.manzara ? ` (${data.manzara})` : "";
        showToast(`Oda eklendi${manzaraBilgi}${files.length ? ` ve ${files.length} görsel yüklendi` : ""}.`);
        e.target.reset();
        odalarYukle();
    } catch (err) {
        showToast(err.message, true);
    }
}

function odaSil(id) {
    admOnayIste("Odayı Sil", `Oda #${id} kalıcı olarak silinsin mi? İlişkili rezervasyon varsa işlem engellenir.`, async () => {
        try {
            const res = await fetch(`/api/yonetici/odalar/${id}`, { method: "DELETE", headers: authHeaders(false) });
            if (!res.ok) {
                const err = await res.json().catch(() => ({}));
                throw new Error(err.message || "Oda silinemedi (ilişkili rezervasyon olabilir).");
            }
            showToast("Oda silindi.");
            odalarYukle();
        } catch (e) {
            showToast(e.message, true);
        }
    });
}

async function gorselYukle(e) {
    e.preventDefault();
    const odaId = document.getElementById("gorselOdaSec").value;
    const kategori = document.getElementById("gorselKategoriSec")?.value || "genel_gorunum";
    const files = document.getElementById("gorselDosya").files;
    if (!odaId || !files.length) return;

    try {
        for (const file of files) {
            const fd = new FormData();
            fd.append("file", file);
            fd.append("kategori", kategori);
            await apiFetch(`/api/yonetici/odalar/${odaId}/gorsel`, {
                method: "POST",
                headers: authHeaders(false),
                body: fd
            });
        }
        showToast(`${files.length} görsel başarıyla yüklendi.`);
        document.getElementById("gorselDosya").value = "";
        odaGorselleriniYukle();
    } catch (err) {
        showToast(err.message, true);
    }
}

function admRezFiltreTemizle() {
    const qEl = document.getElementById("admRezAra");
    const tEl = document.getElementById("admRezTarih");
    const dEl = document.getElementById("admRezDurum");
    if (qEl) qEl.value = "";
    if (tEl) tEl.value = "";
    if (dEl) dEl.value = "ALL";
    rezListesiYukle();
}

async function rezListesiYukle() {
    const q = document.getElementById("admRezAra")?.value?.trim() || "";
    const tarih = document.getElementById("admRezTarih")?.value || "";
    const durum = document.getElementById("admRezDurum")?.value || "ALL";
    const params = new URLSearchParams();
    params.set("durum", durum);
    if (q) params.set("q", q);
    if (tarih) params.set("tarih", tarih);
    try {
        const list = await apiFetch(`/api/yonetici/rezervasyonlar?${params.toString()}`, { headers: authHeaders(false) });
        document.getElementById("admRezBody").innerHTML = (Array.isArray(list) && list.length)
            ? list.map(r => `
                <tr>
                    <td>#${escapeHtml(r.id)}</td>
                    <td>${escapeHtml(r.misafirAdSoyad)}</td>
                    <td>Oda ${escapeHtml(r.odaNumarasi)}</td>
                    <td>${tarihRozetHtml(r.girisTarihi)}</td>
                    <td>${tarihRozetHtml(r.cikisTarihi)}</td>
                    <td style="white-space:nowrap;font-size:0.8rem;color:#475569;">${escapeHtml(r.olusturmaTarihi || '-')}</td>
                    <td>${Number(r.toplamTutar ?? 0).toFixed(2)} ₺</td>
                    <td><strong>${escapeHtml(r.durum)}</strong></td>
                    <td style="white-space:nowrap;">
                        <button class="btn-sm btn-info" onclick="admRezDetayAc(${Number(r.id)}, false)">Detay</button>
                        ${r.durum === 'beklemede' ? `<button class="btn-sm btn-ok" onclick="rezDurum(${Number(r.id)}, 'onayli')">Onayla</button>` : ''}
                        ${(r.durum === 'beklemede' || r.durum === 'onayli') ? `<button class="btn-sm btn-warn" onclick="rezDurum(${Number(r.id)}, 'iptal')">İptal</button>` : ''}
                        ${r.durum === 'aktif' ? `<span class="badge">Konaklıyor</span>` : ''}
                        ${r.durum === 'tamamlandi' ? `<span class="badge" style="background:#dcfce7;color:#166534;">Tamamlandı</span>` : ''}
                        ${r.durum === 'iptal' ? `<span class="badge" style="background:#fee2e2;color:#991b1b;">İptal</span>` : ''}
                    </td>
                </tr>
            `).join("")
            : `<tr><td colspan="9" class="muted">Eşleşen rezervasyon bulunamadı.</td></tr>`;
    } catch (e) {
        showToast(e.message, true);
    }
}

async function admRezDetayAc(id, acikPii = false) {
    try {
        const data = await apiFetch(`/api/resepsiyon/rezervasyonlar/${id}/detay?acikPii=${acikPii ? 'true' : 'false'}`, { headers: authHeaders(false) });
        const r = data.rezervasyon || {};
        const oz = data.ozet || {};
        const ekler = data.ekHizmetler || [];
        const odemeler = data.odemeler || [];
        const piiBar = data.piiMaskeli
            ? `<div style="display:flex;justify-content:space-between;align-items:center;gap:0.6rem;flex-wrap:wrap;background:#fef9c3;border:1px solid #fde047;color:#854d0e;padding:0.5rem 0.75rem;border-radius:8px;margin-bottom:0.9rem;font-size:0.8rem;">
                   <span>KVKK gereği kimlik ve iletişim verileri maskelenmiştir.</span>
                   <button type="button" class="btn-sm btn-warn" onclick="admRezDetayAc(${Number(id)}, true)">Açık Göster (Denetim Kayıtlı)</button>
               </div>`
            : `<div style="background:#e0f2fe;border:1px solid #bae6fd;color:#075985;padding:0.5rem 0.75rem;border-radius:8px;margin-bottom:0.9rem;font-size:0.8rem;">
                   Açık veri görüntülendi (KVKK denetim kaydı oluşturuldu).
               </div>`;
        admModalAc(`Rezervasyon #${id} Detayı`, `
            ${piiBar}
            <div class="summary-box" style="margin-bottom:1rem;line-height:1.65;">
                <strong>Misafir:</strong> ${escapeHtml(r.misafir_adi)} &nbsp;|&nbsp; <strong>T.C.:</strong> ${escapeHtml(r.kimlik_no || '-')}<br>
                <strong>İletişim:</strong> ${escapeHtml(r.telefon || '-')} • ${escapeHtml(r.eposta || '-')}<br>
                <strong>Oda:</strong> Oda ${escapeHtml(r.oda_numarasi)} (${escapeHtml(r.oda_tipi)}) &nbsp;|&nbsp; <strong>Tarihler:</strong> ${escapeHtml(r.giris_tarihi)} → ${escapeHtml(r.cikis_tarihi)}<br>
                <strong>Oluşturma Tarihi:</strong> ${escapeHtml(r.olusturma_tarihi || '-')}<br>
                <strong>Tutar:</strong> ${Number(oz.rezervasyonTutari || 0).toFixed(2)} ₺ &nbsp;|&nbsp; <strong>Tahsil Edilen:</strong> ${Number(oz.odenenToplam || 0).toFixed(2)} ₺ &nbsp;|&nbsp; <strong>Bekleyen:</strong> ${Number(oz.bekleyenOdemeToplam || 0).toFixed(2)} ₺
            </div>
            <h4 style="margin:0.6rem 0 0.4rem;">Ekstra Hizmetler</h4>
            <div class="table-wrap" style="margin-bottom:0.9rem;">
                <table>
                    <thead><tr><th>Kaynak</th><th>Hizmet</th><th>Adet</th><th>Toplam</th></tr></thead>
                    <tbody>${ekler.length ? ekler.map(h => `<tr><td>${escapeHtml(h.kaynak)}</td><td>${escapeHtml(h.hizmet_adi)}</td><td>${escapeHtml(h.adet)}</td><td>${Number(h.toplam_tutar || 0).toFixed(2)} ₺</td></tr>`).join("") : `<tr><td colspan="4" class="muted">Ek hizmet yok.</td></tr>`}</tbody>
                </table>
            </div>
            <h4 style="margin:0.6rem 0 0.4rem;">Ödemeler &amp; Faturalar</h4>
            <div class="table-wrap">
                <table>
                    <thead><tr><th>Fatura No</th><th>Yöntem</th><th>Durum</th><th>Tutar</th></tr></thead>
                    <tbody>${odemeler.length ? odemeler.map(o => `<tr><td><code>${escapeHtml(o.fatura_no)}</code></td><td>${escapeHtml(o.yontem)}</td><td>${escapeHtml(o.durum)}</td><td>${Number(o.tutar || 0).toFixed(2)} ₺</td></tr>`).join("") : `<tr><td colspan="4" class="muted">Ödeme kaydı yok.</td></tr>`}</tbody>
                </table>
            </div>
        `);
    } catch (e) {
        showToast(e.message, true);
    }
}

async function rezDurum(id, durum) {
    try {
        const data = await apiFetch(`/api/yonetici/rezervasyonlar/${id}/durum`, {
            method: "PUT",
            headers: authHeaders(true),
            body: JSON.stringify({ durum })
        });
        showToast(data.mesaj || ("Rezervasyon #" + id + " -> " + durum));
        rezListesiYukle();
        odalarYukle();
        aylikRaporYukle();
    } catch (e) {
        showToast(e.message, true);
    }
}

async function personelYukle() {
    try {
        const list = await apiFetch("/api/yonetici/personeller-detay", { headers: authHeaders(false) });
        document.getElementById("admPersonelBody").innerHTML = (Array.isArray(list) && list.length) ? list.map(p => `
            <tr style="opacity:${p.aktif ? '1' : '0.55'};">
                <td><strong>${escapeHtml(p.ad)} ${escapeHtml(p.soyad)}</strong><br><small>${escapeHtml(p.telefon)}</small></td>
                <td>${escapeHtml(p.gorev)}</td>
                <td>${tarihRozetHtml(p.iseGirisTarihi)}</td>
                <td>${escapeHtml(p.vardiya)}</td>
                <td>${escapeHtml(p.maas)} ₺</td>
                <td>${p.aktif ? '<span class="status-pill status-bos">Aktif</span>' : '<span class="status-pill status-bakimda">Pasif</span>'}</td>
                <td><button class="btn-sm ${p.aktif ? 'btn-warn' : 'btn-ok'}" onclick="personelDurumDegistir(${Number(p.id)})">${p.aktif ? 'Pasif Yap' : 'Aktif Et'}</button></td>
            </tr>
        `).join("") : `<tr><td colspan="7" class="muted">Kayıtlı personel bulunamadı.</td></tr>`;

        // Giriş hesabı olmayan aktif resepsiyon/yönetici personellerini dropdown'a doldur
        const sel = document.getElementById("yKulPersonelSec");
        if (sel) {
            const adaylar = list.filter(p =>
                p.aktif !== false &&
                !p.hesapVar &&
                (String(p.gorev).toLowerCase() === "resepsiyon" || String(p.gorev).toLowerCase() === "yonetici")
            );
            sel.innerHTML = `<option value="">-- Yeni Personel Olarak Oluştur --</option>` +
                adaylar.map(p =>
                    `<option value="${Number(p.id)}" data-rol="${escapeHtml(p.gorev)}">#${Number(p.id)} ${escapeHtml(p.ad)} ${escapeHtml(p.soyad)} (${escapeHtml(p.gorev)})</option>`
                ).join("");
            yetkiliPersonelSecimDegisti();
        }
    } catch (e) {
        showToast(e.message, true);
    }
}

function yetkiliPersonelSecimDegisti() {
    const sel = document.getElementById("yKulPersonelSec");
    const yeniAlan = document.getElementById("yKulYeniPersonelAlani");
    const isimEl = document.getElementById("yKulIsim");
    const soyadEl = document.getElementById("yKulSoyad");
    const rolEl = document.getElementById("yKulRol");
    if (!sel || !yeniAlan) return;

    const seciliId = sel.value;
    if (seciliId) {
        yeniAlan.style.display = "none";
        if (isimEl) isimEl.required = false;
        if (soyadEl) soyadEl.required = false;
        const opt = sel.options[sel.selectedIndex];
        if (rolEl && opt?.dataset?.rol) {
            rolEl.value = opt.dataset.rol;
        }
    } else {
        yeniAlan.style.display = "flex";
        if (isimEl) isimEl.required = true;
        if (soyadEl) soyadEl.required = true;
    }
}

async function personelKaydet(e) {
    e.preventDefault();
    try {
        await apiFetch("/api/yonetici/personeller-detay", {
            method: "POST",
            headers: authHeaders(true),
            body: JSON.stringify({
                ad: document.getElementById("pAd").value.trim(),
                soyad: document.getElementById("pSoyad").value.trim(),
                gorev: document.getElementById("pGorev").value,
                telefon: document.getElementById("pTel").value.trim(),
                vardiya: document.getElementById("pVardiya").value,
                maas: parseFloat(document.getElementById("pMaas").value),
                iseGirisTarihi: document.getElementById("pIseGiris")?.value || ""
            })
        });
        showToast("Personel eklendi.");
        e.target.reset();
        personelYukle();
    } catch (err) {
        showToast(err.message, true);
    }
}

async function personelDurumDegistir(id) {
    try {
        await apiFetch(`/api/yonetici/personeller-detay/${id}/durum`, { method: "PUT", headers: authHeaders(false) });
        showToast("Personel durumu güncellendi.");
        personelYukle();
    } catch (e) {
        showToast(e.message, true);
    }
}

async function yetkiliHesaplariYukle() {
    const tbody = document.getElementById("admKullaniciBody");
    if (!tbody) return;
    try {
        const list = await apiFetch("/api/yonetici/kullanicilar", { headers: authHeaders(false) });
        tbody.innerHTML = list.length ? list.map(k => `
            <tr>
                <td><strong>${escapeHtml(k.adSoyad)}</strong></td>
                <td>${escapeHtml(k.kullaniciAdi)}</td>
                <td>${escapeHtml(k.rol)}</td>
                <td>${k.kullaniciAdi !== user
                    ? `<button class="btn-danger" onclick="yetkiliHesapSil(${Number(k.id)})">Sil</button>`
                    : '<small style="color:#64748b;">Aktif oturum</small>'}</td>
            </tr>
        `).join("") : `<tr><td colspan="4" class="muted">Kayıtlı yetkili hesap bulunamadı.</td></tr>`;
    } catch (e) {
        showToast(e.message, true);
    }
}

async function yetkiliHesapOlustur(e) {
    e.preventDefault();
    const seciliPersonelId = document.getElementById("yKulPersonelSec")?.value || "";
    const payload = {
        personelId: seciliPersonelId ? parseInt(seciliPersonelId, 10) : null,
        ad: seciliPersonelId ? null : document.getElementById("yKulIsim").value.trim(),
        soyad: seciliPersonelId ? null : document.getElementById("yKulSoyad").value.trim(),
        kullaniciAdi: document.getElementById("yKulAd").value.trim(),
        sifre: document.getElementById("yKulSifre").value,
        rol: document.getElementById("yKulRol").value
    };
    try {
        const data = await apiFetch("/api/yonetici/kullanicilar", {
            method: "POST",
            headers: authHeaders(true),
            body: JSON.stringify(payload)
        });
        showToast(`Giriş hesabı oluşturuldu: ${data.kullaniciAdi} (${data.rol})`);
        e.target.reset();
        personelYukle();
        yetkiliHesaplariYukle();
    } catch (err) {
        showToast(err.message, true);
    }
}

function yetkiliHesapSil(id) {
    admOnayIste("Giriş Hesabını Sil", `Yetkili giriş hesabı #${id} kalıcı olarak silinsin mi?`, async () => {
        try {
            const data = await apiFetch(`/api/yonetici/kullanicilar/${id}`, {
                method: "DELETE",
                headers: authHeaders(false)
            });
            showToast(data.mesaj || "Hesap silindi.");
            yetkiliHesaplariYukle();
        } catch (e) {
            showToast(e.message, true);
        }
    });
}

async function yorumlarYukle() {
    try {
        const list = await apiFetch("/api/yonetici/degerlendirmeler", { headers: authHeaders(false) });
        sonYorumListesi = Array.isArray(list) ? list : [];
        document.getElementById("admYorumBody").innerHTML = sonYorumListesi.length ? sonYorumListesi.map(y => `
            <tr>
                <td>${escapeHtml(y.kullaniciAdi)}</td>
                <td>${escapeHtml(y.odaNumarasi || '-')}</td>
                <td>${escapeHtml(y.puan)} ★</td>
                <td>
                    <div>${escapeHtml(y.yorum)}</div>
                    ${y.yoneticiYaniti ? `<small style="color:#0284c7;"><strong>Yanıt:</strong> ${escapeHtml(y.yoneticiYaniti)}</small>` : ''}
                </td>
                <td>${y.gorunur ? 'Görünür' : 'Gizli'}</td>
                <td style="white-space:nowrap;">
                    <button class="btn-sm btn-info" onclick="yorumYanitla(${Number(y.id)})">Yanıtla</button>
                    <button class="btn-sm btn-warn" onclick="yorumGizle(${Number(y.id)})">${y.gorunur ? 'Gizle' : 'Göster'}</button>
                    <button class="btn-danger" onclick="yorumSil(${Number(y.id)})">Sil</button>
                </td>
            </tr>
        `).join("") : `<tr><td colspan="6" class="muted">Henüz yorum bulunmuyor.</td></tr>`;
    } catch (e) {
        showToast(e.message, true);
    }
}

function yorumYanitla(id) {
    const kayit = sonYorumListesi.find(y => Number(y.id) === Number(id)) || {};
    admModalAc(`Yorum #${id} — Yönetici Yanıtı`, `
        <p style="font-size:0.86rem;color:#475569;margin-bottom:0.75rem;"><strong>Misafir:</strong> ${escapeHtml(kayit.kullaniciAdi || '')} — ${escapeHtml(kayit.yorum || '')}</p>
        <form onsubmit="yorumYanitKaydet(event, ${Number(id)})" class="stack-form">
            <label>Yönetici Yanıtınız</label>
            <textarea id="yorumYanitInput" rows="3" placeholder="Misafirimize nazik bir yanıt yazın..." required>${escapeHtml(kayit.yoneticiYaniti || '')}</textarea>
            <div style="display:flex;justify-content:flex-end;gap:0.6rem;margin-top:0.5rem;">
                <button type="button" class="btn-outline" style="color:var(--navy);border-color:var(--navy);" onclick="admModalKapat()">İptal</button>
                <button type="submit" class="btn-gold">Yanıtı Kaydet</button>
            </div>
        </form>
    `);
}

async function yorumYanitKaydet(e, id) {
    e.preventDefault();
    const yanit = document.getElementById("yorumYanitInput")?.value?.trim() || "";
    if (!yanit) return showToast("Yanıt boş bırakılamaz.", true);
    try {
        await apiFetch(`/api/yonetici/degerlendirmeler/${id}/yanit`, {
            method: "PUT",
            headers: authHeaders(true),
            body: JSON.stringify({ yanit })
        });
        showToast("Yanıt kaydedildi.");
        admModalKapat();
        yorumlarYukle();
    } catch (err) {
        showToast(err.message, true);
    }
}

async function yorumGizle(id) {
    try {
        await apiFetch(`/api/yonetici/degerlendirmeler/${id}/gorunurluk`, { method: "PUT", headers: authHeaders(false) });
        showToast("Görünürlük değiştirildi.");
        yorumlarYukle();
    } catch (e) {
        showToast(e.message, true);
    }
}

function yorumSil(id) {
    admOnayIste("Yorumu Sil", `Misafir yorumu #${id} kalıcı olarak silinsin mi?`, async () => {
        try {
            await apiFetch(`/api/yonetici/degerlendirmeler/${id}`, { method: "DELETE", headers: authHeaders(false) });
            showToast("Yorum silindi.");
            yorumlarYukle();
        } catch (e) {
            showToast(e.message, true);
        }
    });
}

async function auditYukle() {
    try {
        const list = await apiFetch("/api/yonetici/audit-logs", { headers: authHeaders(false) });
        document.getElementById("admAuditBody").innerHTML = list.length
            ? list.map(a => `<tr><td>#${escapeHtml(a.id)}</td><td><strong>${escapeHtml(a.kim)}</strong></td><td>${escapeHtml(a.neYapti)}</td><td>${escapeHtml(a.detay)}</td><td>${escapeHtml(a.neZaman)}</td></tr>`).join("")
            : `<tr><td colspan="5" class="muted">Henüz denetim kaydı yok.</td></tr>`;
    } catch (e) {
        showToast(e.message, true);
    }
}

async function epostaLogYukle() {
    const tbody = document.getElementById("admMailBody");
    if (!tbody) return;
    try {
        const list = await apiFetch("/api/yonetici/eposta-bildirimleri", { headers: authHeaders(false) });
        tbody.innerHTML = list.length
            ? list.map(m => `<tr><td>#${escapeHtml(m.id)}</td><td>${escapeHtml(m.aliciEposta)}</td><td>${escapeHtml(m.konu)}</td><td><strong>${escapeHtml(m.durum)}</strong>${m.hataMesaji ? `<br><small style="color:#dc2626;">${escapeHtml(m.hataMesaji)}</small>` : ''}</td><td>${escapeHtml(m.tarih)}</td></tr>`).join("")
            : `<tr><td colspan="5" class="muted">Henüz e-posta bildirimi yok.</td></tr>`;
    } catch (e) {}
}

async function crmYukle() {
    try {
        const list = await apiFetch("/api/yonetici/musteriler-crm", { headers: authHeaders(false) });
        sonCrmListesi = Array.isArray(list) ? list : [];
        document.getElementById("admCrmBody").innerHTML = sonCrmListesi.length ? sonCrmListesi.map(m => `
            <tr>
                <td>#${escapeHtml(m.id)}</td>
                <td><strong>${escapeHtml(m.adSoyad)}</strong></td>
                <td>${escapeHtml(m.telefon)}<br><small>${escapeHtml(m.eposta)}</small></td>
                <td>${escapeHtml(m.rezSayisi)}</td>
                <td><span class="badge">${escapeHtml(m.sadakatPuani)} Puan</span></td>
                <td>${escapeHtml(m.crmNotu || '-')}</td>
                <td>${m.karaListe ? '<span class="status-pill status-dolu">Kara Liste</span>' : '<span class="status-pill status-bos">Normal</span>'}</td>
                <td><button class="btn-sm btn-info" onclick="crmDuzenle(${Number(m.id)})">Not / Kara Liste</button></td>
            </tr>
        `).join("") : `<tr><td colspan="8" class="muted">Kayıtlı misafir bulunamadı.</td></tr>`;
    } catch (e) {
        showToast(e.message, true);
    }
}

function crmDuzenle(id) {
    const m = sonCrmListesi.find(x => Number(x.id) === Number(id)) || {};
    admModalAc(`CRM Düzenle — ${m.adSoyad || ('#' + id)}`, `
        <form onsubmit="crmKaydet(event, ${Number(id)})" class="stack-form">
            <label>Müşteri CRM Notu</label>
            <textarea id="crmNotInput" rows="3" placeholder="Özel tercih, VIP notu veya uyarı...">${escapeHtml(m.crmNotu || '')}</textarea>
            <label style="display:flex;align-items:center;gap:0.5rem;cursor:pointer;font-size:0.88rem;color:#991b1b;">
                <input type="checkbox" id="crmKaraListeCb" ${m.karaListe ? 'checked' : ''} style="width:auto;">
                Bu müşteriyi kara listeye al (yeni rezervasyon yapamaz)
            </label>
            <div style="display:flex;justify-content:flex-end;gap:0.6rem;margin-top:0.5rem;">
                <button type="button" class="btn-outline" style="color:var(--navy);border-color:var(--navy);" onclick="admModalKapat()">İptal</button>
                <button type="submit" class="btn-gold">Kaydet</button>
            </div>
        </form>
    `);
}

async function crmKaydet(e, id) {
    e.preventDefault();
    const crmNotu = document.getElementById("crmNotInput")?.value?.trim() || "";
    const karaListe = Boolean(document.getElementById("crmKaraListeCb")?.checked);
    try {
        await apiFetch(`/api/yonetici/musteriler-crm/${id}`, {
            method: "PUT",
            headers: authHeaders(true),
            body: JSON.stringify({ crmNotu, karaListe })
        });
        showToast("Müşteri CRM kaydı güncellendi.");
        admModalKapat();
        crmYukle();
    } catch (err) {
        showToast(err.message, true);
    }
}

async function operasyonSecenekleriYukle() {
    try {
        const [odalar, personeller] = await Promise.all([
            apiFetch("/api/odalar"),
            apiFetch("/api/yonetici/personeller-detay", { headers: authHeaders(false) })
        ]);
        const odaOpts = odalar.map(o => `<option value="${Number(o.id)}">Oda ${escapeHtml(o.odaNumarasi)} (${escapeHtml(o.durum)})</option>`).join("");
        const tOda = document.getElementById("tOdaId");
        const aOda = document.getElementById("aOdaId");
        if (tOda) tOda.innerHTML = odaOpts;
        if (aOda) aOda.innerHTML = odaOpts;

        const temizlikPersoneli = personeller.filter(p =>
            p.aktif !== false &&
            (String(p.gorev).toLowerCase() === "temizlik" || String(p.gorev).toLowerCase() === "kat_gorevlisi")
        );
        const tPers = document.getElementById("tPersId");
        if (tPers) {
            tPers.innerHTML = temizlikPersoneli.length
                ? temizlikPersoneli.map(p => `<option value="${Number(p.id)}">${escapeHtml(p.ad)} ${escapeHtml(p.soyad)} (${escapeHtml(p.gorev)})</option>`).join("")
                : `<option value="">Aktif temizlik personeli bulunamadı</option>`;
        }

        const teknikPersoneli = personeller.filter(p =>
            p.aktif !== false &&
            String(p.gorev).toLowerCase() === "teknik"
        );
        const aPers = document.getElementById("aPersId");
        if (aPers) {
            aPers.innerHTML = teknikPersoneli.length
                ? teknikPersoneli.map(p => `<option value="${Number(p.id)}">${escapeHtml(p.ad)} ${escapeHtml(p.soyad)} (Teknik Servis)</option>`).join("")
                : `<option value="">Aktif teknik servis personeli bulunamadı</option>`;
        }
    } catch (e) {}
}

async function operasyonYukle() {
    try {
        const data = await apiFetch("/api/operasyon/ozet", { headers: authHeaders(false) });
        document.getElementById("admStokBody").innerHTML = (data.stoklar || []).length
            ? (data.stoklar || []).map(s => `
                <tr>
                    <td><strong>${escapeHtml(s.urunAdi)}</strong></td>
                    <td>${escapeHtml(s.kategori)}</td>
                    <td style="color:${s.miktar <= s.kritikEsik ? '#dc2626' : '#16a34a'};font-weight:700;">${escapeHtml(s.miktar)}</td>
                    <td>${escapeHtml(s.kritikEsik)}</td>
                    <td style="white-space:nowrap;">
                        <button class="btn-sm btn-warn" onclick="stokArtir(${Number(s.id)}, ${Math.max(0, Number(s.miktar) - 5)})">-5</button>
                        <button class="btn-sm btn-info" onclick="stokArtir(${Number(s.id)}, ${Number(s.miktar) + 20})">+20</button>
                        <button class="btn-sm btn-ok" onclick="stokMiktarModalAc(${Number(s.id)}, '${escapeHtml(s.urunAdi)}', ${Number(s.miktar)})">Ayarla</button>
                    </td>
                </tr>
            `).join("")
            : `<tr><td colspan="5" class="muted">Stok kalemi bulunamadı.</td></tr>`;

        const tBody = document.getElementById("admTemizlikListBody");
        if (tBody) {
            const temizlikler = data.temizlik || [];
            tBody.innerHTML = temizlikler.length ? temizlikler.map(t => `
                <tr>
                    <td><strong>Oda ${escapeHtml(t.odaNo)}</strong></td>
                    <td>${escapeHtml(t.personel)}</td>
                    <td>${escapeHtml(t.notlar || '-')}</td>
                    <td>${t.durum === 'tamamlandi' ? '<span class="status-pill status-bos">Tamamlandı</span>' : `<span class="status-pill status-temizlikte">${escapeHtml(t.durum)}</span>`}</td>
                    <td><small>${escapeHtml((t.tarih || '').slice(0, 16))}</small></td>
                    <td>${t.durum !== 'tamamlandi'
                        ? `<button class="btn-sm btn-ok" onclick="temizlikTamamla(${Number(t.id)})">Tamamla</button>`
                        : '-'}</td>
                </tr>
            `).join("") : `<tr><td colspan="6" class="muted">Henüz temizlik görevi kaydı yok.</td></tr>`;
        }

        const aBody = document.getElementById("admArizaListBody");
        if (aBody) {
            const arizalar = data.arizalar || [];
            aBody.innerHTML = arizalar.length ? arizalar.map(a => `
                <tr>
                    <td><strong>Oda ${escapeHtml(a.odaNo)}</strong></td>
                    <td>${escapeHtml(a.personel || 'Atanmadı')}</td>
                    <td>${escapeHtml(a.aciklama)}</td>
                    <td><strong>${escapeHtml(a.oncelik)}</strong></td>
                    <td>${a.durum === 'cozuldu' ? '<span class="status-pill status-bos">Çözüldü</span>' : `<span class="status-pill status-dolu">${escapeHtml(a.durum)}</span>`}</td>
                    <td>${a.durum !== 'cozuldu'
                        ? `<button class="btn-sm btn-ok" onclick="arizaCoz(${Number(a.id)})">Çözüldü</button>`
                        : '-'}</td>
                </tr>
            `).join("") : `<tr><td colspan="6" class="muted">Henüz arıza / bakım talebi yok.</td></tr>`;
        }
    } catch (e) {
        showToast(e.message, true);
    }
}

async function temizlikTamamla(id) {
    try {
        const data = await apiFetch(`/api/operasyon/temizlik/${id}/tamamla`, {
            method: "PUT",
            headers: authHeaders(false)
        });
        showToast(data.mesaj || "Temizlik tamamlandı.");
        operasyonYukle();
        odalarYukle();
    } catch (e) {
        showToast(e.message, true);
    }
}

async function arizaCoz(id) {
    try {
        const data = await apiFetch(`/api/operasyon/ariza/${id}/coz`, {
            method: "PUT",
            headers: authHeaders(false)
        });
        showToast(data.mesaj || "Arıza çözüldü.");
        operasyonYukle();
        odalarYukle();
    } catch (e) {
        showToast(e.message, true);
    }
}

async function stokArtir(id, yeniMiktar) {
    try {
        await apiFetch(`/api/operasyon/stok/${id}`, {
            method: "PUT",
            headers: authHeaders(true),
            body: JSON.stringify({ miktar: Math.max(0, Number(yeniMiktar)) })
        });
        showToast("Stok güncellendi.");
        operasyonYukle();
    } catch (e) {
        showToast(e.message, true);
    }
}

async function stokEkle(e) {
    e.preventDefault();
    try {
        const data = await apiFetch("/api/operasyon/stok", {
            method: "POST",
            headers: authHeaders(true),
            body: JSON.stringify({
                urunAdi: document.getElementById("stUrunAdi").value.trim(),
                kategori: document.getElementById("stKategori").value.trim(),
                miktar: parseInt(document.getElementById("stMiktar").value, 10),
                kritikEsik: parseInt(document.getElementById("stEsik").value, 10)
            })
        });
        showToast(data.mesaj || "Yeni stok kalemi eklendi.");
        e.target.reset();
        operasyonYukle();
    } catch (err) {
        showToast(err.message, true);
    }
}

function stokMiktarModalAc(id, urunAdi, mevcutMiktar) {
    admModalAc(`Stok Miktarı — ${urunAdi}`, `
        <form onsubmit="stokMiktarKaydet(event, ${Number(id)})" class="stack-form">
            <label>Yeni Stok Miktarı</label>
            <input type="number" id="stokYeniMiktarInput" min="0" value="${Number(mevcutMiktar || 0)}" required>
            <div style="display:flex;justify-content:flex-end;gap:0.6rem;margin-top:0.5rem;">
                <button type="button" class="btn-outline" style="color:var(--navy);border-color:var(--navy);" onclick="admModalKapat()">İptal</button>
                <button type="submit" class="btn-gold">Güncelle</button>
            </div>
        </form>
    `);
}

async function stokMiktarKaydet(e, id) {
    e.preventDefault();
    const yeniMiktar = parseInt(document.getElementById("stokYeniMiktarInput").value, 10);
    await stokArtir(id, yeniMiktar);
    admModalKapat();
}

async function temizlikAta(e) {
    e.preventDefault();
    const personelId = document.getElementById("tPersId").value;
    if (!personelId) return showToast("Lütfen bir temizlik personeli seçin.", true);
    try {
        const data = await apiFetch("/api/operasyon/temizlik-ata", {
            method: "POST",
            headers: authHeaders(true),
            body: JSON.stringify({
                odaId: parseInt(document.getElementById("tOdaId").value, 10),
                personelId: parseInt(personelId, 10),
                notlar: document.getElementById("tNot").value
            })
        });
        showToast(data.mesaj || "Temizlik görevi atandı.");
        e.target.reset();
        operasyonYukle();
        operasyonSecenekleriYukle();
    } catch (err) {
        showToast(err.message, true);
    }
}

async function arizaOlustur(e) {
    e.preventDefault();
    const personelId = document.getElementById("aPersId").value;
    if (!personelId) return showToast("Lütfen bir teknik servis personeli seçin.", true);
    try {
        const data = await apiFetch("/api/operasyon/ariza-ekle", {
            method: "POST",
            headers: authHeaders(true),
            body: JSON.stringify({
                odaId: parseInt(document.getElementById("aOdaId").value, 10),
                personelId: parseInt(personelId, 10),
                aciklama: document.getElementById("aAcik").value,
                oncelik: document.getElementById("aOnc").value
            })
        });
        showToast(data.mesaj || "Arıza kaydı oluşturuldu.");
        e.target.reset();
        operasyonYukle();
        operasyonSecenekleriYukle();
    } catch (err) {
        showToast(err.message, true);
    }
}

async function kampanyaYukle() {
    try {
        const list = await apiFetch("/api/yonetici/kampanyalar", { headers: authHeaders(false) });
        document.getElementById("admKampanyaBody").innerHTML = list.length ? list.map(k => `
            <tr style="opacity:${k.aktif ? '1' : '0.6'};">
                <td><strong>${escapeHtml(k.kod)}</strong></td>
                <td>${escapeHtml(k.aciklama)}</td>
                <td>%${escapeHtml(k.indirimOrani)}</td>
                <td>${k.aktif ? '<span class="status-pill status-bos">Aktif</span>' : '<span class="status-pill status-bakimda">Pasif</span>'}</td>
                <td style="display:flex;gap:4px;flex-wrap:wrap;">
                    <button class="btn-sm ${k.aktif ? 'btn-warn' : 'btn-ok'}" onclick="kampanyaDurumDegistir(${Number(k.id)})">${k.aktif ? 'Pasif Yap' : 'Aktif Et'}</button>
                    <button class="btn-danger" onclick="kampanyaSil(${Number(k.id)})">Sil</button>
                </td>
            </tr>
        `).join("") : `<tr><td colspan="5" class="muted">Henüz kampanya yok.</td></tr>`;
    } catch (e) {
        showToast(e.message, true);
    }
}

async function kampanyaDurumDegistir(id) {
    try {
        const data = await apiFetch(`/api/yonetici/kampanyalar/${id}/durum`, {
            method: "PUT",
            headers: authHeaders(false)
        });
        showToast(data.mesaj || "Kampanya durumu güncellendi.");
        kampanyaYukle();
    } catch (e) {
        showToast(e.message, true);
    }
}

function kampanyaSil(id) {
    admOnayIste("Kampanyayı Sil", `Kampanya #${id} kalıcı olarak silinsin mi?`, async () => {
        try {
            const data = await apiFetch(`/api/yonetici/kampanyalar/${id}`, {
                method: "DELETE",
                headers: authHeaders(false)
            });
            showToast(data.mesaj || "Kampanya silindi.");
            kampanyaYukle();
        } catch (e) {
            showToast(e.message, true);
        }
    });
}

async function kampanyaOlustur(e) {
    e.preventDefault();
    try {
        await apiFetch("/api/yonetici/kampanyalar", {
            method: "POST",
            headers: authHeaders(true),
            body: JSON.stringify({
                kod: document.getElementById("kKod").value,
                aciklama: document.getElementById("kAcik").value,
                indirimOrani: parseInt(document.getElementById("kOran").value, 10)
            })
        });
        showToast("Kampanya yayınlandı.");
        e.target.reset();
        kampanyaYukle();
    } catch (err) {
        showToast(err.message, true);
    }
}
