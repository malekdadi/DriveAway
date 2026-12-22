import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { FacturationModule, konnectLink } from './facturation-module';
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
      .expectOne((r) => r.url === '/api/factures' && r.params.get('q') === (admin ? '' : email))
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
    http.expectOne('/api/paiements/disponibilite').flush({ konnectConfigured: true });
    if (admin)
      http
        .expectOne('/api/factures/stats')
        .flush({ factures: 2, reglees: 0, solde: 580, total: 580 });
    fixture.detectChanges();
    return fixture.componentInstance;
  }
  it('filters by exact email, keeps remote IDs and sends dates without a client price', () => {
    const c = load();
    expect(c.vehicles()).toHaveLength(7);
    expect(c.visible).toEqual([row]);
    c.draft = { email, vehicule: 'vehicule-1', depart: '2027-01-01', retour: '2027-01-03' };
    expect(c.available).toEqual([]);
    expect(c.total).toBe(290);
    c.save();
    const req = http.expectOne('/api/factures');
    expect(req.request.method).toBe('POST');
    expect(req.request.body).toEqual(c.draft);
    req.flush({}, { status: 409, statusText: 'Conflict' });
    expect(c.error()).toBeTruthy();
  });
  it('rejects invalid periods, overpayments and duplicate clicks, reuses a cash UUID on retry', () => {
    const c = load();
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
  it('loads admin indicators and prevents changes after an operation', () => {
    const c = load(true);
    expect(c.stats()?.solde).toBe(580);
    c.remove({ ...row, operations: 1 });
    c.draft = { email, vehicule: 'vehicule-1', depart: '2027-01-01', retour: '2027-01-03' };
    expect(c.available).toHaveLength(1);
  });
  it('requests a PDF blob and limits redirects to Konnect', () => {
    TestBed.inject(FacturationApiService).pdf(4).subscribe();
    const req = http.expectOne('/api/factures/4/pdf');
    expect(req.request.responseType).toBe('blob');
    req.flush(new Blob(['%PDF'], { type: 'application/pdf' }));
    expect(konnectLink('https://pay.konnect.network/pay')).toBe(true);
    expect(konnectLink('https://konnect.network.invalid')).toBe(false);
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
