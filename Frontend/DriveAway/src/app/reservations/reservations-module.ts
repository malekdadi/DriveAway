import { Component, computed, inject, input, signal } from '@angular/core';
import { DriveForms } from '../validation';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import {
  EMPTY,
  Observable,
  catchError,
  exhaustMap,
  filter,
  forkJoin,
  interval,
  map,
  of,
  switchMap,
  throwError,
} from 'rxjs';
import { AgenceApiService } from '../agences/agence-api.service';
import { AgenceResponse } from '../agences/agence.models';
import { FacturationApiService } from '../facturation/facturation-api.service';
import { Feedback } from '../feedback';
import { UtilisateurApi } from '../utilisateurs/utilisateur-api.service';
import { Car, photo } from '../vehicules/vehicule.models';
import { Workspace } from '../workspace';
import { BookingAssistant } from './booking-assistant';
import { BookingWizard } from './booking-wizard';
import { ContractPanel } from './contract-panel';
import {
  CatalogOption,
  Contract,
  INSURANCE,
  Page,
  Proposal,
  RentCar,
  Reservation,
  Waiting,
  addDays,
  base,
  countDays,
  cancelTiming,
  frDate,
  frDateTime,
  label,
  money,
  needsInsurance,
  openProposals,
} from './reservation.models';
import { FieldRule } from './field-rule';
import { ReservationIcon } from './reservation-icon';
import { ReservationPicture } from './reservation-picture';

type Tab = 'reserver' | 'assistant' | 'reservations' | 'attente';

@Component({
  selector: 'app-reservations-module',
  imports: [
    ReservationIcon,
    ReservationPicture,
    Feedback,
    DriveForms,
    FieldRule,
    RouterLink,
    BookingAssistant,
    BookingWizard,
    ContractPanel,
  ],
  templateUrl: './reservations-module.html',
  styleUrls: ['./reservation-ui.css', './reservations-module.css'],
})
export class ReservationsModule extends Workspace {
  private userApi = inject(UtilisateurApi);
  private billing = inject(FacturationApiService);
  private agenciesApi = inject(AgenceApiService);
  private query = inject(ActivatedRoute).snapshot.queryParamMap;
  start = input('');
  end = input('');
  today = input('');
  agency = input('');
  model = input('');

  readonly money = money;
  readonly frDate = frDate;
  readonly frDateTime = frDateTime;
  readonly cancelTiming = cancelTiming;
  readonly label = label;
  readonly addDays = addDays;
  readonly openProposals = openProposals;
  readonly needsInsurance = needsInsurance;
  readonly filters = ['', 'EN_ATTENTE', 'CONFIRMEE', 'TERMINEE', 'ANNULEE', 'REFUSEE'];

  clientId = signal<number | null | undefined>(undefined);
  clientName = signal('');
  ready = signal(false);
  catalogError = signal('');
  cars = signal<RentCar[]>([]);
  agencies = signal<AgenceResponse[]>([]);
  rows = signal<Reservation[]>([]);
  waits = signal<Waiting[]>([]);
  insurance = signal<CatalogOption | null>(null);
  tab = signal<Tab>('reserver');
  filter = signal('');
  editing = signal<Reservation | null>(null);
  /** Change à chaque nouveau parcours, pour repartir d'un assistant vide. */
  session = signal(1);
  /** Carte ouverte et action en cours dans cette carte. */
  opened = signal<{ id: number; action: 'extend' | 'cancel' | 'contract' } | null>(null);
  newEnd = '';
  initial: { carId?: number; agencyId?: number; returnId?: number; from?: string; until?: string } =
    {};

  shown = computed(() => this.rows().filter((r) => !this.filter() || r.statut === this.filter()));
  active = computed(() => this.rows().filter((r) => this.isActive(r)).length);
  offers = computed(() => this.waits().filter((w) => w.statut === 'OFFRE_ENVOYEE').length);
  proposals = computed(() => this.waits().filter((w) => openProposals(w).length).length);
  openWaits = computed(
    () => this.waits().filter((w) => ['EN_ATTENTE', 'OFFRE_ENVOYEE'].includes(w.statut)).length,
  );

  constructor() {
    super();
    // Une offre ou une proposition de l'agence apparaît sans recharger la page.
    interval(30_000)
      .pipe(
        filter(() => this.ready() && !this.busy()),
        exhaustMap(() => this.waitingList().pipe(catchError(() => EMPTY))),
        takeUntilDestroyed(),
      )
      .subscribe((waits) => {
        if (!this.busy()) this.waits.set(waits);
      });
  }
  ngOnInit() {
    this.run(this.userApi.current(), (u) => {
      this.clientName.set(u ? u.prenom + ' ' + u.nom : '');
      this.clientId.set(u?.idUser ?? null);
      if (u) this.loadAll();
    });
  }
  loadAll() {
    const optional = <T>(request: Observable<T>) => request.pipe(catchError(() => of(null)));
    this.run(
      forkJoin({
        rows: optional(this.reservations()),
        waits: optional(this.waitingList()),
        cars: optional(this.http.get<Car[]>('/api/vehicules')),
        rates: optional(this.billing.vehicles()),
        network: optional(this.agenciesApi.findAll()),
        catalog: optional(this.http.get<CatalogOption[]>(base + '/options/catalogue')),
      }),
      (d) => {
        if (d.rows) this.rows.set(d.rows.content);
        if (d.waits) this.waits.set(d.waits);
        if (!d.rows || !d.waits)
          this.error.set('Vos réservations sont indisponibles pour le moment.');
        this.insurance.set(d.catalog?.find((o) => o.code === INSURANCE) ?? null);
        const rates = new Map(d.rates?.map((r) => [r.id, r]));
        this.cars.set(
          (d.cars ?? []).map((c) => {
            const rate = rates.get('vehicule-' + c.idVehicule);
            return {
              id: c.idVehicule,
              nom: rate?.modele || c.marque + ' ' + c.modele,
              categorie: c.categorie?.nom ?? '',
              immatriculation: c.immatriculation,
              annee: c.annee,
              image: rate?.image ? 'media/fleet/' + rate.image + '.jpg' : photo(c),
              prix: rate?.prix ?? null,
              disponible: c.statut !== 'EN_MAINTENANCE' && c.statut !== 'HORS_SERVICE',
              statut: c.statut,
              idAgence: c.idAgence ?? null,
              idPointRetrait: c.idPointRetrait ?? null,
            };
          }),
        );
        this.agencies.set((d.network ?? []).filter((a) => a.statut === 'ACTIVE'));
        const missing = [
          !d.cars && 'véhicules',
          !d.rates && 'tarifs',
          !d.network && 'agences',
        ].filter(Boolean);
        this.catalogError.set(
          missing.length
            ? 'La réservation est suspendue : service ' + missing.join(', ') + ' indisponible.'
            : '',
        );
        this.readLink();
        this.ready.set(true);
      },
    );
  }
  /** Voiture, agence et dates choisies sur une autre page du site. */
  private readLink() {
    const id = this.query.get('vehiculeId');
    const agency = this.query.get('agence') || this.agency();
    const back = this.query.get('agenceRetour');
    this.initial = {
      carId: id
        ? Number(id)
        : this.query.has('voiture')
          ? this.cars().find((c) => c.nom === this.model())?.id
          : undefined,
      agencyId: this.agencies().find((a) => a.nom === agency)?.id,
      returnId: this.agencies().find((a) => a.nom === back)?.id,
      from: this.start(),
      until: this.end(),
    };
  }
  private reservations() {
    return this.http.get<Page<Reservation>>(base, {
      params: { clientId: this.clientId()!, size: 100, sort: 'dateReservation,desc' },
    });
  }
  private waitingList() {
    return this.http.get<Waiting[]>(base + '/attente', { params: { clientId: this.clientId()! } });
  }
  reload(message = '') {
    this.run(
      forkJoin({ rows: this.reservations(), waits: this.waitingList() }),
      (d) => {
        this.rows.set(d.rows.content);
        this.waits.set(d.waits);
      },
      message,
    );
  }

  // ---------- Affichage ----------
  isActive(r: Reservation) {
    return r.statut === 'EN_ATTENTE' || r.statut === 'CONFIRMEE';
  }
  car(id: number) {
    return this.cars().find((c) => c.id === id);
  }
  readonly carName = (id: number) => this.car(id)?.nom ?? 'Véhicule n° ' + id;
  readonly agencyName = (id: number) =>
    this.agencies().find((a) => a.id === id)?.nom ?? 'Agence n° ' + id;
  progress(r: Reservation) {
    return ['EN_ATTENTE', 'CONFIRMEE', 'TERMINEE'].indexOf(r.statut);
  }
  /** Même règle que ReservationService : gratuit plus de 48 h avant le départ, sinon 20 %. */
  cancelFee(r: Reservation) {
    const start = new Date(r.dateDebut + 'T00:00:00').getTime();
    return start - Date.now() > 48 * 3_600_000 ? 0 : r.montantEstime * 0.2;
  }

  // ---------- Parcours ----------
  show(tab: Tab) {
    this.close();
    this.editing.set(null);
    this.error.set('');
    this.success.set('');
    if (tab === 'reserver') this.restart();
    this.tab.set(tab);
  }
  private restart() {
    this.session.update((n) => n + 1);
  }
  edit(r: Reservation) {
    this.close();
    this.run(
      this.http
        .get<Contract>(base + '/' + r.idReservation + '/contrat')
        .pipe(catchError((e) => (e.status === 404 ? of(null) : throwError(() => e)))),
      (c) => {
        if (c?.signe) {
          this.error.set(
            'Le contrat est signé : la réservation ne se modifie plus. Vous pouvez la prolonger ou l’annuler.',
          );
          return;
        }
        this.editing.set(r);
        this.restart();
        this.tab.set('reserver');
      },
    );
  }
  finish() {
    this.initial = {};
    this.show('reservations');
    this.reload();
  }
  joined() {
    this.initial = {};
    this.show('attente');
    this.reload('Vous êtes inscrit sur la liste d’attente.');
  }

  // ---------- Actions sur une réservation ----------
  toggle(r: Reservation, action: 'extend' | 'cancel' | 'contract') {
    const same = this.opened()?.id === r.idReservation && this.opened()?.action === action;
    this.close();
    if (same) return;
    this.opened.set({ id: r.idReservation, action });
    this.newEnd = addDays(r.dateFin, 1);
  }
  close() {
    this.opened.set(null);
  }
  extend(r: Reservation) {
    this.run(
      this.http.patch<Reservation>(base + '/' + r.idReservation + '/prolongation', {
        nouvelleDateFin: this.newEnd,
      }),
      (updated) => {
        this.close();
        this.reload(
          'Location prolongée jusqu’au ' +
            frDate(updated.dateFin) +
            ' · nouveau total ' +
            money(updated.montantEstime),
        );
      },
    );
  }
  cancel(r: Reservation) {
    this.run(
      this.http.patch<Reservation>(base + '/' + r.idReservation + '/annulation', {}),
      (updated) => {
        this.close();
        this.reload(
          updated.fraisAnnulation
            ? 'Réservation annulée · frais ' + money(updated.fraisAnnulation)
            : 'Réservation annulée sans frais.',
        );
      },
    );
  }

  // ---------- Liste d'attente ----------
  answer(w: Waiting, accept: boolean) {
    this.run(
      this.http.post<Waiting>(
        base + '/attente/' + w.idDemande + (accept ? '/accepter' : '/refuser'),
        {},
      ),
      (r) =>
        this.reload(
          !accept
            ? 'Offre refusée.'
            : 'Réservation n° ' +
                r.reservationId +
                ' créée. Ouvrez-la pour obtenir votre contrat.' +
                (needsInsurance(this.car(w.vehiculeId))
                  ? ' Ajoutez l’assurance tous risques avec « Modifier » : elle est obligatoire pour un SUV.'
                  : ''),
        ),
    );
  }
  /** Prix de l'assurance obligatoire pour cette voiture, 0 si elle n'est pas obligatoire. */
  insuranceCost(w: Waiting, p: Proposal) {
    const o = this.insurance();
    if (!o || !needsInsurance(this.car(p.vehiculeId))) return 0;
    return Math.min(o.prixJournalier * countDays(w.dateDebut, w.dateFin), o.plafond ?? Infinity);
  }
  /** La réservation est créée, avec l'assurance si elle est obligatoire, puis le contrat s'ouvre. */
  choose(w: Waiting, p: Proposal) {
    const url = base + '/attente/' + w.idDemande + '/propositions/' + p.idProposition;
    this.run(
      this.http
        .post<Waiting>(url + '/accepter', {})
        .pipe(switchMap((r) => this.insure(r.reservationId!, p.vehiculeId))),
      ({ id, insured }) => this.showBooked(id, p.vehiculeId, insured),
    );
  }
  /** Réservation confirmée dans l'assistant. */
  assisted(r: Reservation) {
    this.run(this.insure(r.idReservation, r.vehiculeId), ({ id, insured }) =>
      this.showBooked(id, r.vehiculeId, insured),
    );
  }
  private insure(id: number, carId: number): Observable<{ id: number; insured: boolean }> {
    if (!needsInsurance(this.car(carId))) return of({ id, insured: true });
    return this.http
      .put(base + '/' + id + '/options', { options: [{ code: INSURANCE, quantite: 1 }] })
      .pipe(
        map(() => ({ id, insured: true })),
        catchError(() => of({ id, insured: false })),
      );
  }
  private showBooked(id: number, carId: number, insured: boolean) {
    this.filter.set('');
    this.show('reservations');
    // Permis, puis contrat : tout se passe dans ses détails.
    if (insured) this.opened.set({ id, action: 'contract' });
    this.reload(
      'Réservation n° ' +
        id +
        ' créée : ' +
        this.carName(carId) +
        (insured
          ? '. Envoyez votre permis pour obtenir le contrat.'
          : '. Ajoutez l’assurance tous risques avec « Modifier » pour obtenir le contrat.'),
    );
  }
  declineAll(w: Waiting) {
    this.run(
      this.http.post<Waiting>(base + '/attente/' + w.idDemande + '/propositions/refuser', {}),
      () => this.reload('Propositions refusées. Vous gardez votre place dans la liste d’attente.'),
    );
  }
  time(iso: string) {
    return iso.slice(11, 16);
  }
}
