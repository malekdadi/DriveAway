import { Component, DestroyRef, computed, inject, input, output, signal } from '@angular/core';
import { DriveForms } from '../validation';
import { DomSanitizer, SafeResourceUrl } from '@angular/platform-browser';
import { Observable, catchError, forkJoin, of, switchMap, tap, throwError } from 'rxjs';
import { Feedback } from '../feedback';
import { Workspace } from '../workspace';
import { AccidentPanel } from './accident-panel';
import { CarCondition } from './car-condition';
import { FinePanel } from './fine-panel';
import { LicenceCheck } from './licence-check';
import { LostPanel } from './lost-panel';
import {
  Contract,
  Reservation,
  ReservationOptions,
  base,
  countDays,
  frDate,
  frDateTime,
  label,
  money,
} from './reservation.models';
import { ReservationIcon } from './reservation-icon';
import { ReservationPicture } from './reservation-picture';

/**
 * Contrat d'une réservation avec tous ses détails.
 * Client : le contrat est établi s'il n'existe pas encore, puis se signe ici. Admin : lecture seule.
 */
@Component({
  selector: 'app-contract-panel',
  imports: [
    AccidentPanel,
    CarCondition,
    FinePanel,
    LicenceCheck,
    LostPanel,
    ReservationIcon,
    ReservationPicture,
    DriveForms,
    Feedback,
  ],
  templateUrl: './contract-panel.html',
  styleUrls: ['./reservation-ui.css', './contract-panel.css'],
})
export class ContractPanel extends Workspace {
  private readonly sanitizer = inject(DomSanitizer);
  readonly reservationId = input.required<number>();
  readonly client = input('');
  readonly contact = input('');
  readonly carName = input.required<(id: number) => string>();
  readonly agencyName = input.required<(id: number) => string>();
  readonly admin = input(false);
  /** Le contrat vient d'être établi ou signé : les listes doivent être rechargées. */
  readonly changed = output<void>();
  /** Le contrat affiché porte la signature du client. */
  readonly signed = output<void>();
  /** Où en est la réservation : permis à envoyer, réservation refusée ou contrat prêt. */
  readonly progress = output<'licence' | 'refused' | 'contract'>();

  readonly money = money;
  readonly frDate = frDate;
  readonly frDateTime = frDateTime;
  readonly label = label;
  readonly countDays = countDays;
  readonly reservation = signal<Reservation | null>(null);
  readonly contract = signal<Contract | null>(null);
  readonly options = signal<ReservationOptions | null>(null);
  /** Pourquoi le contrat n'est pas encore possible (le plus souvent : permis à valider). */
  readonly pending = signal('');
  readonly pdf = signal<SafeResourceUrl | null>(null);
  /** Résultat de la vérification du sceau (même contrôle que le QR code du PDF). */
  readonly seal = signal<{ authentique: boolean; message: string } | null>(null);
  readonly drivers = computed(() =>
    (this.options()?.lignes ?? []).flatMap((l) => l.conducteurs.map((d) => d.nomComplet)),
  );
  url = '';
  code = '';
  /** Réponse à la demande de code, affichée à côté du champ à remplir. */
  readonly sent = signal<{ message: string; codeDemo?: string } | null>(null);

  constructor() {
    super();
    inject(DestroyRef).onDestroy(() => this.closePdf());
  }
  ngOnInit() {
    this.load();
  }
  load() {
    const url = base + '/' + this.reservationId();
    const existing = this.http
      .get<Contract>(url + '/contrat')
      .pipe(catchError((e) => (e.status === 404 ? of(null) : throwError(() => e))));
    let created = false;
    let pending = '';
    const before = this.reservation()?.statut;
    const contract = (r: Reservation): Observable<Contract | null> =>
      existing.pipe(
        switchMap((c) => {
          if (c || this.admin() || !['EN_ATTENTE', 'CONFIRMEE'].includes(r.statut)) return of(c);
          return this.http.post<Contract>(url + '/contrat', {}).pipe(
            tap(() => (created = true)),
            catchError((e) => {
              if (e.status !== 409) return throwError(() => e);
              pending = e.error?.message || 'Envoyez d’abord la photo de votre permis.';
              return of(null);
            }),
          );
        }),
      );
    this.run(
      this.http.get<Reservation>(url).pipe(
        switchMap((r) => contract(r)),
        // Relue après le contrat, qui confirme la réservation.
        switchMap((c) =>
          forkJoin({
            contract: of(c),
            reservation: this.http.get<Reservation>(url),
            options: this.http.get<ReservationOptions>(url + '/options'),
          }),
        ),
      ),
      (d) => {
        this.contract.set(d.contract);
        this.reservation.set(d.reservation);
        this.options.set(d.options);
        this.pending.set(pending);
        const status = d.reservation.statut;
        this.progress.emit(status === 'REFUSEE' ? 'refused' : d.contract ? 'contract' : 'licence');
        if (created || (before && before !== status)) this.changed.emit();
        if (d.contract?.signe) this.signed.emit();
      },
    );
  }
  rental(r: Reservation) {
    return r.montantEstime - (r.montantOptions ?? 0) - (r.fraisAllerSimple ?? 0);
  }

  // ---------- PDF ----------
  togglePdf(c: Contract) {
    if (this.pdf()) {
      this.closePdf();
      return;
    }
    this.run(
      this.http.get(base + '/contrats/' + c.idContrat + '/pdf', { responseType: 'blob' }),
      async (blob) => {
        if ((await blob.slice(0, 5).text()) !== '%PDF-') {
          this.error.set('Document PDF invalide.');
          return;
        }
        this.closePdf();
        this.url = URL.createObjectURL(new Blob([blob], { type: 'application/pdf' }));
        this.pdf.set(this.sanitizer.bypassSecurityTrustResourceUrl(this.url));
      },
    );
  }
  private closePdf() {
    if (this.url) URL.revokeObjectURL(this.url);
    this.url = '';
    this.pdf.set(null);
  }

  verify(c: Contract) {
    this.run(
      this.http.get<{ authentique: boolean; message: string }>(
        base + '/contrats/verifier/' + c.codeVerification,
      ),
      (r) => this.seal.set(r),
    );
  }

  // ---------- Signature ----------
  otp(c: Contract) {
    this.code = '';
    this.run(
      this.http.post<{ message: string; codeDemo?: string }>(
        base + '/contrats/' + c.idContrat + '/signature/code',
        {},
      ),
      (r) => this.sent.set(r),
    );
  }
  sign(c: Contract) {
    this.run(
      this.http.post<Contract>(base + '/contrats/' + c.idContrat + '/signature', {
        code: this.code,
      }),
      (contract) => {
        this.code = '';
        this.sent.set(null);
        this.closePdf();
        this.contract.set(contract);
        this.changed.emit();
        this.signed.emit();
      },
      'Contrat signé.',
    );
  }
}
