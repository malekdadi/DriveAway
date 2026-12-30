import { Component, ElementRef, computed, inject, input, output, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Router } from '@angular/router';
import { Observable, Subscription, catchError, forkJoin, map, of, switchMap } from 'rxjs';
import { AgenceResponse } from '../agences/agence.models';
import { Feedback } from '../feedback';
import { Workspace } from '../workspace';
import { ContractPanel } from './contract-panel';
import {
  CatalogOption,
  Driver,
  INSURANCE,
  Offer,
  OptionStock,
  PriceCalendar,
  RentCar,
  Reservation,
  ReservationOptions,
  addDays,
  base,
  countDays,
  frDate,
  frPeriod,
  money,
  needsInsurance,
} from './reservation.models';
import { ReservationIcon } from './reservation-icon';
import { PictureName, ReservationPicture } from './reservation-picture';

const MIN_AGE = 21;
const MAX_DAYS = 30;
/** Jours de départ chargés en une fois (le serveur accepte 90 jours, retour compris). */
const LOADED_DAYS = 60;
/** Jours affichés : trois lignes de douze. */
const SHOWN_DAYS = 36;
const MONTH_BUTTONS = 6;
const part = (options: Intl.DateTimeFormatOptions) => {
  const format = new Intl.DateTimeFormat('fr-FR', { ...options, timeZone: 'UTC' });
  return (iso: string) => format.format(new Date(iso));
};
const weekdayName = part({ weekday: 'short' });
const monthName = part({ month: 'short' });
const monthTitle = part({ month: 'long', year: 'numeric' });
const addMonths = (month: string, n: number) => {
  const [y, m] = month.split('-').map(Number);
  return new Date(Date.UTC(y, m - 1 + n, 1)).toISOString().slice(0, 7);
};
const optionIcons: Record<string, PictureName> = {
  ASSURANCE_TOUS_RISQUES: 'options',
  CONDUCTEUR_SUPPLEMENTAIRE: 'licence',
  GPS: 'compass',
  SIEGE_BEBE: 'baby',
};

type Extra = CatalogOption & { max: number };

/** Parcours de réservation : 1. voiture → 2. dates → 3. options → 4. récapitulatif → 5. permis → 6. contrat. */
@Component({
  selector: 'app-booking-wizard',
  imports: [ReservationIcon, ReservationPicture, FormsModule, Feedback, ContractPanel],
  templateUrl: './booking-wizard.html',
  styleUrls: [
    './reservation-ui.css',
    './booking-wizard.css',
    './booking-steps.css',
    './booking-dates.css',
    './booking-trip.css',
    './booking-ticket.css',
  ],
})
export class BookingWizard extends Workspace {
  private readonly host = inject<ElementRef<HTMLElement>>(ElementRef);
  readonly clientId = input.required<number>();
  readonly clientName = input('');
  readonly cars = input.required<RentCar[]>();
  readonly agencies = input.required<AgenceResponse[]>();
  readonly today = input.required<string>();
  /** Réservation à modifier, ou null pour une nouvelle réservation. */
  readonly editing = input<Reservation | null>(null);
  readonly initial = input<{
    carId?: number;
    agencyId?: number;
    returnId?: number;
    from?: string;
    until?: string;
  }>({});
  readonly saved = output<void>();
  readonly waiting = output<void>();
  readonly closed = output<void>();

  readonly steps: { name: string; icon: PictureName }[] = [
    { name: 'Voiture', icon: 'car' },
    { name: 'Dates', icon: 'dates' },
    { name: 'Options', icon: 'options' },
    { name: 'Récapitulatif', icon: 'summary' },
    { name: 'Permis', icon: 'licence' },
    { name: 'Contrat', icon: 'contract' },
  ];
  readonly maxDays = MAX_DAYS;
  readonly durations = [
    { days: 1, name: '1 jour' },
    { days: 3, name: '3 jours' },
    { days: 7, name: '1 semaine' },
    { days: 14, name: '2 semaines' },
  ];
  readonly optionIcon = (code: string): PictureName => optionIcons[code] ?? 'summary';
  readonly money = money;
  readonly frDate = frDate;
  readonly frPeriod = frPeriod;

  readonly step = signal(0);
  readonly category = signal('Toutes');
  readonly sort = signal('asc');
  readonly car = signal<RentCar | null>(null);
  readonly pickup = signal<number | null>(null);
  readonly dropoff = signal<number | null>(null);
  readonly days = signal(3);
  /** Premier jour chargé, puis premier jour affiché. */
  private readonly loadedFrom = signal('');
  readonly firstDay = signal('');
  readonly start = signal('');
  /** Jour survolé : montre la période avant de cliquer. */
  readonly hovered = signal('');
  readonly calendar = signal<PriceCalendar | null>(null);
  /** Remises longue durée du serveur, gardées pendant le rechargement du calendrier. */
  private readonly discounts = signal<NonNullable<PriceCalendar['remisesDuree']>>([]);
  readonly calendarBusy = signal(false);
  readonly calendarError = signal('');
  readonly offer = signal<Offer | null>(null);
  readonly blocked = signal<Offer | null>(null);
  readonly extras = signal<Extra[]>([]);
  readonly extrasError = signal('');
  readonly quantities = signal<Record<string, number>>({});
  readonly drivers = signal<Driver[]>([]);
  readonly result = signal<{ id: number; total: number; warning: string } | null>(null);

  readonly contractSigned = signal(false);
  /** Permis refusé : la réservation s'arrête là, sans contrat. */
  readonly refused = signal(false);

  private calendarRequest?: Subscription;
  private extrasRequest?: Subscription;
  private readonly router = inject(Router, { optional: true });

  goToBilling() {
    const r = this.result();
    const o = this.offer();
    if (!r || !this.router) return;
    void this.router.navigate(['/facturation'], {
      queryParams: {
        reservationId: r.id,
        vehiculeId: this.car()?.id,
        depart: o?.dateDebut,
        retour: o?.dateFin,
        montant: r.total,
      },
    });
  }

  readonly categories = computed(() => [
    'Toutes',
    ...new Set(this.bookable().map((c) => c.categorie)),
  ]);
  private readonly bookable = computed(() =>
    this.cars().filter((c) => {
      if (!c.prix) return false;
      const isEditableCurrent = c.id === this.editing()?.vehiculeId;
      if (!c.disponible && !isEditableCurrent) return false;
      const pickupId = this.pickup();
      if (pickupId != null && c.idAgence != null && c.idAgence !== pickupId && !isEditableCurrent) {
        return false;
      }
      return true;
    }),
  );
  readonly shown = computed(() =>
    this.bookable()
      .filter((c) => this.category() === 'Toutes' || c.categorie === this.category())
      .sort((a, b) => (this.sort() === 'asc' ? 1 : -1) * (a.prix! - b.prix!)),
  );
  /** Le prix convenu est conservé tant que le client garde la même voiture. */
  readonly price = computed(() => {
    const old = this.editing();
    const car = this.car();
    return old && car?.id === old.vehiculeId ? old.prixJournalier : (car?.prix ?? 0);
  });
  readonly months = computed(() =>
    Array.from({ length: MONTH_BUTTONS }, (_, i) => {
      const id = addMonths(this.today().slice(0, 7), i);
      return { id, name: monthName(id + '-01'), title: monthTitle(id + '-01') };
    }),
  );
  readonly cells = computed(() => {
    if (!this.firstDay()) return [];
    const offers = new Map(this.calendar()?.offres.map((o) => [o.dateDebut, o]));
    return Array.from({ length: SHOWN_DAYS }, (_, i) => {
      const date = addDays(this.firstDay(), i);
      return {
        date,
        day: Number(date.slice(8)),
        weekday: weekdayName(date).replace('.', ''),
        month: monthName(date),
        offer: offers.get(date),
      };
    });
  });
  /** Prix unique de toute la période, ou null s'il change selon le jour de départ. */
  readonly samePrice = computed(() => {
    const prices = new Set(
      this.calendar()
        ?.offres.filter((o) => o.disponible)
        .map((o) => o.montantTotal),
    );
    return prices.size === 1 ? [...prices][0] : null;
  });
  readonly preview = computed(() => {
    const from = this.hovered();
    return from && from !== this.start() ? { from, to: addDays(from, this.days() - 1) } : null;
  });
  readonly insuranceRequired = computed(() => needsInsurance(this.car()));
  readonly optionLines = computed(() => {
    const quantities = this.quantities();
    return this.extras()
      .map((o) => {
        const quantity = o.conducteurRequis ? this.drivers().length : (quantities[o.code] ?? 0);
        const unit = Math.min(o.prixJournalier * this.days(), o.plafond ?? Infinity);
        return { code: o.code, label: o.libelle, quantity, amount: unit * quantity };
      })
      .filter((l) => l.quantity > 0);
  });
  readonly discount = computed(
    () => this.price() * this.days() - (this.offer()?.montantLocation ?? 0),
  );
  readonly total = computed(
    () =>
      (this.offer()?.montantTotal ?? 0) + this.optionLines().reduce((sum, l) => sum + l.amount, 0),
  );

  ngOnInit() {
    const old = this.editing();
    const wanted = this.initial();
    this.show(this.today());
    if (old) {
      this.car.set(this.cars().find((c) => c.id === old.vehiculeId) ?? null);
      this.pickup.set(old.agenceRetraitId);
      this.dropoff.set(old.agenceRetourId === old.agenceRetraitId ? null : old.agenceRetourId);
      this.setDates(old.dateDebut, old.dateFin);
      this.run(
        this.http.get<ReservationOptions>(base + '/' + old.idReservation + '/options'),
        (r) => {
          this.quantities.set(Object.fromEntries(r.lignes.map((l) => [l.code, l.quantite])));
          this.drivers.set(
            r.lignes
              .flatMap((l) => l.conducteurs)
              .map((d) => ({ ...d, numeroPermis: d.numeroPermis ?? '' })),
          );
        },
      );
    } else {
      this.car.set(this.shown().find((c) => c.id === wanted.carId) ?? null);
      this.pickup.set(wanted.agencyId ?? this.agencies()[0]?.id ?? null);
      if (wanted.returnId && wanted.returnId !== this.pickup()) this.dropoff.set(wanted.returnId);
      if (wanted.from && wanted.until && wanted.from >= this.today() && wanted.until >= wanted.from)
        this.setDates(wanted.from, wanted.until);
    }
    if (this.car()) this.go(1);
  }
  private setDates(from: string, until: string) {
    this.start.set(from);
    this.show(from);
    this.days.set(Math.min(MAX_DAYS, countDays(from, until)));
  }

  // ---------- Navigation ----------
  completed(step: number) {
    return step < this.step() || (step === 5 && this.contractSigned());
  }
  reachable(step: number) {
    return (
      step === 0 ||
      (step === 1 && !!this.car()) ||
      (step === 2 && !!this.car() && !!this.offer()) ||
      (step === 3 && !!this.offer() && this.extras().length > 0 && this.driversValid)
    );
  }
  go(step: number) {
    if (!this.reachable(step)) return;
    this.error.set('');
    this.step.set(step);
    if (step === 1) this.refresh();
    if (step === 2) this.loadExtras();
    this.host.nativeElement.scrollIntoView?.({ behavior: 'smooth', block: 'start' });
  }

  // ---------- 1. Voiture ----------
  choose(car: RentCar) {
    if (car.id !== this.car()?.id) this.offer.set(null);
    this.car.set(car);
    if (car.idAgence != null && this.agencies().some((a) => a.id === car.idAgence)) {
      this.pickup.set(car.idAgence);
    }
    this.go(1);
  }

  // ---------- 2. Dates ----------
  setAgency(kind: 'pickup' | 'dropoff', id: number | null) {
    this[kind].set(id);
    this.changed();
  }
  /** Remise appliquée à cette durée, en %. */
  discountFor(days: number) {
    return Math.max(
      0,
      ...this.discounts()
        .filter((r) => days >= r.joursMinimum)
        .map((r) => r.pourcent),
    );
  }
  setDays(value: number) {
    this.days.set(Math.max(1, Math.min(MAX_DAYS, Math.round(value) || 1)));
    this.changed();
  }
  private changed() {
    this.offer.set(null);
    const start = this.start();
    if (start && !this.cells().some((c) => c.date === start)) this.show(start);
    this.refresh();
  }
  get canGoBack() {
    return this.firstDay() > this.today();
  }
  /** Affiche les jours à partir de cette date. Renvoie vrai si leurs prix sont à charger. */
  private show(date: string) {
    const first = date < this.today() ? this.today() : date;
    this.hovered.set('');
    this.firstDay.set(first);
    const from = this.loadedFrom();
    if (from && first >= from && addDays(first, SHOWN_DAYS) <= addDays(from, LOADED_DAYS))
      return false;
    this.loadedFrom.set(first);
    return true;
  }
  showMonth(month: string) {
    if (this.show(month + '-01')) this.refresh();
  }
  moveDays(direction: 1 | -1) {
    if (this.show(addDays(this.firstDay(), direction * SHOWN_DAYS))) this.refresh();
  }
  refresh() {
    const car = this.car();
    const pickup = this.pickup();
    this.calendarRequest?.unsubscribe();
    this.calendar.set(null);
    this.blocked.set(null);
    this.calendarError.set('');
    if (!car || !pickup) return;
    this.calendarBusy.set(true);
    this.calendarRequest = this.http
      .get<PriceCalendar>(base + '/calendrier-prix', {
        params: {
          vehiculeId: car.id,
          debutFenetre: this.loadedFrom(),
          finFenetre: addDays(this.loadedFrom(), LOADED_DAYS + this.days() - 2),
          duree: this.days(),
          prixJournalier: this.price(),
          agenceRetrait: pickup,
          agenceRetour: this.dropoff() ?? pickup,
        },
      })
      .subscribe({
        next: (c) => {
          this.calendarBusy.set(false);
          this.calendar.set(c);
          this.discounts.set(c.remisesDuree ?? []);
          const same = c.offres.find((o) => o.dateDebut === this.start());
          if (same) this.pick(same);
        },
        error: (e) => {
          this.calendarBusy.set(false);
          this.calendarError.set(e.error?.message || 'Le calendrier des prix est indisponible.');
        },
      });
  }
  /** Dates occupées par la réservation que l'on modifie : elles restent sélectionnables. */
  mine(o: Offer) {
    const old = this.editing();
    return (
      !!old &&
      !o.disponible &&
      this.car()?.id === old.vehiculeId &&
      o.dateDebut <= old.dateFin &&
      o.dateFin >= old.dateDebut
    );
  }
  pick(o: Offer) {
    this.start.set(o.dateDebut);
    this.blocked.set(null);
    if (o.disponible) {
      this.accept(o);
      return;
    }
    this.offer.set(null);
    if (!this.mine(o)) {
      this.blocked.set(o);
      return;
    }
    const pickup = this.pickup()!;
    this.calendarRequest?.unsubscribe();
    this.calendarRequest = this.http
      .get<Partial<Offer>>(base + '/flotte/aller-simple/tarif', {
        params: {
          agenceRetrait: pickup,
          agenceRetour: this.dropoff() ?? pickup,
          dateDebut: o.dateDebut,
          dateFin: o.dateFin,
          prixJournalier: this.price(),
        },
      })
      .subscribe({
        next: (t) => this.accept({ ...o, ...t, disponible: true }),
        error: () => this.calendarError.set('Le prix de ces dates est indisponible.'),
      });
  }
  private accept(o: Offer) {
    this.offer.set(o);
    // En modification, les options déjà choisies comptent tout de suite dans le total.
    if (this.editing()) this.loadExtras();
  }
  joinWaitingList() {
    const o = this.blocked();
    if (!o) return;
    this.run(this.http.post(base + '/attente', this.body(o)), () => {
      this.blocked.set(null);
      this.waiting.emit();
    });
  }

  // ---------- 3. Options ----------
  loadExtras() {
    const o = this.offer()!;
    this.extrasRequest?.unsubscribe();
    this.extrasError.set('');
    this.extras.set([]);
    this.extrasRequest = forkJoin({
      catalog: this.http.get<CatalogOption[]>(base + '/options/catalogue'),
      stock: this.http.get<OptionStock[]>(base + '/options/disponibilite', {
        params: { agenceId: this.pickup()!, dateDebut: o.dateDebut, dateFin: o.dateFin },
      }),
    }).subscribe({
      next: ({ catalog, stock }) => {
        const left = new Map(stock.map((s) => [s.code, s.restant]));
        const current = this.quantities();
        // En modification, l'équipement déjà réservé est compté dans le stock : on le garde proposé.
        const keep = this.editing()?.agenceRetraitId === this.pickup();
        const extras = catalog
          .filter((c) => c.actif)
          .map((c) => ({
            ...c,
            max: c.stockLimite
              ? Math.min(
                  c.quantiteMax,
                  Math.max(left.get(c.code) ?? 0, keep ? (current[c.code] ?? 0) : 0),
                )
              : c.quantiteMax,
          }));
        this.quantities.set(
          Object.fromEntries(
            extras.map((x) => [
              x.code,
              x.code === INSURANCE && this.insuranceRequired()
                ? 1
                : Math.min(current[x.code] ?? 0, x.max),
            ]),
          ),
        );
        this.extras.set(extras);
      },
      error: (e) =>
        this.extrasError.set(e.error?.message || 'Les options sont indisponibles pour le moment.'),
    });
  }
  locked(x: Extra) {
    return x.code === INSURANCE && this.insuranceRequired();
  }
  quantity(x: Extra) {
    return x.conducteurRequis ? this.drivers().length : (this.quantities()[x.code] ?? 0);
  }
  change(x: Extra, delta: number) {
    const next = this.quantity(x) + delta;
    if (next < 0 || next > x.max || this.locked(x)) return;
    if (x.conducteurRequis) {
      this.drivers.update((d) =>
        delta > 0
          ? [...d, { nomComplet: '', dateNaissance: '', numeroPermis: '' }]
          : d.slice(0, -1),
      );
    } else {
      this.quantities.update((q) => ({ ...q, [x.code]: next }));
    }
  }
  tooYoung(d: Driver) {
    const start = this.offer()?.dateDebut;
    if (!d.dateNaissance || !start) return false;
    return Number(d.dateNaissance.slice(0, 4)) + MIN_AGE + d.dateNaissance.slice(4) > start;
  }
  /** Ce qu’il faut corriger pour ce conducteur (mêmes règles que le serveur), ou rien. */
  driverProblem(d: Driver) {
    const name = d.nomComplet.trim();
    if (!name) return 'Écrivez le nom du conducteur.';
    if (!/^[\p{L}\p{M} .'’-]+$/u.test(name)) return 'Le nom contient seulement des lettres.';
    if (!d.dateNaissance) return 'Choisissez la date de naissance.';
    if (Number(d.dateNaissance.slice(0, 4)) < Number(this.today().slice(0, 4)) - 100)
      return 'Date de naissance invalide : vérifiez l’année.';
    if (this.tooYoung(d)) return 'Le conducteur doit avoir au moins ' + MIN_AGE + ' ans au départ.';
    if (!/^[\p{L}\p{N} /-]*$/u.test(d.numeroPermis))
      return 'Le numéro de permis contient seulement des lettres et des chiffres.';
    return '';
  }
  get driversValid() {
    return this.drivers().every((d) => !this.driverProblem(d));
  }

  // ---------- 4. Récapitulatif ----------
  agencyName(id: number | null) {
    return this.agencies().find((a) => a.id === id)?.nom ?? 'Agence ' + id;
  }
  readonly carLabel = (id: number) =>
    this.cars().find((c) => c.id === id)?.nom ?? 'Véhicule n° ' + id;
  readonly agencyLabel = (id: number) => this.agencyName(id);
  private body(o: Offer) {
    return {
      clientId: this.clientId(),
      vehiculeId: this.car()!.id,
      agenceRetraitId: this.pickup(),
      agenceRetourId: this.dropoff() ?? this.pickup(),
      dateDebut: o.dateDebut,
      dateFin: o.dateFin,
      prixJournalier: this.price(),
    };
  }
  submit() {
    const o = this.offer();
    const old = this.editing();
    if (!o || !this.reachable(3)) return;
    const options = this.optionLines().map((l) => {
      const drivers = this.extras().find((x) => x.code === l.code)!.conducteurRequis;
      return drivers
        ? { code: l.code, conducteurs: this.drivers() }
        : { code: l.code, quantite: l.quantity };
    });
    const request: Observable<Reservation> = old
      ? this.http.put<Reservation>(base + '/' + old.idReservation, this.body(o))
      : this.http.post<Reservation>(base, this.body(o));
    this.run(
      request.pipe(
        switchMap((r) => {
          const done = { id: r.idReservation, total: r.montantEstime, warning: '' };
          if (!options.length && !old) return of(done);
          return this.http
            .put<ReservationOptions>(base + '/' + r.idReservation + '/options', { options })
            .pipe(
              map((x) => ({ ...done, total: x.montantEstime })),
              // La réservation existe déjà : ne jamais la renvoyer, signaler seulement les options.
              catchError((e) =>
                of({
                  ...done,
                  warning: e.error?.message || 'Le service des options ne répond pas.',
                }),
              ),
            );
        }),
      ),
      (done) => {
        this.step.set(4);
        this.result.set(done);
        this.host.nativeElement.scrollIntoView?.({ behavior: 'smooth', block: 'start' });
        // Déjà visible dans « Mes réservations » pendant que le client envoie son permis.
        this.saved.emit();
      },
    );
  }
  progressed(state: 'licence' | 'refused' | 'contract') {
    this.refused.set(state === 'refused');
    this.step.set(state === 'contract' ? 5 : 4);
  }
  ngOnDestroy() {
    this.calendarRequest?.unsubscribe();
    this.extrasRequest?.unsubscribe();
  }
}
