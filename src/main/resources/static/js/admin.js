let token = localStorage.getItem("jwt_token") || "";
let user = localStorage.getItem("jwt_user") || "";
let role = localStorage.getItem("jwt_role") || "";
let sonRaporVerisi = [];

document.addEventListener("DOMContentLoaded", () => {
    kontrolEt();
});

function showToast(msg, isError = false) {
    const t = document.getElementById("toast");
    t.textContent = msg;
    t.style.borderLeftColor = isError ? "#dc2626" : "#d4af37";
    t.classList.remove("hidden");
    setTimeout(() => t.classList.add("hidden"), 4000);
}

function kontrolEt() {
    const gate = document.getElementById("adminLoginGate");
    const root = document.getElementById("adminPanelRoot");
    const bar = document.getElementById("adminAuthBar");

    if (token && role.toLowerCase().includes("yonetici")) {
        gate.classList.add("hidden");
        root.classList.remove("hidden");
        const userEl = document.getElementById("adminUserName");
        if (userEl) userEl.textContent = user || "admin";
        aylikRaporYukle();
        temizlikYukle();
        bugunHareketYukle();
        odalarYukle();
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
        const res = await fetch("/api/auth/login", {
            method: "POST",
            headers: { "Content-Type": "application/json" },
            body: JSON.stringify({ kullaniciAdi, sifre })
        });
        const data = await res.json();
        if (!res.ok) throw new Error(data.message || "Giriş başarısız.");
        if (!data.rol || !data.rol.toLowerCase().includes("yonetici")) {
            throw new Error("Bu hesap Yönetici yetkisine sahip değil!");
        }

        token = data.token;
        user = data.kullaniciAdi;
        role = data.rol;
        localStorage.setItem("jwt_token", token);
        localStorage.setItem("jwt_user", user);
        localStorage.setItem("jwt_role", role);
        kontrolEt();
        showToast("Yönetici paneline hoş geldiniz.");
    } catch (err) {
        showToast(err.message, true);
    }
}

function adminLogout() {
    localStorage.removeItem("jwt_token");
    localStorage.removeItem("jwt_user");
    localStorage.removeItem("jwt_role");
    token = ""; user = ""; role = "";
    kontrolEt();
}

function openAdminTab(tab, btn) {
    document.querySelectorAll(".panel-sec").forEach(s => s.classList.remove("active"));
    document.querySelectorAll(".side-btn").forEach(b => b.classList.remove("active"));
    document.getElementById("adm-" + tab).classList.add("active");
    if (btn) btn.classList.add("active");

    if (tab === "odalar") odalarYukle();
    if (tab === "rezervasyonlar") rezListesiYukle();
    if (tab === "personel") personelYukle();
    if (tab === "yorumlar") yorumlarYukle();
    if (tab === "audit") auditYukle();
}

async function aylikRaporYukle() {
    const yil = document.getElementById("rYil").value;
    const ay = document.getElementById("rAy").value;
    try {
        const res = await fetch(`/api/raporlar/aylik-gelir?yil=${yil}&ay=${ay}`, {
            headers: { "Authorization": "Bearer " + token }
        });
        sonRaporVerisi = await res.json();
        if (sonRaporVerisi.length > 0) {
            document.getElementById("kGelir").textContent = sonRaporVerisi[0].toplamGelir + " ₺";
            document.getElementById("kRez").textContent = sonRaporVerisi[0].toplamRezervasyon;
            document.getElementById("kDoluluk").textContent = "%" + sonRaporVerisi[0].dolulukOrani;
        }
    } catch (e) {}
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
    const res = await fetch("/api/raporlar/oda-temizlik-durumu", { headers: { "Authorization": "Bearer " + token } });
    const list = await res.json();
    document.getElementById("temizlikBody").innerHTML = list.map(o =>
        `<tr><td><strong>${o.odaNumarasi}</strong></td><td>${o.kat}</td><td>${o.odaTipi}</td><td>${o.durum}</td></tr>`
    ).join("");
}

async function bugunHareketYukle() {
    const res = await fetch("/api/raporlar/gunluk-giris-cikis", { headers: { "Authorization": "Bearer " + token } });
    const list = await res.json();
    document.getElementById("bugunHareketBody").innerHTML = list.length
        ? list.map(r => `<tr><td>#${r.rezervasyonId}</td><td>${r.misafirAdSoyad}</td><td>${r.odaNumarasi}</td><td>${r.durum}</td></tr>`).join("")
        : `<tr><td colspan="4" class="muted">Bugün planlı giriş/çıkış bulunmuyor.</td></tr>`;
}

async function odalarYukle() {
    const res = await fetch("/api/odalar");
    const list = await res.json();
    document.getElementById("kOda").textContent = list.length;

    const sel = document.getElementById("gorselOdaSec");
    if (sel) {
        sel.innerHTML = list.map(o => `<option value="${o.id}">Oda ${o.odaNumarasi} (${o.odaTipi ? o.odaTipi.tipAdi : ''})</option>`).join("");
    }

    document.getElementById("admOdaBody").innerHTML = list.map(o => `
        <tr>
            <td><strong>${o.odaNumarasi}</strong></td>
            <td>${o.odaTipi ? o.odaTipi.tipAdi : '-'}</td>
            <td>${o.durum}</td>
            <td>
                <select onchange="odaDurumDegistir(${o.id}, this.value)" style="padding:4px;font-size:0.8rem;">
                    <option value="bos" ${o.durum==='bos'?'selected':''}>bos</option>
                    <option value="dolu" ${o.durum==='dolu'?'selected':''}>dolu</option>
                    <option value="temizlikte" ${o.durum==='temizlikte'?'selected':''}>temizlikte</option>
                    <option value="bakimda" ${o.durum==='bakimda'?'selected':''}>bakimda</option>
                </select>
            </td>
            <td><button class="btn-danger" onclick="odaSil(${o.id})">Sil</button></td>
        </tr>
    `).join("");
}

async function odaDurumDegistir(id, yeniDurum) {
    await fetch(`/api/yonetici/odalar/${id}/detay-guncelle`, {
        method: "PUT",
        headers: { "Content-Type": "application/json", "Authorization": "Bearer " + token },
        body: JSON.stringify({ durum: yeniDurum, metrekare: 35, yatakTipi: "Çift Kişilik", manzara: "Deniz Manzarası" })
    });
    showToast("Oda durumu güncellendi: " + yeniDurum);
    temizlikYukle();
}

async function odaEkle(e) {
    e.preventDefault();
   const odaNumarasi = document.getElementById("oNo").value.trim();
    const kat = parseInt(document.getElementById("oKat").value, 10);
    const odaTipiId = parseInt(document.getElementById("oTip").value, 10);

    try {
        const res = await fetch("/api/yonetici/odalar", {
            method: "POST",
            headers: {
                "Content-Type": "application/json",
                "Authorization": "Bearer " + token
            },
            body: JSON.stringify({ odaNumarasi, kat, odaTipiId })
        });
        const data = await res.json().catch(() => ({}));
        if (!res.ok) throw new Error(data.message || data.error || "Oda eklenemedi.");

        const yeniOdaId = data.id || data.odaId;
        const files = document.getElementById("oGorseller")?.files || [];

        if (yeniOdaId && files.length > 0) {
            for (const file of files) {
                const fd = new FormData();
                fd.append("file", file);
                fd.append("kategori", "genel"); // Kullanıcı seçmez, backend uyumu için sabit
                await fetch(`/api/yonetici/odalar/${yeniOdaId}/gorsel`, {
                    method: "POST",
                    headers: { "Authorization": "Bearer " + token },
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
    const res = await fetch(`/api/yonetici/odalar/${id}`, { method: "DELETE", headers: { "Authorization": "Bearer " + token } });
    if (res.ok) { showToast("Oda silindi."); odalarYukle(); }
    else showToast("Oda silinemedi.", true);
}

async function gorselYukle(e) {
    e.preventDefault();
    const odaId = document.getElementById("gorselOdaSec").value;
    const files = document.getElementById("gorselDosya").files;
    if (!odaId || !files.length) return;

    try {
        for (const file of files) {
            const fd = new FormData();
            fd.append("file", file);
            fd.append("kategori", "genel");
            const res = await fetch(`/api/yonetici/odalar/${odaId}/gorsel`, {
                method: "POST",
                headers: { "Authorization": "Bearer " + token },
                body: fd
            });
            if (!res.ok) throw new Error(`"${file.name}" yüklenemedi.`);
        }
        showToast(`${files.length} görsel başarıyla yüklendi.`);
        document.getElementById("gorselDosya").value = "";
    } catch (err) {
        showToast(err.message, true);
    }
}

async function rezListesiYukle() {
    const res = await fetch("/api/yonetici/rezervasyonlar", { headers: { "Authorization": "Bearer " + token } });
    const list = await res.json();
    document.getElementById("admRezBody").innerHTML = list.map(r => `
        <tr>
            <td>#${r.id}</td>
            <td>${r.misafirAdSoyad}</td>
            <td>Oda ${r.odaNumarasi}</td>
            <td>${r.girisTarihi}</td>
            <td>${r.cikisTarihi}</td>
            <td>${r.toplamTutar} ₺</td>
            <td><strong>${r.durum}</strong></td>
            <td style="display:flex;gap:4px;flex-wrap:wrap;">
                <button class="btn-sm btn-info" onclick="rezDurum(${r.id}, 'aktif')">Check-in</button>
                <button class="btn-sm btn-ok" onclick="rezDurum(${r.id}, 'tamamlandi')">Check-out</button>
                <button class="btn-sm btn-warn" onclick="rezDurum(${r.id}, 'iptal')">İptal</button>
            </td>
        </tr>
    `).join("");
}

async function rezDurum(id, durum) {
    const res = await fetch(`/api/yonetici/rezervasyonlar/${id}/durum`, {
        method: "PUT",
        headers: { "Content-Type": "application/json", "Authorization": "Bearer " + token },
        body: JSON.stringify({ durum })
    });
    if (res.ok) { showToast("Rezervasyon #" + id + " -> " + durum); rezListesiYukle(); odalarYukle(); }
}

async function personelYukle() {
    const res = await fetch("/api/yonetici/personeller-detay", { headers: { "Authorization": "Bearer " + token } });
    const list = await res.json();
    document.getElementById("admPersonelBody").innerHTML = list.map(p => `
        <tr style="opacity:${p.aktif ? '1' : '0.55'};">
            <td><strong>${p.ad} ${p.soyad}</strong><br><small>${p.telefon}</small></td>
            <td>${p.gorev}</td>
            <td>${p.vardiya}</td>
            <td>${p.maas} ₺</td>
            <td>${p.aktif ? '🟢 Aktif' : '⚪ Pasif'}</td>
            <td><button class="btn-sm ${p.aktif ? 'btn-warn' : 'btn-ok'}" onclick="personelDurumDegistir(${p.id})">${p.aktif ? 'Pasif Yap' : 'Aktif Et'}</button></td>
        </tr>
    `).join("");
}

async function personelKaydet(e) {
    e.preventDefault();
    const res = await fetch("/api/yonetici/personeller-detay", {
        method: "POST",
        headers: { "Content-Type": "application/json", "Authorization": "Bearer " + token },
        body: JSON.stringify({
            ad: document.getElementById("pAd").value.trim(),
            soyad: document.getElementById("pSoyad").value.trim(),
            gorev: document.getElementById("pGorev").value,
            telefon: document.getElementById("pTel").value.trim(),
            vardiya: document.getElementById("pVardiya").value,
            maas: parseFloat(document.getElementById("pMaas").value)
        })
    });
    if (res.ok) { showToast("Personel eklendi."); e.target.reset(); personelYukle(); }
}

async function personelDurumDegistir(id) {
    await fetch(`/api/yonetici/personeller-detay/${id}/durum`, { method: "PUT", headers: { "Authorization": "Bearer " + token } });
    showToast("Personel durumu güncellendi.");
    personelYukle();
}

async function yorumlarYukle() {
    const res = await fetch("/api/yonetici/degerlendirmeler", { headers: { "Authorization": "Bearer " + token } });
    const list = await res.json();
    document.getElementById("admYorumBody").innerHTML = list.map(y => `
        <tr>
            <td>${y.kullaniciAdi}</td>
            <td>${y.odaNumarasi || '-'}</td>
            <td>${y.puan} ★</td>
            <td>
                <div>${y.yorum}</div>
                ${y.yoneticiYaniti ? `<small style="color:#0284c7;"><strong>Yanıt:</strong> ${y.yoneticiYaniti}</small>` : ''}
            </td>
            <td>${y.gorunur ? 'Görünür' : 'Gizli'}</td>
            <td style="display:flex;gap:4px;flex-wrap:wrap;">
                <button class="btn-sm btn-info" onclick="yorumYanitla(${y.id})">Yanıtla</button>
                <button class="btn-sm btn-warn" onclick="yorumGizle(${y.id})">${y.gorunur ? 'Gizle' : 'Göster'}</button>
                <button class="btn-danger" onclick="yorumSil(${y.id})">Sil</button>
            </td>
        </tr>
    `).join("");
}

async function yorumYanitla(id) {
    const yanit = prompt("Misafir yorumuna yönetici yanıtınızı yazın:");
    if (!yanit) return;
    await fetch(`/api/yonetici/degerlendirmeler/${id}/yanit`, {
        method: "PUT",
        headers: { "Content-Type": "application/json", "Authorization": "Bearer " + token },
        body: JSON.stringify({ yanit })
    });
    showToast("Yanıt kaydedildi.");
    yorumlarYukle();
}

async function yorumGizle(id) {
    await fetch(`/api/yonetici/degerlendirmeler/${id}/gorunurluk`, { method: "PUT", headers: { "Authorization": "Bearer " + token } });
    showToast("Görünürlük değiştirildi.");
    yorumlarYukle();
}

async function yorumSil(id) {
    await fetch(`/api/yonetici/degerlendirmeler/${id}`, { method: "DELETE", headers: { "Authorization": "Bearer " + token } });
    showToast("Yorum silindi.");
    yorumlarYukle();
}

async function auditYukle() {
    const res = await fetch("/api/yonetici/audit-logs", { headers: { "Authorization": "Bearer " + token } });
    const list = await res.json();
    document.getElementById("admAuditBody").innerHTML = list.map(a => `
        <tr><td>#${a.id}</td><td><strong>${a.kim}</strong></td><td>${a.neYapti}</td><td>${a.detay}</td><td>${a.neZaman}</td></tr>
    `).join("");
}
const origOpenTab = openAdminTab;
openAdminTab = function(tab, btn) {
    origOpenTab(tab, btn);
    if (tab === "crm") crmYukle();
    if (tab === "operasyon") operasyonYukle();
    if (tab === "kampanya") kampanyaYukle();
};

async function crmYukle() {
    const res = await fetch("/api/yonetici/musteriler-crm", { headers: { "Authorization": "Bearer " + token } });
    const list = await res.json();
    document.getElementById("admCrmBody").innerHTML = list.map(m => `
        <tr>
            <td>#${m.id}</td>
            <td><strong>${m.adSoyad}</strong></td>
            <td>${m.telefon}<br><small>${m.eposta}</small></td>
            <td>${m.rezSayisi}</td>
            <td><span class="badge">${m.sadakatPuani} Puan</span></td>
            <td>${m.crmNotu || '-'}</td>
            <td>${m.karaListe ? '⛔ Kara Liste' : '✅ Normal'}</td>
            <td><button class="btn-sm btn-info" onclick="crmDuzenle(${m.id}, ${m.karaListe})">Not / Kara Liste</button></td>
        </tr>
    `).join("");
}

async function crmDuzenle(id, mevcutKl) {
    const not = prompt("Müşteri için CRM notu girin:");
    if (not === null) return;
    const kl = confirm("Bu müşteri KARA LİSTEYE alınsın mı? (Tamam = Kara Liste, İptal = Normal)");
    await fetch(`/api/yonetici/musteriler-crm/${id}`, {
        method: "PUT",
        headers: { "Content-Type": "application/json", "Authorization": "Bearer " + token },
        body: JSON.stringify({ crmNotu: not, karaListe: kl })
    });
    showToast("Müşteri CRM kaydı güncellendi.");
    crmYukle();
}

async function operasyonYukle() {
    const res = await fetch("/api/operasyon/ozet", { headers: { "Authorization": "Bearer " + token } });
    const data = await res.json();
    document.getElementById("admStokBody").innerHTML = (data.stoklar || []).map(s => `
        <tr>
            <td><strong>${s.urunAdi}</strong></td>
            <td>${s.kategori}</td>
            <td style="color:${s.miktar <= s.kritikEsik ? '#dc2626' : '#16a34a'};font-weight:700;">${s.miktar}</td>
            <td>${s.kritikEsik}</td>
            <td><button class="btn-sm btn-info" onclick="stokArtir(${s.id}, ${s.miktar + 20})">+20 Ekle</button></td>
        </tr>
    `).join("");

    const tHtml = (data.temizlik || []).map(t => `<div>🧹 Oda ${t.odaNo} (${t.personel}) — ${t.durum}</div>`).join("");
    const aHtml = (data.arizalar || []).map(a => `<div>🔧 Oda ${a.odaNo}: ${a.aciklama} [${a.oncelik}]</div>`).join("");
    document.getElementById("opLogBox").innerHTML = (tHtml + aHtml) || "Henüz operasyon kaydı yok.";
}

async function stokArtir(id, yeniMiktar) {
    await fetch(`/api/operasyon/stok/${id}`, {
        method: "PUT",
        headers: { "Content-Type": "application/json", "Authorization": "Bearer " + token },
        body: JSON.stringify({ miktar: yeniMiktar })
    });
    showToast("Stok güncellendi.");
    operasyonYukle();
}

async function temizlikAta(e) {
    e.preventDefault();
    await fetch("/api/operasyon/temizlik-ata", {
        method: "POST",
        headers: { "Content-Type": "application/json", "Authorization": "Bearer " + token },
        body: JSON.stringify({
            odaId: parseInt(document.getElementById("tOdaId").value),
            personelId: parseInt(document.getElementById("tPersId").value),
            notlar: document.getElementById("tNot").value
        })
    });
    showToast("Temizlik görevi atandı.");
    e.target.reset();
    operasyonYukle();
}

async function arizaOlustur(e) {
    e.preventDefault();
    await fetch("/api/operasyon/ariza-ekle", {
        method: "POST",
        headers: { "Content-Type": "application/json", "Authorization": "Bearer " + token },
        body: JSON.stringify({
            odaId: parseInt(document.getElementById("aOdaId").value),
            aciklama: document.getElementById("aAcik").value,
            oncelik: document.getElementById("aOnc").value
        })
    });
    showToast("Arıza kaydı oluşturuldu.");
    e.target.reset();
    operasyonYukle();
}

async function kampanyaYukle() {
    const res = await fetch("/api/yonetici/kampanyalar", { headers: { "Authorization": "Bearer " + token } });
    const list = await res.json();
    document.getElementById("admKampanyaBody").innerHTML = list.map(k => `
        <tr><td><strong>${k.kod}</strong></td><td>${k.aciklama}</td><td>%${k.indirimOrani}</td><td>${k.aktif ? 'Aktif' : 'Pasif'}</td></tr>
    `).join("");
}

async function kampanyaOlustur(e) {
    e.preventDefault();
    await fetch("/api/yonetici/kampanyalar", {
        method: "POST",
        headers: { "Content-Type": "application/json", "Authorization": "Bearer " + token },
        body: JSON.stringify({
            kod: document.getElementById("kKod").value,
            aciklama: document.getElementById("kAcik").value,
            indirimOrani: parseInt(document.getElementById("kOran").value)
        })
    });
    showToast("Kampanya yayınlandı.");
    e.target.reset();
    kampanyaYukle();
}
