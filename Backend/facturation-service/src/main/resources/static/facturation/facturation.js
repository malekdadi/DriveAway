const el = id => document.getElementById(id);
const invoice = el('invoice');
const cash = el('cash');
const deposit = el('deposit');
const editor = el('invoice-dialog');
const deposits = el('deposit-dialog');
const api = location.pathname.startsWith('/facturation-service/') ? '/facturation-service/api' : '/api';
const amount = new Intl.NumberFormat('fr-TN', { minimumFractionDigits: 2, maximumFractionDigits: 2 });
const money = value => amount.format(value) + ' DT';
const mailLabels = {
  EN_ATTENTE: ['En attente du règlement', 'Le PDF sera envoyé après le règlement intégral.'],
  A_ENVOYER: ['En file d’envoi', 'Le statut sera actualisé automatiquement.'],
  ENVOYE: ['Envoyé', 'Le PDF a été transmis au serveur SMTP.'],
  ECHEC: ['Échec d’envoi', 'Vérifiez la configuration SMTP. Le PDF reste téléchargeable.']
};
let current;
let editing;
let busy = false;
let catalogue = [];
let konnect = false;
let mailConfigured;
let preparedDeposit;
let cautionLookup = 0;
const path = id => '/factures/' + id;

async function request(url, method = 'GET', payload) {
  const options = { method, signal: AbortSignal.timeout(20000) };
  if (payload !== undefined) {
    options.headers = { 'Content-Type': 'application/json' };
    options.body = JSON.stringify(payload);
  }
  const response = await fetch(api + url, options);
  const body = response.headers.get('Content-Type')?.includes('json') ? await response.json() : undefined;
  if (!response.ok) throw new Error(body?.message || body?.error || 'Erreur HTTP ' + response.status);
  return body;
}

function notice(node, message, error = false) {
  node.textContent = message;
  node.hidden = !message;
  node.toggleAttribute('data-error', error);
}

async function run(action, success, dialog) {
  if (busy) return;
  busy = true;
  const target = dialog?.querySelector('[data-dialog-message]') || el('message');
  document.body.setAttribute('aria-busy', 'true');
  notice(target, 'Traitement en cours…');
  try {
    await action();
    if (success !== undefined || target.textContent === 'Traitement en cours…') notice(target, success || '');
  } catch (error) {
    notice(target, error.message, true);
  } finally {
    document.body.removeAttribute('aria-busy');
    busy = false;
  }
}

function renderMail(value) {
  const [status, hint] = mailLabels[value.emailStatut] || [value.emailStatut || 'Indisponible', ''];
  el('mail-status').textContent = status;
  el('mail-hint').textContent = mailConfigured === false && ['EN_ATTENTE', 'A_ENVOYER'].includes(value.emailStatut)
    ? 'Adresse d’expédition SMTP à configurer.' : hint;
}

function renderInvoice(value) {
  if (current?.id !== value?.id) el('payment-link').hidden = true;
  current = value;
  el('invoice-empty').hidden = Boolean(value);
  el('invoice-detail').hidden = !value;
  document.querySelectorAll('#invoice-rows tr[data-id]').forEach(row => {
    const selected = Number(row.dataset.id) === current?.id;
    row.classList.toggle('selected', selected);
    row.querySelector('button').setAttribute('aria-pressed', String(selected));
  });
  if (!value) return;
  el('invoice-number').textContent = value.numero;
  el('invoice-customer').textContent = value.email;
  el('invoice-vehicle').textContent = [value.modele, value.depart && value.retour
    ? value.depart + ' → ' + value.retour : value.jours + ' jour(s)'].filter(Boolean).join(' · ');
  const summary = [['Total', money(value.total)], ['Caution', money(value.caution)], ['Solde', money(value.solde)]];
  el('invoice-summary').replaceChildren(...summary.map(([label, text]) => {
    const row = document.createElement('div');
    const term = document.createElement('dt');
    const data = document.createElement('dd');
    term.textContent = label;
    data.textContent = text;
    row.append(term, data);
    return row;
  }));
  renderMail(value);
  el('pdf').href = api + path(value.id) + '/pdf';
  el('edit').hidden = value.operations !== 0;
  el('edit').disabled = !catalogue.some(vehicle => vehicle.prix !== null);
  el('remove').hidden = value.operations !== 0;
  el('payment').hidden = value.solde <= 0;
  el('checkout').disabled = !konnect;
  el('verify').disabled = !konnect;
  el('availability').textContent = konnect ? '' : 'Konnect indisponible ou à configurer.';
}

function newReference() {
  const bytes = crypto.getRandomValues(new Uint8Array(16));
  bytes[6] = (bytes[6] & 15) | 64;
  bytes[8] = (bytes[8] & 63) | 128;
  const hex = Array.from(bytes, byte => byte.toString(16).padStart(2, '0')).join('');
  cash.elements.reference.value = hex.replace(/^(........)(....)(....)(....)(............)$/, '$1-$2-$3-$4-$5');
}

function selectInvoice(value) {
  renderInvoice(value);
  cash.elements.montant.value = value.solde || '';
  newReference();
  el('detail-title').focus();
  el('invoice-panel').scrollIntoView({ block: 'nearest' });
}

function tableMessage(body, columns, message) {
  body.replaceChildren();
  const cell = body.insertRow().insertCell();
  cell.colSpan = columns;
  cell.textContent = message;
}

async function loadStats() {
  const stats = await request('/factures/stats');
  el('metric-count').textContent = stats.factures;
  el('metric-paid').textContent = stats.reglees;
  el('metric-total').textContent = money(stats.total);
  el('metric-balance').textContent = money(stats.solde);
}

async function loadInvoices() {
  const values = await request('/factures?q=' + encodeURIComponent(el('search').value.trim()));
  const body = el('invoice-rows');
  el('list-count').textContent = values.length + (values.length === 1 ? ' facture' : ' factures');
  if (!values.length) {
    tableMessage(body, 4, 'Aucune facture trouvée.');
    return;
  }
  body.replaceChildren(...values.map(value => {
    const row = document.createElement('tr');
    row.dataset.id = value.id;
    const selected = current?.id === value.id;
    row.classList.toggle('selected', selected);
    const button = document.createElement('button');
    button.className = 'invoice-link';
    button.textContent = value.numero;
    button.setAttribute('aria-pressed', String(selected));
    button.onclick = () => run(async () => selectInvoice(await request(path(value.id))));
    const caption = document.createElement('span');
    caption.className = 'cell-detail';
    caption.textContent = [value.modele, value.email].filter(Boolean).join(' · ');
    caption.title = caption.textContent;
    row.insertCell().append(button, caption);
    row.insertCell().textContent = money(value.total);
    row.insertCell().textContent = money(value.solde);
    const badge = document.createElement('span');
    badge.className = value.solde > 0 ? 'badge' : 'badge paid';
    badge.textContent = value.solde > 0 ? 'À encaisser' : 'Réglée';
    row.insertCell().append(badge);
    return row;
  }));
}

async function refreshOverview() {
  const results = await Promise.allSettled([loadStats(), loadInvoices()]);
  const failed = results.find(result => result.status === 'rejected');
  el('connection').toggleAttribute('data-online', !failed);
  el('connection').toggleAttribute('data-error', Boolean(failed));
  el('connection').textContent = failed ? 'Service indisponible' : 'Service connecté';
  if (failed) throw failed.reason;
}

async function afterChange() {
  try {
    await refreshOverview();
    return '';
  } catch {
    return ' L’actualisation du tableau a échoué.';
  }
}

async function loadCatalogue() {
  try {
    catalogue = await request('/factures/vehicules');
    const priced = catalogue.filter(vehicle => vehicle.prix !== null);
    const option = vehicle => new Option(
      [vehicle.modele, vehicle.immatriculation, vehicle.prix === null ? 'Sans tarif' : money(vehicle.prix) + '/jour']
        .filter(Boolean).join(' · '), vehicle.id);
    invoice.elements.vehicule.replaceChildren(new Option('Choisir un véhicule', ''), ...priced.map(option));
    deposit.elements.vehicule.replaceChildren(new Option('Choisir un véhicule', ''), ...catalogue.map(option));
    el('create-deposit').disabled = deposit.elements.vehicule.disabled = catalogue.length === 0;
    el('new-invoice').disabled = priced.length === 0;
    el('catalogue-message').textContent = 'Aucun véhicule avec un tarif journalier disponible.';
    el('catalogue-status').hidden = priced.length > 0;
    if (current) renderInvoice(current);
  } catch (error) {
    el('catalogue-message').textContent = 'Catalogue indisponible · ' + error.message;
    el('catalogue-status').hidden = false;
  }
}

function openEditor(value, advance) {
  editing = value;
  invoice.reset();
  notice(editor.querySelector('[data-dialog-message]'), '');
  el('editor-title').textContent = value ? 'Modifier la facture' : 'Nouvelle facture';
  el('save-invoice').textContent = value ? 'Enregistrer les modifications' : 'Créer la facture';
  if (value) {
    invoice.elements.email.value = value.email;
    const matches = catalogue.filter(vehicle => vehicle.prix !== null && vehicle.modele === value.modele);
    invoice.elements.vehicule.value = matches.length === 1 ? matches[0].id : '';
    invoice.elements.depart.value = value.depart || '';
    invoice.elements.retour.value = value.retour || '';
    invoice.elements.jours.value = value.jours;
  }
  if (advance) {
    invoice.elements.vehicule.value = advance.vehicule;
  }
  editor.showModal();
  syncDates();
  loadMatchingCautions(advance?.id);
}

async function loadMatchingCautions(preferredId) {
  const lookup = ++cautionLookup;
  const select = invoice.elements.cautionId;
  const hint = el('caution-hint');
  const vehicle = catalogue.find(item => item.id === invoice.elements.vehicule.value);
  select.replaceChildren(new Option('Sans caution', ''));
  select.disabled = true;
  if (!vehicle) {
    hint.textContent = 'Choisissez le véhicule.';
    el('save-invoice').disabled = false;
    return;
  }
  hint.textContent = 'Recherche des cautions disponibles…';
  el('save-invoice').disabled = true;
  try {
    const advances = await request('/cautions');
    if (lookup !== cautionLookup || !editor.open) return;
    const matches = advances.filter(item => item.factureId === null && item.modele === vehicle.modele);
    select.append(...matches.map(item => new Option('N° ' + item.id + ' · ' + money(item.montant), item.id)));
    const preferred = matches.find(item => item.id === preferredId);
    if (preferred || (!editing && matches.length === 1)) select.value = (preferred || matches[0]).id;
    select.disabled = matches.length === 0;
    hint.textContent = select.value ? 'Caution sélectionnée pour ce modèle.'
      : matches.length ? 'Sélectionnez la caution du client.' : 'Aucune caution disponible pour ce modèle.';
  } catch {
    if (lookup === cautionLookup && editor.open) hint.textContent = 'Cautions indisponibles. Resélectionnez le véhicule pour réessayer.';
  } finally {
    if (lookup === cautionLookup) el('save-invoice').disabled = false;
  }
}

function syncDates() {
  const hasDates = Boolean(invoice.elements.depart.value || invoice.elements.retour.value);
  invoice.elements.depart.required = hasDates;
  invoice.elements.retour.required = hasDates;
  invoice.elements.retour.min = invoice.elements.depart.value;
  invoice.elements.jours.disabled = hasDates;
  invoice.elements.jours.required = !hasDates;
}

for (const field of [invoice.elements.depart, invoice.elements.retour]) field.oninput = syncDates;
document.querySelectorAll('[data-close]').forEach(button => {
  button.onclick = () => { if (!busy) button.closest('dialog').close(); };
});
for (const dialog of [editor, deposits]) dialog.oncancel = event => { if (busy) event.preventDefault(); };
el('new-invoice').onclick = () => openEditor();
el('edit').onclick = () => openEditor(current);
invoice.elements.vehicule.onchange = () => loadMatchingCautions();

invoice.onsubmit = event => {
  event.preventDefault();
  if (el('save-invoice').disabled) return;
  run(async () => {
    const values = Object.fromEntries(new FormData(invoice));
    const payload = { email: values.email, vehicule: values.vehicule };
    if (values.depart) Object.assign(payload, { depart: values.depart, retour: values.retour });
    else payload.jours = Number(values.jours);
    if (values.cautionId) payload.cautionId = Number(values.cautionId);
    const result = await request(editing ? path(editing.id) : '/factures', editing ? 'PUT' : 'POST', payload);
    editor.close();
    selectInvoice(result);
    const warning = await afterChange();
    notice(el('message'), (editing ? 'Facture modifiée.' : 'Facture créée.') + warning);
  }, undefined, editor);
};

async function loadDeposits() {
  const values = await request('/cautions');
  const body = el('deposit-rows');
  if (!values.length) {
    tableMessage(body, 4, 'Aucune caution enregistrée.');
    return;
  }
  body.replaceChildren(...values.map(value => {
    const row = document.createElement('tr');
    for (const text of [value.id, value.modele, money(value.montant), value.factureId ?? 'Disponible']) {
      row.insertCell().textContent = text;
    }
    return row;
  }));
}

el('deposits').onclick = () => {
  if (busy) return;
  deposits.showModal();
  run(loadDeposits, '', deposits);
};
deposit.onsubmit = event => {
  event.preventDefault();
  run(async () => {
    const { vehicule, montant } = Object.fromEntries(new FormData(deposit));
    const result = await request('/cautions', 'POST', { vehicule, montant: Number(montant) });
    preparedDeposit = { id: result.id, vehicule };
    el('use-deposit').hidden = !catalogue.some(vehicle => vehicle.id === vehicule && vehicle.prix !== null);
    try {
      await loadDeposits();
      notice(deposits.querySelector('[data-dialog-message]'), 'Caution n° ' + result.id + ' enregistrée.');
    } catch {
      notice(deposits.querySelector('[data-dialog-message]'), 'Caution enregistrée. La liste n’a pas pu être actualisée.');
    }
  }, undefined, deposits);
};
el('use-deposit').onclick = () => {
  if (busy) return;
  deposits.close();
  openEditor(null, preparedDeposit);
};

cash.onsubmit = event => {
  event.preventDefault();
  const values = Object.fromEntries(new FormData(cash));
  run(async () => {
    const result = await request(path(current.id) + '/paiements/especes', 'POST', {
      montant: Number(values.montant), reference: values.reference
    });
    renderInvoice(result);
    cash.elements.montant.value = result.solde || '';
    newReference();
    notice(el('message'), 'Paiement enregistré.' + await afterChange());
  });
};
el('reference').onclick = newReference;
el('refresh').onclick = () => run(async () => renderInvoice(await request(path(current.id))), 'Facture actualisée.');
el('remove').onclick = () => {
  if (busy || !confirm('Supprimer la facture ' + current.numero + ' ?')) return;
  run(async () => {
    await request(path(current.id), 'DELETE');
    renderInvoice(null);
    notice(el('message'), 'Facture supprimée.' + await afterChange());
  });
};
el('checkout').onclick = () => run(async () => {
  const result = await request(path(current.id) + '/checkout', 'POST');
  const link = el('payment-link');
  link.hidden = !result.url;
  if (result.url) {
    link.href = result.url;
    notice(el('message'), 'Lien Konnect disponible.');
    return;
  }
  renderInvoice(await request(path(current.id)));
  notice(el('message'), 'Paiement Konnect confirmé.' + await afterChange());
});
el('verify').onclick = () => run(async () => {
  const result = await request(path(current.id) + '/paiements/verifier', 'POST');
  renderInvoice(result);
  cash.elements.montant.value = result.solde || '';
  notice(el('message'), 'Paiement Konnect vérifié.' + await afterChange());
});

el('search-form').onsubmit = event => { event.preventDefault(); run(loadInvoices); };
el('stats').onclick = () => run(refreshOverview);
el('reload-catalogue').onclick = loadCatalogue;
setInterval(async () => {
  if (!current || current.emailStatut !== 'A_ENVOYER' || mailConfigured === false || busy || document.hidden) return;
  const id = current.id;
  try {
    const value = await request(path(id));
    if (current?.id === id && !busy) renderInvoice(value);
  } catch {
    // The manual refresh button remains available.
  }
}, 3000);

loadCatalogue();
request('/paiements/disponibilite').then(value => {
  konnect = value.konnectConfigured;
  mailConfigured = value.mailConfigured;
  if (current) renderInvoice(current);
}).catch(() => {});
run(async () => {
  try {
    await refreshOverview();
  } catch (error) {
    tableMessage(el('invoice-rows'), 4, 'Impossible de charger les factures.');
    throw error;
  }
});
