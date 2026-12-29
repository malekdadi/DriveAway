import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { vi } from 'vitest';
import { FacturationModule, stripeLink } from './facturation-module';
import { FacturationApiService } from './facturation-api.service';
import type { Invoice } from './facturation.models';

describe('Facturation', () => {
  let http: HttpTestingController;
  const email = 'client@example.test';
  const row: Invoice = {
    id: 4,
    email,
    numero: 'DA-TEST',
    modele: 'Renault Clio',
    date: '2026-12-20',
    jours: 2,
    prix: 145,
    total: 290,
    solde: 290,
    operations: 0,
    caution: 0,
    cautionId: null,
    emailStatut: 'NON_ENVOYE',
    depart: '2027-01-01',
    retour: '2027-01-03',
  };
  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    http = TestBed.inject(HttpTestingController);
  });
  afterEach(() => http.verify());
  function load(admin = false) {
    const fixture = TestBed.createComponent(FacturationModule);
    fixture.componentRef.setInput('email', email);
    fixture.componentRef.setInput('admin', admin);
    fixture.detectChanges();
    http
      .expectOne((r) => r.url === '/api/factures' && r.params.get('mine') === String(!admin))
      .flush([row, { ...row, id: 5, email: 'other@example.test' }]);
    http.expectOne('/api/factures/vehicules').flush(
      Array.from({ length: 7 }, (_, i) => ({
        id: 'vehicule-' + (i + 1),
        modele: row.modele,
        prix: 145,
      })),
    );
    if (admin)
      http
        .expectOne('/api/cautions')
        .flush([{ id: 5, modele: row.modele, montant: 50, factureId: null }]);
    http.expectOne('/api/paiements/disponibilite').flush({ stripeConfigured: true });
    if (admin)
      http
        .expectOne('/api/factures/stats')
        .flush({ factures: 2, reglees: 0, solde: 580, total: 580 });
    fixture.detectChanges();
    return fixture.componentInstance;
  }
  it('recovers all three reads when the gateway loses billing during startup', () => {
    vi.useFakeTimers();
    try {
      const fixture = TestBed.createComponent(FacturationModule);
      fixture.componentRef.setInput('email', email);
      fixture.detectChanges();
      const c = fixture.componentInstance;
      const first = http.match({ method: 'GET' });
      expect(first).toHaveLength(3);
      first.forEach(req => req.flush({}, { status: 500, statusText: 'Server Error' }));
      expect(c.reconnecting()).toBe(true);
      expect(c.warnings()).toEqual([]);
      vi.advanceTimersByTime(1000);
      http.expectOne(req => req.url === '/api/factures').flush([row]);
      http.expectOne('/api/factures/vehicules').flush([{id: 'clio'}]);
      http.expectOne('/api/paiements/disponibilite').flush({ stripeConfigured: true });
      expect(c.visible).toEqual([row]);
      expect(c.vehicles()).toHaveLength(1);
      expect(c.stripe()).toBe(true);
      expect(c.reconnecting()).toBe(false);
      expect(c.error()).toBe('');
    } finally {
      vi.useRealTimers();
    }
  });

  it('reports a single session error instead of retrying unauthorized requests', () => {
    const fixture = TestBed.createComponent(FacturationModule);
    fixture.componentRef.setInput('email', email);
    fixture.detectChanges();
    const c = fixture.componentInstance;
    const cars = http.expectOne('/api/factures/vehicules');
    http.expectOne('/api/paiements/disponibilite').flush({}, {status: 401, statusText: 'Unauthorized'});
    http.expectOne(req => req.url === '/api/factures').flush({}, {status: 401, statusText: 'Unauthorized'});
    expect(c.warnings()).toEqual([]);
    expect(cars.cancelled).toBe(true);
    expect(c.error()).toContain('Reconnectez-vous');
    expect(c.reconnecting()).toBe(false);
    expect(c.loading()).toBe(false);
  });

  it('keeps invoices addressed to another recipient and submits the edited email', () => {
    const c = load();
    expect(c.vehicles()).toHaveLength(7);
    expect(c.visible.map(r => r.email)).toEqual([email, 'other@example.test']);
    c.draft = { email: 'recipient@example.test', vehicule: 'vehicule-1', depart: '2027-01-01', retour: '2027-01-03' };
    expect(c.available).toEqual([]);
    expect(c.total).toBe(290);
    c.save();
    const req = http.expectOne('/api/factures?mine=true');
    expect(req.request.method).toBe('POST');
    expect(req.request.body).toEqual(c.draft);
    req.flush({}, { status: 409, statusText: 'Conflict' });
    expect(c.error()).toBeTruthy();
  });
  it('rejects invalid periods, overpayments and duplicate clicks, reuses a cash UUID on retry', () => {
    const c = load(true);
    c.draft = { email, vehicule: 'vehicule-1', depart: '2027-01-02', retour: '2027-01-01' };
    c.save();
    c.amount = 300;
    c.cash(row);
    c.amount = 25;
    c.cash(row);
    c.cash(row);
    const req = http.expectOne('/api/factures/4/paiements/especes');
    expect(req.request.body.reference).toMatch(/^[a-f0-9-]{36}$/);
    req.error(new ProgressEvent('error'));
    c.cash(row);
    const retry = http.expectOne(req.request.url);
    expect(retry.request.body).toEqual(req.request.body);
    retry.flush({}, { status: 409, statusText: 'Conflict' });
  });
  it('keeps cash collection in the backoffice',()=>{const c=load();c.amount=25;c.cash(row);http.expectNone('/api/factures/4/paiements/especes');});
  it('loads admin indicators and prevents changes after an operation', () => {
    const c = load(true);
    expect(c.stats()?.solde).toBe(580);
    c.remove({ ...row, operations: 1 });
    c.draft = { email, vehicule: 'vehicule-1', depart: '2027-01-01', retour: '2027-01-03' };
    expect(c.available).toHaveLength(1);
  });
  it('requests a PDF blob and limits redirects to Stripe Checkout', () => {
    TestBed.inject(FacturationApiService).pdf(4).subscribe();
    const req = http.expectOne('/api/factures/4/pdf');
    expect(req.request.responseType).toBe('blob');
    req.flush(new Blob(['%PDF'], { type: 'application/pdf' }));
    expect(stripeLink('https://checkout.stripe.com/c/pay/cs_test_123')).toBe(true);
    expect(stripeLink('https://checkout.stripe.com.invalid')).toBe(false);
  });

  it('blocks redirects to other hosts and does not send the balance to Checkout', () => {
    expect(stripeLink('http://checkout.stripe.com')).toBe(false);
    expect(stripeLink('https://checkout.stripe.com@example.test')).toBe(false);
    const c = load();
    expect(c.preview(105, 3.5)).toBe(30);
    expect(c.preview(1965, 3.5)).toBe(561.42);
    c.checkout(row);
    c.checkout(row);
    const req = http.expectOne('/api/factures/4/checkout');
    expect(req.request.body).toEqual({});
    expect(c.processing()).toBeTruthy();
    req.flush({ url: 'https://example.test/fake' });
    expect(c.error()).toContain('invalide');
    expect(c.busy()).toBe(false);
  });

  it('does not report payment from the success redirect alone', () => {
    history.replaceState(null, '', '/facturation?stripe=success');
    const c = load();
    expect(c.notice()).toContain('Vérifier mon paiement');
    expect(c.notice()).not.toContain('confirmé');
  });

  it('distinguishes an unavailable sender, queued PDF, successful send and failed send', () => {
    const c = load();
    c.mailConfigured.set(false);
    expect(c.mailStatus(row)).toContain('non configuré');
    c.mailConfigured.set(true);
    expect(c.mailStatus(row)).toContain(email);
    const paid = { ...row, solde: 0 };
    expect(c.mailStatus({ ...paid, emailStatut: 'A_ENVOYER_STRIPE' })).toContain('en attente');
    expect(c.mailStatus({ ...paid, emailStatut: 'ENVOYE' })).toContain('envoyée à ' + email);
    expect(c.mailStatus({ ...paid, emailStatut: 'ECHEC' })).toContain('Échec');
    const two = { ...paid, email: 'other@example.test', copieCompte: true };
    expect(c.mailStatus({ ...two, emailStatut: 'ENVOYE' })).toContain('other@example.test et à votre adresse de compte');
    expect(c.mailStatus({ ...two, emailStatut: 'ECHEC_CLIENT' })).toContain('Échec de l’envoi à other@example.test');
    expect(c.mailStatus({ ...two, emailStatut: 'ECHEC_COPIE' })).toContain('PDF envoyé à other@example.test');
  });

  it('sends a numeric deposit ID on eligible admin edits and does not submit an excessive advance', () => {
    const c = load(true);
    c.selected.set(row);
    c.dates = false;
    c.draft = { email, vehicule: 'vehicule-1', jours: 2, cautionId: 5 };
    c.save();
    const edit = http.expectOne('/api/factures/4');
    expect(edit.request.method).toBe('PUT');
    expect(edit.request.body).toEqual(c.draft);
    edit.flush({}, { status: 409, statusText: 'Conflict' });
    c.advances.set([
      { id: 5, modele: row.modele, date: '2027-01-01', montant: 300, factureId: null },
    ]);
    c.save();
    expect(c.error()).toContain('ne dépasse pas');
  });
  it('preserves the API methods for deposit, retrieval, checkout, reconciliation and delete', () => {
    const api = TestBed.inject(FacturationApiService);
    api.deposit('vehicule-1', 50).subscribe();
    const deposit = http.expectOne({ method: 'POST', url: '/api/cautions' });
    expect(deposit.request.body).toEqual({ vehicule: 'vehicule-1', montant: 50 });
    deposit.flush({ id: 1 }, { status: 201, statusText: 'Created' });
    api.invoice(4).subscribe();
    http.expectOne({ method: 'GET', url: '/api/factures/4' }).flush(row);
    api.checkout(4).subscribe();
    http.expectOne({ method: 'POST', url: '/api/factures/4/checkout' }).flush({ url: null });
    api.verify(4).subscribe();
    http.expectOne({ method: 'POST', url: '/api/factures/4/paiements/verifier' }).flush(row);
    api.delete(4).subscribe();
    http
      .expectOne({ method: 'DELETE', url: '/api/factures/4' })
      .flush(null, { status: 204, statusText: 'No Content' });
  });
});
