import {userMessage} from '../user-message';
import { DatePipe, DecimalPipe } from '@angular/common';
import { Component, DestroyRef, ElementRef, inject, input, signal, viewChild } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { DriveForms } from '../validation';
import { Observable, catchError, finalize, forkJoin, of, retry, Subscription, throwError, timer } from 'rxjs';
import { FacturationApiService } from './facturation-api.service';
import type { Advance, FactureInput, Invoice, Stats, Vehicle } from './facturation.models';

const checkoutStorage = 'driveaway.stripe.checkout';

export function stripeLink(value: string): boolean {
  try {
    const url = new URL(value);
    return url.origin === 'https://checkout.stripe.com' && !url.username && !url.password;
  } catch {
    return false;
  }
}

@Component({
  selector: 'app-facturation-module',
  imports: [DriveForms, DatePipe, DecimalPipe],
  templateUrl: './facturation-module.html',
  styleUrl: './facturation-module.css',
})
export class FacturationModule {
  readonly admin = input(false);
  readonly email = input('');
  private readonly api = inject(FacturationApiService);
  private readonly destroy = inject(DestroyRef);
  readonly dialog = viewChild.required<ElementRef<HTMLDialogElement>>('dialog');
  readonly rows = signal<Invoice[]>([]);
  readonly vehicles = signal<Vehicle[]>([]);
  readonly advances = signal<Advance[]>([]);
  readonly stats = signal<Stats | null>(null);
  readonly demo = signal<{ currency: string; rate: number } | null>(null);
  readonly stripe = signal<boolean | null>(null);
  readonly mailConfigured = signal<boolean | null>(null);
  readonly processing = signal('');
  readonly busy = signal(false);
  readonly loading = signal(false);
  readonly reconnecting = signal(false);
  readonly loadFailed = signal(false);
  readonly error = signal('');
  readonly notice = signal('');
  readonly warnings = signal<string[]>([]);
  readonly selected = signal<Invoice | null>(null);
  private searchRequest?: Subscription;
  private readonly cashAttempts = new Map<number, { amount: number; reference: string }>();
  query = '';
  mode: 'invoice' | 'deposit' | 'pay' | 'detail' = 'invoice';
  draft: FactureInput = { email: '', vehicule: '' };
  dates = true;
  amount: number | null = null;
  pendingReservation: {
    reservationId?: number;
    vehiculeId?: string;
    depart?: string;
    retour?: string;
    montant?: number;
  } | null = null;

  ngOnInit() {
    const url = new URL(location.href);
    const resId = url.searchParams.get('reservationId');
    const vehId = url.searchParams.get('vehiculeId') || url.searchParams.get('vehicule');
    const dep = url.searchParams.get('depart') || undefined;
    const ret = url.searchParams.get('retour') || undefined;
    const montantParam = url.searchParams.get('montant');
    if (resId || vehId) {
      this.pendingReservation = {
        reservationId: resId && /^\d+$/.test(resId) ? Number(resId) : undefined,
        vehiculeId: vehId ? (vehId.startsWith('vehicule-') ? vehId : `vehicule-${vehId}`) : undefined,
        depart: dep,
        retour: ret,
        montant: montantParam && Number.isFinite(Number(montantParam)) ? Number(montantParam) : undefined,
      };
    }
    const result = url.searchParams.get('stripe');
    if (result !== 'success' && result !== 'cancel') {
      this.load();
      return;
    }
    const saved = sessionStorage.getItem(checkoutStorage);
    const [id, sessionId, context] = saved?.split(':') ?? [];
    if (context === 'admin' && !this.admin()) {
      location.replace('/backoffice?tab=facturation&stripe=' + result);
      return;
    }
    url.searchParams.delete('stripe');
    history.replaceState(history.state, '', url);
    this.load();
    if (!id || !/^\d+$/.test(id) || !sessionId?.startsWith('cs_test_')) {
      this.notice.set('Retrouvez votre facture et sélectionnez « Vérifier mon paiement ».');
      return;
    }
    this.reconcile(Number(id), sessionId, result === 'cancel');
  }
  load() {
    if (!this.admin() && !this.email()) {
      this.error.set('Une adresse e-mail liée à votre compte est nécessaire.');
      return;
    }
    this.searchRequest?.unsubscribe();
    this.loading.set(true);
    this.loadFailed.set(false);
    this.error.set('');
    this.warnings.set([]);
    // Only retry reads. A payment or invoice creation must never be replayed here.
    const read = <T>(source: Observable<T>) => source.pipe(
      retry({
        count: 16,
        delay: (failure, attempt) => {
          if (![0, 500, 502, 503, 504].includes(failure.status)) return throwError(() => failure);
          this.reconnecting.set(true);
          return timer(Math.min(1000 * attempt, 5000));
        },
      }),
    );
    const optional = <T>(source: Observable<T>, name: string, fallback: T) =>
      read(source).pipe(
        catchError(() => {
          this.warnings.update((list) => [...list, name]);
          return of(fallback);
        }),
      );
    this.searchRequest = forkJoin({
      rows: read(this.api.invoices(this.admin() ? this.query.trim() : '', !this.admin())),
      cars: optional(this.api.vehicles(), 'Catalogue indisponible.', []),
      advances: this.admin()
        ? optional(this.api.advances(), 'Cautions indisponibles.', [])
        : of(this.advances()),
      stats: this.admin()
        ? optional(this.api.stats(), 'Indicateurs indisponibles.', null)
        : of(null),
      config: optional(this.api.availability(), 'Impossible de vérifier la configuration du paiement en ligne.', null),
    })
      .pipe(
        takeUntilDestroyed(this.destroy),
        finalize(() => {
          this.loading.set(false);
          this.reconnecting.set(false);
        }),
      )
      .subscribe({
        next: (data) => {
          this.rows.set(data.rows);
          this.vehicles.set(data.cars);
          this.advances.set(data.advances);
          this.stats.set(data.stats);
          this.stripe.set(data.config?.stripeConfigured ?? null);
          this.mailConfigured.set(data.config?.mailConfigured ?? null);
          const cfg = data.config;
          this.demo.set(cfg?.stripeConfigured && cfg.testCurrency !== 'TND' && cfg.dinarsPerUnit > 0
            ? { currency: cfg.testCurrency, rate: cfg.dinarsPerUnit } : null);
          if (this.pendingReservation && this.vehicles().length) {
            const p = this.pendingReservation;
            this.pendingReservation = null;
            this.open('invoice');
            if (p.vehiculeId && this.vehicles().some((v) => v.id === p.vehiculeId)) {
              this.draft.vehicule = p.vehiculeId;
            }
            if (p.depart) this.draft.depart = p.depart;
            if (p.retour) this.draft.retour = p.retour;
            if (p.reservationId) this.draft.reservationId = p.reservationId;
            if (p.montant) this.amount = p.montant;
          }
        },
        error: (e) => {
          this.warnings.set([]);
          this.loadFailed.set(true);
          this.error.set(e.status === 401 || e.message === 'Session expirée'
            ? 'Votre session a expiré. Reconnectez-vous pour afficher vos factures.'
            : 'Impossible de charger vos factures. Réessayez dans quelques instants.');
        },
      });
  }

  get visible() {
    const term = this.query.trim().toLowerCase();
    return this.admin()
      ? this.rows()
      : this.rows().filter((r) => (r.numero + ' ' + r.modele + ' ' + r.email).toLowerCase().includes(term));
  }
  get car() {
    return this.vehicles().find((v) => v.id === this.draft.vehicule);
  }
  get days() {
    return this.dates
      ? (Date.parse(this.draft.retour || '') - Date.parse(this.draft.depart || '')) / 86400000
      : Number(this.draft.jours);
  }
  get total() {
    if (this.draft.reservationId && this.amount && this.amount > 0) {
      return this.amount;
    }
    return this.days >= 1 && this.days <= 365 ? this.days * (this.car?.prix ?? 0) : 0;
  }
  get available() {
    return this.advances().filter((a) => a.factureId == null && a.modele === this.car?.modele);
  }
  photo(row: Invoice) {
    const image = this.vehicles().find((v) => v.modele === row.modele)?.image;
    return image && /^[a-z0-9-]+$/i.test(image) ? 'media/fleet/' + image + '.jpg' : '';
  }
  open(mode: FacturationModule['mode'], row?: Invoice) {
    this.error.set('');
    this.notice.set('');
    this.mode = mode;
    this.selected.set(row ?? null);
    this.amount = row?.solde ?? null;
    this.dates = !row || !!row.depart;
    this.draft = {
      email: row?.email ?? this.email(),
      vehicule: row ? (this.vehicles().find((v) => v.modele === row.modele)?.id ?? '') : '',
      depart: row?.depart ?? '',
      retour: row?.retour ?? '',
      jours: row?.jours ?? 1,
    };
    this.dialog().nativeElement.showModal();
  }
  detail(row: Invoice) {
    this.run(this.api.invoice(row.id), (result) => this.open('detail', result));
  }
  save() {
    const row = this.selected();
    const { email, vehicule, cautionId, depart, retour, jours } = this.draft;
    if (this.mode === 'deposit') {
      if (!this.amount || this.amount <= 0) return;
      this.run(this.api.deposit(vehicule, this.amount), (a) => {
        // Advance records have no owner. Only administrators fetch the global list.
        if (!this.admin()) this.advances.update((items) => [a, ...items]);
        this.done('Caution n° ' + a.id + ' enregistrée. Vous pouvez la rattacher à une facture.');
      });
      return;
    }
    if (!this.total || (row && (!this.admin() || row.operations > 0))) return;
    const body: FactureInput = {
      email: email.trim(),
      vehicule,
      ...(this.dates ? { depart, retour } : { jours }),
      ...(this.draft.reservationId ? { reservationId: this.draft.reservationId } : {}),
    };
    if (cautionId) {
      if (!this.available.some((a) => a.id === cautionId && a.montant <= this.total)) {
        this.error.set('Choisissez une caution disponible qui ne dépasse pas le total.');
        return;
      }
      body.cautionId = cautionId;
    }
    this.run(row ? this.api.update(row.id, body) : this.api.create(body, !this.admin()), (r) => {
      if (cautionId) this.advances.update((items) => items.filter((a) => a.id !== cautionId));
      this.done('Facture ' + r.numero + ' enregistrée.');
    });
  }
  remove(row: Invoice) {
    if (
      this.admin() &&
      !row.operations &&
      confirm('Supprimer définitivement ' + row.numero + ' ?')
    ) {
      this.run(this.api.delete(row.id), () => this.done('Facture supprimée.'));
    }
  }
  cash(row: Invoice) {
    const amount = this.amount;
    if (!this.admin() || !amount || amount <= 0 || amount > row.solde || this.busy()) return;
    // Keep the same idempotency key after a timeout or a lost response.
    let attempt = this.cashAttempts.get(row.id);
    if (!attempt || attempt.amount !== amount) {
      attempt = { amount, reference: crypto.randomUUID() };
      this.cashAttempts.set(row.id, attempt);
    }
    this.run(this.api.cash(row.id, amount, attempt.reference), (result) => {
      this.cashAttempts.delete(row.id);
      this.done('Espèces enregistrées. Solde restant de ' + result.solde + ' DT.');
    });
  }
  // Preview only. Checkout uses the locked MySQL balance, never this UI value.
  preview(balance: number, rate: number) {
    return Math.floor(Math.round(balance * 100) * 100 / Math.round(rate * 100)) / 100;
  }
  checkout(row: Invoice) {
    this.run(this.api.checkout(row.id), ({ url, sessionId }) => {
      if (!url) {
        this.done('Paiement déjà confirmé par Stripe.');
      } else if (stripeLink(url) && sessionId.startsWith('cs_test_')) {
        sessionStorage.setItem(checkoutStorage, [row.id, sessionId, this.admin() ? 'admin' : 'client'].join(':'));
        location.assign(url);
      } else {
        this.error.set('Lien de paiement invalide. Vérifiez le statut de la facture.');
      }
    }, 'Ouverture de Stripe Checkout…');
  }
  verify(row: Invoice) {
    this.reconcile(row.id);
  }
  mailStatus(row: Invoice): string {
    const account = this.admin() ? 'au titulaire du compte' : 'à votre adresse de compte';
    const recipients = 'à ' + row.email + (row.copieCompte ? ' et ' + account : '');
    if (row.emailStatut === 'ENVOYE') return 'Facture PDF envoyée ' + recipients + '.';
    if (row.emailStatut === 'ECHEC_CLIENT') return 'Copie envoyée ' + account + '. Échec de l’envoi à ' + row.email + '.';
    if (row.emailStatut === 'ECHEC_COPIE') return 'PDF envoyé à ' + row.email + '. Échec de l’envoi ' + account + '.';
    if (row.emailStatut === 'ECHEC') return 'Échec de l’envoi ' + recipients + '. Le PDF reste téléchargeable.';
    if (row.emailStatut === 'A_ENVOYER_STRIPE') return 'Envoi du PDF ' + recipients + ' en attente.';
    if (row.solde === 0) return 'PDF disponible en téléchargement.';
    if (this.mailConfigured() === false) return 'Envoi par e-mail non configuré. Le PDF reste téléchargeable.';
    if (this.mailConfigured()) return 'Après confirmation du paiement Stripe, le PDF sera envoyé ' + recipients + '.';
    return '';
  }
  private reconcile(id: number, sessionId?: string, cancel = false) {
    this.run(this.api.verify(id, sessionId, cancel), ({ facture, etat }) => {
      if (etat === 'PAID' || etat === 'EXPIRED') sessionStorage.removeItem(checkoutStorage);
      if (etat === 'PAID' && facture.solde === 0) {
        this.done('Paiement confirmé par Stripe. La facture ' + facture.numero + ' est réglée. ' + this.mailStatus(facture));
      } else if (etat === 'EXPIRED') {
        this.done(cancel ? 'Paiement annulé. Le solde reste inchangé.' : 'Session expirée. Vous pouvez relancer le paiement.');
      } else {
        this.done('Aucun règlement Stripe confirmé. Solde restant de ' + facture.solde + ' DT.');
      }
    }, cancel ? 'Vérification de l’annulation…' : 'Vérification auprès de Stripe…');
  }
  download(row: Invoice) {
    this.run(this.api.pdf(row.id), (file) => {
      const a = document.createElement('a');
      a.href = URL.createObjectURL(file);
      a.download = row.numero + '.pdf';
      a.click();
      setTimeout(() => URL.revokeObjectURL(a.href), 30000);
    });
  }
  private done(text: string) {
    const dialog = this.dialog().nativeElement;
    if (dialog.open) dialog.close();
    this.notice.set(text);
    this.load();
  }
  private fail(e: { error?: { detail?: string; message?: string }; status: number }) {
    this.error.set(
      userMessage(e.error?.detail || e.error?.message,'') ||
        'Opération impossible. Vérifiez la connexion et le solde avant de réessayer.',
    );
  }
  private run<T>(source: Observable<T>, success: (value: T) => void, progress = '') {
    if (this.busy()) return;
    this.error.set('');
    this.notice.set('');
    this.busy.set(true);
    this.processing.set(progress);
    source
      .pipe(
        takeUntilDestroyed(this.destroy),
        finalize(() => {
          this.busy.set(false);
          this.processing.set('');
        }),
      )
      .subscribe({ next: success, error: (e) => this.fail(e) });
  }
}
