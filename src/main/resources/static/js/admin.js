let token = localStorage.getItem("jwt_token") || "";
let user = localStorage.getItem("jwt_user") || "";
let role = localStorage.getItem("jwt_role") || "";
let sonRaporVerisi = [];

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
        if (res.status === 401 || res.status === 403) {
            if (url !== "/api/auth/login") {
                adminLogout(false);
            }
            throw new Error(data.message || "Oturum süresi dolmuş veya yetkiniz yok. Lütfen tekrar giriş yapın.");
        }
        throw new Error(data.message || data.error || "İşlem başarısız (" + res.status + ").");
    }
    return data;
}

document.addEventListener("DOMContentLoaded", () => {
    const now = new Date();
    const yilEl = document.getElementById("rYil");
    const ayEl = document.getElementById("rAy");
    if (yilEl) yilEl.value = now.getFullYear();
    if (ayEl) ayEl.value = now.getMonth() + 1;
    kontrolEt();
});

function showToast(msg, isError = false) {
    const t = document.getElementById("toast");
    if (!t) return alert(msg);
    t.textContent = msg;
    t.style.borderLeftColor = isError ? "#dc2626" : "#d4af37";
    t.classList.remove("hidden");
    setTimeout(() => t.classList.add("hidden"), 4000);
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
        localStorage.setItem("jwt_token", token);
        localStorage.setItem("jwt_user", user);
        localStorage.setItem("jwt_role", role);
        if (data.personelId) localStorage.setItem("jwt_personel_id", String(data.personelId));
        kontrolEt();
        showToast("Yönetici paneline hoş geldiniz.");
    } catch (err) {
        showToast(err.message, true);
    }
}

function adminLogout(temizleSekme = true) {
    localStorage.removeItem("jwt_token");
    localStorage.removeItem("jwt_user");
    localStorage.removeItem("jwt_role");
    localStorage.removeItem("jwt_misafir_id");
    localStorage.removeItem("jwt_personel_id");
    if (temizleSekme) sessionStorage.removeItem("admin_active_tab");
    token = ""; user = ""; role = "";
    kontrolEt();
}

function openAdminTab(tab, btn) {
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
    if (tab === "odalar") { odalarYukle(); odaTipleriYukle(); }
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
    } catch (e) {
        showToast(e.message, true);
    }
}

function raporCsvIndir() {
    if (!sonRaporVerisi.length) return showToast("Önce rapor verisi yüklenmeli.", true);
    const r = sonRaporVerisi[0];
    const csv = "Yil,Ay,ToplamRezervasyon,ToplamGelir,DolulukOrani\n" +
        `${document.getElementById("rYil").value},${document.getElementById("rAy").value},${r.toplamRezervasyon},${r.toplamGelir},${r.dolulukOrani}`;
    const blob = new Blob([csv], { type: "text/csv;charset=utf-8;" });
    const a = document.createElement("a");
    a.href = URL.createObjectURL(blob);
    a.download = "otel_aylik_rapor.csv";
    a.click();
}

async function temizlikYukle() {
    try {
        const list = await apiFetch("/api/raporlar/oda-temizlik-durumu", { headers: authHeaders(false) });
        document.getElementById("temizlikBody").innerHTML = list.map(o =>
            `<tr><td><strong>${escapeHtml(o.odaNumarasi)}</strong></td><td>${escapeHtml(o.kat)}</td><td>${escapeHtml(o.odaTipi)}</td><td>${escapeHtml(o.durum)}</td></tr>`
        ).join("");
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
        const sel = document.getElementById("oTip");
        if (sel && Array.isArray(list) && list.length) {
            sel.innerHTML = list.map(t =>
                `<option value="${Number(t.id)}">${Number(t.id)} - ${escapeHtml(t.tipAdi)} (${escapeHtml(t.temelFiyat)} ₺)</option>`
            ).join("");
        }
    } catch (e) {}
}

async function odalarYukle() {
    try {
        const list = await apiFetch("/api/odalar");
        document.getElementById("kOda").textContent = list.length;

        const sel = document.getElementById("gorselOdaSec");
        if (sel) {
            sel.innerHTML = list.map(o => `<option value="${Number(o.id)}">Oda ${escapeHtml(o.odaNumarasi)} (${escapeHtml(o.odaTipi ? o.odaTipi.tipAdi : '')})</option>`).join("");
        }

        document.getElementById("admOdaBody").innerHTML = list.map(o => `
            <tr>
                <td><strong>${escapeHtml(o.odaNumarasi)}</strong></td>
                <td>${escapeHtml(o.odaTipi ? o.odaTipi.tipAdi : '-')}</td>
                <td>${escapeHtml(o.durum)}</td>
                <td>
                    <select onchange="odaDurumDegistir(${Number(o.id)}, this.value)" style="padding:4px;font-size:0.8rem;">
                        <option value="bos" ${o.durum === 'bos' ? 'selected' : ''}>bos</option>
                        <option value="dolu" ${o.durum === 'dolu' ? 'selected' : ''}>dolu</option>
                        <option value="temizlikte" ${o.durum === 'temizlikte' ? 'selected' : ''}>temizlikte</option>
                        <option value="bakimda" ${o.durum === 'bakimda' ? 'selected' : ''}>bakimda</option>
                    </select>
                </td>
                <td><button class="btn-danger" onclick="odaSil(${Number(o.id)})">Sil</button></td>
            </tr>
        `).join("");
    } catch (e) {
        showToast(e.message, true);
    }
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

        showToast(`Oda eklendi${files.length ? ` ve ${files.length} görsel yüklendi` : ""}.`);
        e.target.reset();
        odalarYukle();
    } catch (err) {
        showToast(err.message, true);
    }
}

async function odaSil(id) {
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
    } catch (err) {
        showToast(err.message, true);
    }
}

async function rezListesiYukle() {
    try {
        const list = await apiFetch("/api/yonetici/rezervasyonlar", { headers: authHeaders(false) });
        document.getElementById("admRezBody").innerHTML = list.map(r => `
            <tr>
                <td>#${escapeHtml(r.id)}</td>
                <td>${escapeHtml(r.misafirAdSoyad)}</td>
                <td>Oda ${escapeHtml(r.odaNumarasi)}</td>
                <td>${escapeHtml(r.girisTarihi)}</td>
                <td>${escapeHtml(r.cikisTarihi)}</td>
                <td>${escapeHtml(r.toplamTutar ?? 0)} ₺</td>
                <td><strong>${escapeHtml(r.durum)}</strong></td>
                <td style="display:flex;gap:4px;flex-wrap:wrap;">
                    ${r.durum === 'beklemede' ? `<button class="btn-sm btn-ok" onclick="rezDurum(${Number(r.id)}, 'onayli')">Onayla</button>` : ''}
                    ${(r.durum === 'beklemede' || r.durum === 'onayli') ? `<button class="btn-sm btn-warn" onclick="rezDurum(${Number(r.id)}, 'iptal')">İptal</button>` : '<small style="color:#64748b;">Resepsiyon işlemi</small>'}
                </td>
            </tr>
        `).join("");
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
        document.getElementById("admPersonelBody").innerHTML = list.map(p => `
            <tr style="opacity:${p.aktif ? '1' : '0.55'};">
                <td><strong>${escapeHtml(p.ad)} ${escapeHtml(p.soyad)}</strong><br><small>${escapeHtml(p.telefon)}</small></td>
                <td>${escapeHtml(p.gorev)}</td>
                <td>${escapeHtml(p.vardiya)}</td>
                <td>${escapeHtml(p.maas)} ₺</td>
                <td>${p.aktif ? '🟢 Aktif' : '⚪ Pasif'}</td>
                <td><button class="btn-sm ${p.aktif ? 'btn-warn' : 'btn-ok'}" onclick="personelDurumDegistir(${Number(p.id)})">${p.aktif ? 'Pasif Yap' : 'Aktif Et'}</button></td>
            </tr>
        `).join("");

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
            if (adaylar.length > 0) {
                sel.value = String(adaylar[0].id);
            }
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
                maas: parseFloat(document.getElementById("pMaas").value)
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

async function yetkiliHesapSil(id) {
    if (!confirm("Bu giriş hesabı silinsin mi?")) return;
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
}

async function yorumlarYukle() {
    try {
        const list = await apiFetch("/api/yonetici/degerlendirmeler", { headers: authHeaders(false) });
        document.getElementById("admYorumBody").innerHTML = list.map(y => `
            <tr>
                <td>${escapeHtml(y.kullaniciAdi)}</td>
                <td>${escapeHtml(y.odaNumarasi || '-')}</td>
                <td>${escapeHtml(y.puan)} ★</td>
                <td>
                    <div>${escapeHtml(y.yorum)}</div>
                    ${y.yoneticiYaniti ? `<small style="color:#0284c7;"><strong>Yanıt:</strong> ${escapeHtml(y.yoneticiYaniti)}</small>` : ''}
                </td>
                <td>${y.gorunur ? 'Görünür' : 'Gizli'}</td>
                <td style="display:flex;gap:4px;flex-wrap:wrap;">
                    <button class="btn-sm btn-info" onclick="yorumYanitla(${Number(y.id)})">Yanıtla</button>
                    <button class="btn-sm btn-warn" onclick="yorumGizle(${Number(y.id)})">${y.gorunur ? 'Gizle' : 'Göster'}</button>
                    <button class="btn-danger" onclick="yorumSil(${Number(y.id)})">Sil</button>
                </td>
            </tr>
        `).join("");
    } catch (e) {
        showToast(e.message, true);
    }
}

async function yorumYanitla(id) {
    const yanit = prompt("Misafir yorumuna yönetici yanıtınızı yazın:");
    if (!yanit || !yanit.trim()) return;
    try {
        await apiFetch(`/api/yonetici/degerlendirmeler/${id}/yanit`, {
            method: "PUT",
            headers: authHeaders(true),
            body: JSON.stringify({ yanit: yanit.trim() })
        });
        showToast("Yanıt kaydedildi.");
        yorumlarYukle();
    } catch (e) {
        showToast(e.message, true);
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

async function yorumSil(id) {
    try {
        await apiFetch(`/api/yonetici/degerlendirmeler/${id}`, { method: "DELETE", headers: authHeaders(false) });
        showToast("Yorum silindi.");
        yorumlarYukle();
    } catch (e) {
        showToast(e.message, true);
    }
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
        document.getElementById("admCrmBody").innerHTML = list.map(m => `
            <tr>
                <td>#${escapeHtml(m.id)}</td>
                <td><strong>${escapeHtml(m.adSoyad)}</strong></td>
                <td>${escapeHtml(m.telefon)}<br><small>${escapeHtml(m.eposta)}</small></td>
                <td>${escapeHtml(m.rezSayisi)}</td>
                <td><span class="badge">${escapeHtml(m.sadakatPuani)} Puan</span></td>
                <td>${escapeHtml(m.crmNotu || '-')}</td>
                <td>${m.karaListe ? '⛔ Kara Liste' : '✅ Normal'}</td>
                <td><button class="btn-sm btn-info" onclick="crmDuzenle(${Number(m.id)}, ${Boolean(m.karaListe)})">Not / Kara Liste</button></td>
            </tr>
        `).join("");
    } catch (e) {
        showToast(e.message, true);
    }
}

async function crmDuzenle(id, mevcutKl) {
    const not = prompt("Müşteri için CRM notu girin:");
    if (not === null) return;
    const kl = confirm("Bu müşteri KARA LİSTEYE alınsın mı? (Tamam = Kara Liste, İptal = Normal)");
    try {
        await apiFetch(`/api/yonetici/musteriler-crm/${id}`, {
            method: "PUT",
            headers: authHeaders(true),
            body: JSON.stringify({ crmNotu: not, karaListe: kl })
        });
        showToast("Müşteri CRM kaydı güncellendi.");
        crmYukle();
    } catch (e) {
        showToast(e.message, true);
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
                    <td><button class="btn-sm btn-info" onclick="stokArtir(${Number(s.id)}, ${Number(s.miktar) + 20})">+20 Ekle</button></td>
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
                    <td>${t.durum === 'tamamlandi' ? '🟢 Tamamlandı' : '🟡 ' + escapeHtml(t.durum)}</td>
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
                    <td>${a.durum === 'cozuldu' ? '🟢 Çözüldü' : '🔴 ' + escapeHtml(a.durum)}</td>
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
            body: JSON.stringify({ miktar: yeniMiktar })
        });
        showToast("Stok güncellendi.");
        operasyonYukle();
    } catch (e) {
        showToast(e.message, true);
    }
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
                <td>${k.aktif ? '🟢 Aktif' : '⚪ Pasif'}</td>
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

async function kampanyaSil(id) {
    if (!confirm("Bu kampanya kalıcı olarak silinsin mi?")) return;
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
