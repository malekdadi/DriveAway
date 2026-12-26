import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import type { Advance, FactureInput, Invoice, Stats, Vehicle } from './facturation.models';

@Injectable({ providedIn: 'root' })
export class FacturationApiService {
  private readonly http = inject(HttpClient);
  private readonly base = '/api/factures';

  vehicles() {
    return this.http.get<Vehicle[]>(this.base + '/vehicules');
  }
  invoices(q = '', mine = false) {
    return this.http.get<Invoice[]>(this.base, { params: { q, mine } });
  }
  invoice(id: number) {
    return this.http.get<Invoice>(this.base + '/' + id);
  }
  create(body: FactureInput, mine = false) {
    return this.http.post<Invoice>(this.base, body, { params: { mine } });
  }
  update(id: number, body: FactureInput) {
    return this.http.put<Invoice>(this.base + '/' + id, body);
  }
  delete(id: number) {
    return this.http.delete<void>(this.base + '/' + id);
  }
  stats() {
    return this.http.get<Stats>(this.base + '/stats');
  }
  pdf(id: number) {
    return this.http.get(this.base + '/' + id + '/pdf', { responseType: 'blob' });
  }
  availability() {
    return this.http.get<{ stripeConfigured: boolean; webhookConfigured: boolean; mailConfigured: boolean;
      testCurrency: string; dinarsPerUnit: number;
    }>(
      '/api/paiements/disponibilite',
    );
  }
  checkout(id: number) {
    return this.http.post<{ url: string | null; sessionId: string }>(this.base + '/' + id + '/checkout', {});
  }
  verify(id: number, sessionId?: string, cancel = false) {
    const action = cancel ? 'annuler' : 'verifier';
    return this.http.post<{ facture: Invoice; etat: 'NONE' | 'OPEN' | 'EXPIRED' | 'PAID' }>(
      this.base + '/' + id + '/paiements/' + action,
      {},
      { params: sessionId ? { sessionId } : {} },
    );
  }
  cash(id: number, montant: number, reference: string) {
    return this.http.post<Invoice>(this.base + '/' + id + '/paiements/especes', {
      montant,
      reference,
    });
  }
  advances() {
    return this.http.get<Advance[]>('/api/cautions');
  }
  deposit(vehicule: string, montant: number) {
    return this.http.post<Advance>('/api/cautions', { vehicule, montant });
  }
}
