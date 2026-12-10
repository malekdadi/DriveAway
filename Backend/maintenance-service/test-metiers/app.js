// Utilitaire d'appel HTTP avec journalisation en direct
async function apiCall(method, url, body = null) {
  const start = performance.now();
  const options = {
    method,
    cache: "no-store",
    headers: { Accept: "application/json" }
  };
  if (body !== null) {
    options.headers["Content-Type"] = "application/json";
    options.body = typeof body === "string" ? body : JSON.stringify(body);
  }

  let status = 0;
  let data = null;
  let rawText = "";
  try {
    const resp = await fetch(url, options);
    status = resp.status;
    rawText = await resp.text();
    try {
      data = rawText ? JSON.parse(rawText) : null;
    } catch {
      data = rawText;
    }
  } catch (err) {
    status = 0;
    data = { error: err.message };
    rawText = JSON.stringify(data);
  }

  const duration = Math.round(performance.now() - start);
  appendLog(method, url, status, duration);
  return { ok: status >= 200 && status < 300, status, data, rawText, duration };
}

function appendLog(method, url, status, duration) {
  const container = document.getElementById("http-log");
  if (container.querySelector("p.muted")) {
    container.innerHTML = "";
  }
  const entry = document.createElement("div");
  entry.className = "log-entry";
  const statusClass = status >= 200 && status < 300 ? "ok" : status === 409 || status === 404 ? "warn" : "err";
  entry.innerHTML = `
    <span><strong>${method}</strong> ${escapeHtml(url)}</span>
    <span><span class="pill ${statusClass}">HTTP ${status || "ERR"}</span> • ${duration} ms</span>
  `;
  container.prepend(entry);
}

function escapeHtml(str) {
  return String(str ?? "")
    .replaceAll("&", "&amp;")
    .replaceAll("<", "&lt;")
    .replaceAll(">", "&gt;");
}

// Gestion des onglets
document.querySelectorAll(".tab").forEach((btn) => {
  btn.addEventListener("click", () => {
    document.querySelectorAll(".tab").forEach((t) => t.classList.remove("active"));
    document.querySelectorAll(".tab-content").forEach((c) => c.classList.remove("active"));
    btn.classList.add("active");
    document.getElementById(`tab-${btn.dataset.tab}`).classList.add("active");
    if (btn.dataset.tab === "avances") {
      loadDashboard();
    }
  });
});

// Vérification santé Actuator
async function checkHealth() {
  const pill = document.getElementById("backend-status");
  const res = await apiCall("GET", "/actuator/health");
  if (res.ok && res.data && res.data.status === "UP") {
    pill.className = "health-pill up";
    pill.innerHTML = `<span class="dot"></span><span>Backend : UP (8086)</span>`;
    return true;
  }
  pill.className = "health-pill down";
  pill.innerHTML = `<span class="dot"></span><span>Backend : HORS LIGNE (HTTP ${res.status})</span>`;
  return false;
}

document.getElementById("btn-check-health").addEventListener("click", checkHealth);

// ── MÉTIERS SIMPLES : INTERVENTIONS ───────────────────────────────────────────
async function loadInterventions() {
  const box = document.getElementById("list-interventions");
  const res = await apiCall("GET", "/api/maintenance/interventions");
  if (!res.ok) {
    const msg =
      res.status === 0 || res.status === 502
        ? `Backend inaccessible (HTTP ${res.status}) — Démarrez Spring Boot sur le port 8086.`
        : `Erreur HTTP ${res.status} : ${escapeHtml(res.rawText)}`;
    box.innerHTML = `<p class="muted">${msg}</p>`;
    return;
  }
  const items = Array.isArray(res.data) ? res.data : [];
  if (items.length === 0) {
    box.innerHTML = `<p class="muted">Aucune intervention enregistrée.</p>`;
    return;
  }
  box.innerHTML = `
    <table>
      <thead>
        <tr>
          <th>ID</th>
          <th>Véhicule</th>
          <th>Type</th>
          <th>Statut</th>
          <th>Coût</th>
          <th>Actions</th>
        </tr>
      </thead>
      <tbody>
        ${items
          .map(
            (i, idx) => {
              const statusCls =
                i.statut === "TERMINEE"
                  ? "ok"
                  : i.statut === "ANNULEE"
                  ? "err"
                  : i.statut === "PLANIFIEE"
                  ? "info"
                  : "warn";
              return `
          <tr>
            <td>#${idx + 1}</td>
            <td>Véhicule ${i.vehiculeId}</td>
            <td>${escapeHtml(i.type)}</td>
            <td><span class="pill ${statusCls}">${escapeHtml(i.statut)}</span></td>
            <td>${i.coutTotal ?? 0} DT</td>
            <td class="actions-cell">
              ${
                i.statut !== "TERMINEE" && i.statut !== "ANNULEE"
                  ? `<button class="btn btn-ok btn-sm" onclick="terminerIntervention(${i.id})">Terminer</button>`
                  : ""
              }
              <button class="btn btn-danger btn-sm" onclick="supprimerIntervention(${i.id})">Suppr.</button>
            </td>
          </tr>
        `;
            }
          )
          .join("")}
      </tbody>
    </table>
  `;
}

window.terminerIntervention = async (id) => {
  await apiCall("PATCH", `/api/maintenance/interventions/${id}`, { statut: "TERMINEE" });
  await Promise.all([loadInterventions(), loadImmobs()]);
};

window.supprimerIntervention = async (id) => {
  await apiCall("DELETE", `/api/maintenance/interventions/${id}`);
  await loadInterventions();
};

document.getElementById("form-creer-intervention").addEventListener("submit", async (e) => {
  e.preventDefault();
  const fd = new FormData(e.target);
  const payload = {
    vehiculeId: Number(fd.get("vehiculeId")),
    type: fd.get("type"),
    statut: fd.get("statut"),
    kilometrage: fd.get("kilometrage") ? Number(fd.get("kilometrage")) : null,
    garageNom: fd.get("garageNom") || null,
    pieces: []
  };
  if (fd.get("pieceRef") && fd.get("pieceDes")) {
    payload.pieces.push({
      reference: fd.get("pieceRef"),
      designation: fd.get("pieceDes"),
      quantite: Number(fd.get("pieceQte") || 1),
      prixUnitaire: Number(fd.get("piecePrix") || 0)
    });
  }
  const res = await apiCall("POST", "/api/maintenance/interventions", payload);
  if (!res.ok) {
    alert(`Erreur HTTP ${res.status} : ${res.rawText}`);
  }
  await Promise.all([loadInterventions(), loadImmobs()]);
});

async function refreshWithFeedback(btn, fn) {
  const original = btn.dataset.originalText || btn.textContent;
  btn.dataset.originalText = original;
  btn.disabled = true;
  btn.textContent = "Rafraîchissement...";
  try {
    await Promise.all([fn(), new Promise((r) => setTimeout(r, 250))]);
    btn.textContent = "✓ Actualisé";
    setTimeout(() => {
      btn.textContent = original;
    }, 1500);
  } finally {
    btn.disabled = false;
  }
}

document.getElementById("btn-refresh-interventions").addEventListener("click", (e) => {
  refreshWithFeedback(e.currentTarget, loadInterventions);
});

// ── MÉTIERS SIMPLES : IMMOBILISATIONS ─────────────────────────────────────────
async function loadImmobs() {
  const box = document.getElementById("list-immobs");
  const res = await apiCall("GET", "/api/maintenance/immobilisations");
  if (!res.ok) {
    box.innerHTML = `<p class="muted">Erreur HTTP ${res.status}</p>`;
    return;
  }
  const items = Array.isArray(res.data) ? res.data : [];
  if (items.length === 0) {
    box.innerHTML = `<p class="muted">Aucune immobilisation.</p>`;
    return;
  }
  box.innerHTML = `
    <table>
      <thead>
        <tr>
          <th>ID</th>
          <th>Véhicule</th>
          <th>Motif</th>
          <th>Statut</th>
          <th>Actions</th>
        </tr>
      </thead>
      <tbody>
        ${items
          .map(
            (im) => `
          <tr>
            <td>#${im.id}</td>
            <td>Véhicule ${im.vehiculeId}</td>
            <td>${escapeHtml(im.motif)}</td>
            <td><span class="pill ${im.statut === "LEVEE" ? "ok" : "err"}">${escapeHtml(im.statut)}</span></td>
            <td class="actions-cell">
              ${
                im.statut === "ACTIVE"
                  ? `<button class="btn btn-ok btn-sm" onclick="leverImmob(${im.id})">Lever</button>`
                  : ""
              }
              <button class="btn btn-danger btn-sm" onclick="supprimerImmob(${im.id})">Suppr.</button>
            </td>
          </tr>
        `
          )
          .join("")}
      </tbody>
    </table>
  `;
}

window.leverImmob = async (id) => {
  await apiCall("PATCH", `/api/maintenance/immobilisations/${id}/lever`);
  await loadImmobs();
};

window.supprimerImmob = async (id) => {
  await apiCall("DELETE", `/api/maintenance/immobilisations/${id}`);
  await loadImmobs();
};

document.getElementById("form-creer-immob").addEventListener("submit", async (e) => {
  e.preventDefault();
  const fd = new FormData(e.target);
  const payload = {
    vehiculeId: Number(fd.get("vehiculeId")),
    motif: fd.get("motif")
  };
  if (fd.get("dateFinPrevue")) {
    payload.dateFinPrevue = `${fd.get("dateFinPrevue")}:00`;
  }
  const res = await apiCall("POST", "/api/maintenance/immobilisations", payload);
  if (!res.ok) {
    alert(`Erreur HTTP ${res.status} : ${res.rawText}`);
  }
  await loadImmobs();
});

document.getElementById("btn-refresh-immobs").addEventListener("click", (e) => {
  refreshWithFeedback(e.currentTarget, loadImmobs);
});

// ── MÉTIERS AVANCÉS : DASHBOARD DYNAMIQUE + GRAPHES ───────────────────────────
const KPI_META = {
  totalInterventions: { label: "Total interventions", icon: "🛠️", cls: "" },
  interventionsPlanifiees: { label: "Planifiées", icon: "📅", cls: "warn" },
  interventionsEnCours: { label: "En cours", icon: "⚙️", cls: "warn" },
  interventionsTerminees: { label: "Terminées", icon: "✅", cls: "ok" },
  vehiculesImmobilises: { label: "Véhicules immobilisés", icon: "🚫", cls: "err" },
  coutTotalGlobal: { label: "Coût total global", icon: "💰", cls: "ok", suffix: " DT" }
};

function renderDonutChart(interventions, dash) {
  const box = document.getElementById("chart-statuts");
  const counts = {
    PLANIFIEE: dash.interventionsPlanifiees ?? 0,
    EN_COURS: dash.interventionsEnCours ?? 0,
    TERMINEE: dash.interventionsTerminees ?? 0,
    ANNULEE: Array.isArray(interventions)
      ? interventions.filter((i) => i.statut === "ANNULEE").length
      : 0
  };
  const series = [
    { label: "Planifiées", value: counts.PLANIFIEE, color: "#38bdf8" },
    { label: "En cours", value: counts.EN_COURS, color: "#fbbf24" },
    { label: "Terminées", value: counts.TERMINEE, color: "#34d399" },
    { label: "Annulées", value: counts.ANNULEE, color: "#f87171" }
  ];
  const total = series.reduce((acc, s) => acc + s.value, 0);
  if (total === 0) {
    box.innerHTML = `<p class="muted">Aucune intervention à représenter.</p>`;
    return;
  }

  const r = 52;
  const c = 2 * Math.PI * r;
  let offset = 0;
  const circles = series
    .filter((s) => s.value > 0)
    .map((s) => {
      const len = (s.value / total) * c;
      const svg = `<circle cx="70" cy="70" r="${r}" fill="transparent" stroke="${s.color}" stroke-width="18" stroke-dasharray="${len.toFixed(2)} ${c.toFixed(2)}" stroke-dashoffset="${(-offset).toFixed(2)}" transform="rotate(-90 70 70)" />`;
      offset += len;
      return svg;
    })
    .join("");

  const legend = series
    .map((s) => {
      const pct = Math.round((s.value / total) * 100);
      return `<div class="legend-item"><span class="legend-swatch" style="background:${s.color}"></span><span>${s.label} : <strong>${s.value}</strong> (${pct}%)</span></div>`;
    })
    .join("");

  box.innerHTML = `
    <div class="donut-wrap">
      <svg width="140" height="140" viewBox="0 0 140 140" aria-label="Répartition par statut">
        <circle cx="70" cy="70" r="${r}" fill="transparent" stroke="#1e293b" stroke-width="18" />
        ${circles}
        <text x="70" y="67" text-anchor="middle" fill="#f1f5f9" font-size="20" font-weight="700">${total}</text>
        <text x="70" y="84" text-anchor="middle" fill="#94a3b8" font-size="10">total</text>
      </svg>
      <div class="legend">${legend}</div>
    </div>
  `;
}

function renderCostBars(interventions) {
  const box = document.getElementById("chart-couts");
  if (!Array.isArray(interventions) || interventions.length === 0) {
    box.innerHTML = `<p class="muted">Aucune donnée de coût disponible.</p>`;
    return;
  }
  const byType = {};
  for (const i of interventions) {
    const t = i.type || "AUTRE";
    byType[t] = (byType[t] || 0) + Number(i.coutTotal || 0);
  }
  const entries = Object.entries(byType).sort((a, b) => b[1] - a[1]);
  const max = Math.max(...entries.map(([, v]) => v), 1);

  box.innerHTML = `
    <div class="bar-chart">
      ${entries
        .map(([type, val]) => {
          const pct = Math.max(4, Math.round((val / max) * 100));
          return `
            <div class="bar-row">
              <span>${escapeHtml(type)}</span>
              <div class="bar-track"><div class="bar-fill" style="width:${pct}%"></div></div>
              <span style="text-align:right;font-weight:600;">${val.toFixed(1)} DT</span>
            </div>
          `;
        })
        .join("")}
    </div>
  `;
}

async function loadDashboard() {
  const box = document.getElementById("dashboard-result");
  const updatedEl = document.getElementById("dashboard-updated");
  const [dashRes, listRes] = await Promise.all([
    apiCall("GET", "/api/maintenance/interventions/dashboard"),
    apiCall("GET", "/api/maintenance/interventions")
  ]);

  if (!dashRes.ok) {
    box.innerHTML = `<p class="muted">Erreur HTTP ${dashRes.status}</p>`;
    return;
  }

  const d = dashRes.data;
  box.innerHTML = Object.entries(d)
    .map(([k, v]) => {
      const meta = KPI_META[k] || { label: k, icon: "📊", cls: "", suffix: "" };
      return `
        <div class="kpi ${meta.cls}">
          <div class="label"><span>${meta.label}</span><span>${meta.icon}</span></div>
          <div class="val">${escapeHtml(v)}${meta.suffix || ""}</div>
        </div>
      `;
    })
    .join("");

  renderDonutChart(listRes.ok ? listRes.data : [], d);
  renderCostBars(listRes.ok ? listRes.data : []);
  updatedEl.textContent = `Dernière mise à jour : ${new Date().toLocaleTimeString("fr-FR")}`;
}

document.getElementById("btn-load-dashboard").addEventListener("click", (e) => {
  refreshWithFeedback(e.currentTarget, loadDashboard);
});

setInterval(() => {
  const auto = document.getElementById("toggle-auto-dashboard")?.checked;
  const tabActive = document.getElementById("tab-avances")?.classList.contains("active");
  if (auto && tabActive) {
    loadDashboard();
  }
}, 5000);

document.getElementById("form-tco").addEventListener("submit", async (e) => {
  e.preventDefault();
  const vehiculeId = new FormData(e.target).get("vehiculeId");
  const box = document.getElementById("tco-result");
  const res = await apiCall("GET", `/api/maintenance/interventions/tco/${vehiculeId}`);
  if (!res.ok) {
    box.innerHTML = `<span class="pill err">Erreur HTTP ${res.status}</span>`;
    return;
  }
  const t = res.data || {};
  const cout = Number(t.totalCoutEntretien ?? t.coutTotalMaintenance ?? 0);
  const seuil = Number(t.seuilReforme ?? 3000);
  const pct = Math.min(100, Math.round((cout / seuil) * 100));
  const alerte = Boolean(t.seuilReformeAtteint || t.seuilReformeDepasse);
  box.innerHTML = `
    <div style="display:flex;justify-content:space-between;align-items:center;margin-bottom:0.65rem;">
      <strong>Véhicule #${escapeHtml(t.vehiculeId ?? vehiculeId)}</strong>
      <span class="pill ${alerte ? "err" : "ok"}">${alerte ? "Alerte réforme" : "État économique OK"}</span>
    </div>
    <div style="display:grid;grid-template-columns:repeat(2,1fr);gap:0.5rem;margin-bottom:0.75rem;">
      <div class="kpi"><div class="label">Coût total</div><div class="val" style="font-size:1.1rem;">${cout.toFixed(1)} DT</div></div>
      <div class="kpi"><div class="label">Interventions</div><div class="val" style="font-size:1.1rem;">${escapeHtml(t.nombreInterventions ?? 0)}</div></div>
    </div>
    <div style="font-size:0.8rem;color:var(--muted);margin-bottom:0.3rem;">Seuil de réforme : ${cout.toFixed(0)} / ${seuil} DT (${pct}%)</div>
    <div class="bar-track" style="margin-bottom:0.65rem;">
      <div class="bar-fill" style="width:${Math.max(4, pct)}%;background:${alerte ? "var(--err)" : "linear-gradient(90deg,#0ea5e9,#34d399)"};"></div>
    </div>
    <div style="font-size:0.84rem;color:var(--text);">${escapeHtml(t.recommandation ?? "")}</div>
  `;
});

document.getElementById("btn-load-garages").addEventListener("click", async (e) => {
  const btn = e.currentTarget;
  const box = document.getElementById("garages-result");
  await refreshWithFeedback(btn, async () => {
    const res = await apiCall("GET", "/api/maintenance/interventions/garages-proches");
    if (!res.ok) {
      box.innerHTML = `<span class="pill err">Erreur HTTP ${res.status}</span>`;
      return;
    }
    const list = Array.isArray(res.data) ? res.data : [];
    if (list.length === 0) {
      box.innerHTML = `<p class="muted">Aucun garage trouvé.</p>`;
      return;
    }
    box.innerHTML = list
      .map(
        (g) => `
        <div style="display:flex;justify-content:space-between;align-items:center;gap:0.75rem;margin-bottom:0.65rem;padding-bottom:0.65rem;border-bottom:1px solid var(--border);">
          <div>
            <strong>🔧 ${escapeHtml(g.nomGarage || g.nom || "Garage")}</strong>
            <div class="muted" style="font-size:0.82rem;">📍 ${escapeHtml(g.adresse || "")}</div>
          </div>
          <div style="display:flex;gap:0.4rem;flex-shrink:0;">
            <span class="pill info">${escapeHtml(g.distanceKm)} km</span>
            <span class="pill ok">${escapeHtml(g.dureeMinutes)} min</span>
          </div>
        </div>
      `
      )
      .join("");
  });
});

document.getElementById("form-recherche").addEventListener("submit", async (e) => {
  e.preventDefault();
  const fd = new FormData(e.target);
  const params = new URLSearchParams();
  for (const [k, v] of fd.entries()) {
    if (v !== "") params.append(k, v);
  }
  const box = document.getElementById("recherche-result");
  const res = await apiCall("GET", `/api/maintenance/interventions/recherche?${params.toString()}`);
  if (!res.ok) {
    box.innerHTML = `<p class="muted">Erreur HTTP ${res.status}</p>`;
    return;
  }
  const content = res.data?.content || [];
  box.innerHTML = `
    <p class="muted" style="margin-bottom:0.5rem;">
      Total : ${res.data?.totalElements ?? content.length} élément(s) • Page ${(res.data?.number ?? 0) + 1}/${res.data?.totalPages ?? 1}
    </p>
    <pre class="code-box">${escapeHtml(JSON.stringify(content, null, 2))}</pre>
  `;
});

// ── TESTEUR API LIBRE ─────────────────────────────────────────────────────────
document.querySelectorAll(".preset-btn").forEach((btn) => {
  btn.addEventListener("click", () => {
    const form = document.getElementById("form-api-tester");
    form.querySelector('select[name="method"]').value = btn.dataset.method;
    form.querySelector('input[name="url"]').value = btn.dataset.url;
    form.dispatchEvent(new Event("submit"));
  });
});

document.getElementById("form-api-tester").addEventListener("submit", async (e) => {
  e.preventDefault();
  const fd = new FormData(e.target);
  const method = fd.get("method");
  const url = fd.get("url");
  const rawBody = document.getElementById("api-body").value.trim();
  const body = method === "POST" || method === "PATCH" ? (rawBody || "{}") : null;
  const res = await apiCall(method, url, body);

  document.getElementById("api-status").textContent = `HTTP ${res.status || "ERR"}`;
  document.getElementById("api-time").textContent = `${res.duration} ms`;
  document.getElementById("api-output").textContent =
    typeof res.data === "object" && res.data !== null ? JSON.stringify(res.data, null, 2) : res.rawText || "(vide)";
});

document.getElementById("btn-clear-log").addEventListener("click", () => {
  document.getElementById("http-log").innerHTML = `<p class="muted">Journal vidé.</p>`;
});

// ── SUITE DE TESTS AUTOMATIQUES BOUT-EN-BOUT ──────────────────────────────────
document.getElementById("btn-run-suite").addEventListener("click", async () => {
  const container = document.getElementById("suite-results");
  const summary = document.getElementById("suite-summary");
  container.innerHTML = "";
  summary.textContent = "Exécution des tests en cours...";

  const vehiculeTestId = 9999;
  let createdInterventionId = null;
  const results = [];

  async function runStep(title, category, fn) {
    try {
      const detail = await fn();
      results.push({ title, category, pass: true, detail });
    } catch (err) {
      results.push({ title, category, pass: false, detail: err.message });
    }
  }

  await runStep("1. Santé API (Actuator)", "API", async () => {
    const r = await apiCall("GET", "/actuator/health");
    if (!r.ok || r.data?.status !== "UP") throw new Error(`HTTP ${r.status}`);
    return `Status UP (${r.duration} ms)`;
  });

  await runStep("2. Création intervention + pièces", "Métier simple", async () => {
    const r = await apiCall("POST", "/api/maintenance/interventions", {
      vehiculeId: vehiculeTestId,
      type: "VIDANGE",
      statut: "PLANIFIEE",
      kilometrage: 50000,
      garageNom: "Garage Test Soutenance",
      pieces: [{ reference: "TEST-01", designation: "Filtre test", quantite: 2, prixUnitaire: 25 }]
    });
    if (r.status !== 201) throw new Error(`Attendu 201, reçu ${r.status}`);
    createdInterventionId = r.data.id;
    return `ID #${createdInterventionId} créé, coût calculé = ${r.data.coutTotal} DT`;
  });

  await runStep("3. Anti-doublon immobilisation (409)", "Métier avancé", async () => {
    const r = await apiCall("POST", "/api/maintenance/immobilisations", {
      vehiculeId: vehiculeTestId,
      motif: "Test conflit"
    });
    if (r.status !== 409) throw new Error(`Attendu 409 Conflict, reçu ${r.status}`);
    return `Règle métier validée (HTTP 409 Conflict)`;
  });

  await runStep("4. Dashboard & TCO & Garages", "Métier avancé", async () => {
    const [d, t, g] = await Promise.all([
      apiCall("GET", "/api/maintenance/interventions/dashboard"),
      apiCall("GET", `/api/maintenance/interventions/tco/${vehiculeTestId}`),
      apiCall("GET", "/api/maintenance/interventions/garages-proches")
    ]);
    if (!d.ok || !t.ok || !g.ok) throw new Error("Un des endpoints avancés a échoué");
    return `Dashboard, TCO (${t.data?.coutTotal ?? "OK"} DT) et Garages OK`;
  });

  await runStep("5. Recherche multi-critères paginée", "Métier avancé", async () => {
    const r = await apiCall("GET", `/api/maintenance/interventions/recherche?vehiculeId=${vehiculeTestId}&page=0&size=5`);
    if (!r.ok) throw new Error(`HTTP ${r.status}`);
    return `${r.data?.totalElements ?? 0} résultat(s) trouvé(s)`;
  });

  await runStep("6. Clôture TERMINEE + levée auto", "Métier avancé", async () => {
    if (!createdInterventionId) throw new Error("Pas d'intervention créée");
    const r = await apiCall("PATCH", `/api/maintenance/interventions/${createdInterventionId}`, { statut: "TERMINEE" });
    if (!r.ok) throw new Error(`HTTP ${r.status}`);
    return `Statut passé à TERMINEE`;
  });

  await runStep("7. Nettoyage (DELETE test)", "Métier simple", async () => {
    if (!createdInterventionId) throw new Error("Pas d'intervention à supprimer");
    const r = await apiCall("DELETE", `/api/maintenance/interventions/${createdInterventionId}`);
    if (r.status !== 204) throw new Error(`Attendu 204, reçu ${r.status}`);
    return `Intervention de test supprimée (HTTP 204)`;
  });

  const passed = results.filter((x) => x.pass).length;
  summary.textContent = `${passed}/${results.length} tests réussis`;
  container.innerHTML = results
    .map(
      (r) => `
      <div class="suite-item ${r.pass ? "pass" : "fail"}">
        <div class="suite-title">
          <span>${escapeHtml(r.title)}</span>
          <span>${r.pass ? "✅ OK" : "❌ ÉCHEC"}</span>
        </div>
        <span class="muted">${escapeHtml(r.category)} — ${escapeHtml(r.detail)}</span>
      </div>
    `
    )
    .join("");

  await Promise.all([loadInterventions(), loadImmobs()]);
});

// Initialisation au chargement
checkHealth();
loadInterventions();
loadImmobs();
