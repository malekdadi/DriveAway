import { DatePipe, DecimalPipe } from '@angular/common';
import { Component, DestroyRef, ElementRef, inject, input, signal, viewChild } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormsModule } from '@angular/forms';
import { Observable, catchError, finalize, forkJoin, of, Subscription } from 'rxjs';
import { FacturationApiService } from './facturation-api.service';
import type { Advance, FactureInput, Invoice, Stats, Vehicle } from './facturation.models';

export function konnectLink(value: string): boolean {
  try {
    const { protocol, hostname } = new URL(value);
    return (
      protocol === 'https:' &&
      (hostname === 'knct.me' ||
        hostname === 'konnect.network' ||
        hostname.endsWith('.konnect.network'))
    );
  } catch {
    return false;
  }
}

@Component({
  selector: 'app-facturation-module',
  imports: [FormsModule, DatePipe, DecimalPipe],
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
  readonly konnect = signal<boolean | null>(null);
  readonly busy = signal(false);
  readonly loading = signal(false);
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

  ngOnInit() {
    this.load();
  }
  load() {
    if (!this.admin() && !this.email()) {
      this.error.set('Une adresse e-mail liée à votre compte est nécessaire.');
      return;
    }
    this.searchRequest?.unsubscribe();
    this.loading.set(true);
    this.error.set('');
    this.warnings.set([]);
    const optional = <T>(source: Observable<T>, name: string, fallback: T) =>
      source.pipe(
        catchError(() => {
          this.warnings.update((list) => [...list, name]);
          return of(fallback);
        }),
      );
    this.searchRequest = forkJoin({
      rows: this.api.invoices(this.admin() ? this.query.trim() : this.email()),
      cars: optional(this.api.vehicles(), 'Catalogue indisponible.', []),
      advances: this.admin()
        ? optional(this.api.advances(), 'Cautions indisponibles.', [])
        : of(this.advances()),
      stats: this.admin()
        ? optional(this.api.stats(), 'Indicateurs indisponibles.', null)
        : of(null),
      config: optional(this.api.availability(), 'Configuration Konnect indisponible.', null),
    })
      .pipe(
        takeUntilDestroyed(this.destroy),
        finalize(() => this.loading.set(false)),
      )
      .subscribe({
        next: (data) => {
          this.rows.set(data.rows.filter((row) => this.owns(row)));
          this.vehicles.set(data.cars);
          this.advances.set(data.advances);
          this.stats.set(data.stats);
          this.konnect.set(data.config?.konnectConfigured ?? null);
        },
        error: (e) => this.fail(e),
      });
  }

  private owns(row: Invoice) {
    return this.admin() || row.email.toLowerCase() === this.email().toLowerCase();
  }
  get visible() {
    const term = this.query.trim().toLowerCase();
    return this.admin()
      ? this.rows()
      : this.rows().filter((r) => (r.numero + ' ' + r.modele).toLowerCase().includes(term));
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
    return this.days >= 1 && this.days <= 365 ? this.days * (this.car?.prix ?? 0) : 0;
  }
  get available() {
    return this.advances().filter((a) => a.factureId == null && a.modele === this.car?.modele);
  }
  photo(row: Invoice) {
    const image = this.vehicles().find((v) => v.modele === row.modele)?.image;
    return image && /^[a-z0-9-]+$/i.test(image) ? 'media/' + image + '.jpg' : '';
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
    this.run(this.api.invoice(row.id), (result) => {
      if (this.owns(result)) this.open('detail', result);
      else this.error.set('Facture inaccessible.');
    });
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
      email: this.admin() ? email.trim() : this.email(),
      vehicule,
      ...(this.dates ? { depart, retour } : { jours }),
    };
    if (cautionId) {
      if (!this.available.some((a) => a.id === cautionId && a.montant <= this.total)) {
        this.error.set('Choisissez une caution disponible qui ne dépasse pas le total.');
        return;
      }
      body.cautionId = cautionId;
    }
    this.run(row ? this.api.update(row.id, body) : this.api.create(body), (r) => {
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
    if (!amount || amount <= 0 || amount > row.solde || this.busy()) return;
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
  checkout(row: Invoice) {
    this.run(this.api.checkout(row.id), ({ url }) => {
      if (!url) this.done('Paiement déjà confirmé.');
      else if (konnectLink(url)) location.assign(url);
      else this.error.set('Lien Konnect invalide. Vérifiez le paiement.');
    });
  }
  verify(row: Invoice) {
    this.run(this.api.verify(row.id), (r) =>
      this.done('Vérification terminée. Solde de ' + r.solde + ' DT.'),
    );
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
    this.dialog().nativeElement.close();
    this.notice.set(text);
    this.load();
  }
  private fail(e: { error?: { detail?: string; message?: string }; status: number }) {
    this.error.set(
      e.error?.detail ||
        e.error?.message ||
        'Opération impossible. Vérifiez la connexion et le solde avant de réessayer.',
    );
  }
  private run<T>(source: Observable<T>, success: (value: T) => void) {
    if (this.busy()) return;
    this.error.set('');
    this.notice.set('');
    this.busy.set(true);
    source
      .pipe(
        takeUntilDestroyed(this.destroy),
        finalize(() => this.busy.set(false)),
      )
      .subscribe({ next: success, error: (e) => this.fail(e) });
  }
}
