import { NgTemplateOutlet } from '@angular/common';
import { Component, computed, inject, signal } from '@angular/core';
import { DriveForms } from '../validation';
import { Observable, catchError, forkJoin, of, throwError } from 'rxjs';
import { AgenceResponse } from '../agences/agence.models';
import { Feedback } from '../feedback';
import { FacturationApiService } from '../facturation/facturation-api.service';
import { Car } from '../vehicules/vehicule.models';
import { User } from '../utilisateurs/utilisateur-api.service';
import { Workspace } from '../workspace';
import { AccidentPanel } from './accident-panel';
import { CarCondition } from './car-condition';
import { ContractPanel } from './contract-panel';
import { FinePanel } from './fine-panel';
import { LostPanel } from './lost-panel';
import {
  CatalogOption,
  Contract,
  Late,
  OptionStock,
  Page,
  Reservation,
  SimilarCar,
  Transfer,
  Waiting,
  base,
  frDate,
  frDateTime,
  label,
  money,
  openProposals,
} from './reservation.models';
import { FieldRule } from './field-rule';
import { ReservationIcon } from './reservation-icon';
import { ReservationPicture } from './reservation-picture';

interface Summary {
  chiffreAffaires: { nombreContrats: number; chiffreAffaires: number };
  occupation: {
    tauxOccupationGlobal: number;
    vehicules: { vehiculeId: number; joursLoues: number; tauxOccupation: number }[];
  };
  top5VehiculesRentables: {
    classement: {
      rang: number;
      vehiculeId: number;
      nombreLocations: number;
      chiffreAffaires: number;
    }[];
  };
  dureeLocations: { dureeMoyenneJours: number; pourcentageRetoursEnRetard: number };
  annulations: {
    tauxAnnulation: number;
    fraisAnnulationEncaisses: number;
    parMotif: { motif: string; nombre: number }[];
  };
}
/** Voiture semblable avec son tarif et l'écart avec la voiture demandée. */
interface Candidate extends SimilarCar {
  prix: number | null;
  ecart: number;
}
interface Monthly {
  mois: { mois: number; libelle: string; chiffreAffaires: number }[];
}
interface Fleet {
  agences: {
    agenceId: number;
    vehiculesPresents: number;
    departsPrevus: number;
    retoursPrevus: number;
    statut: string;
  }[];
  suggestions: { agenceSourceId: number; agenceDestinationId: number; nombreVehicules: number }[];
}
type Kind = 'contract' | 'upgrade' | 'departure' | 'return' | 'deposit' | 'confirmation';
interface Action {
  kind: Kind;
  id: number;
  title: string;
  field?: string;
  min?: number;
  run?: () => Observable<unknown>;
  done: string;
}

const tabs = [
  ['bord', 'Tableau de bord'],
  ['reservations', 'Réservations'],
  ['contrats', 'Contrats'],
  ['amendes', 'Amendes'],
  ['objets', 'Objets trouvés'],
  ['options', 'Options et stock'],
  ['attente', 'Liste d’attente'],
  ['flotte', 'Flotte'],
] as const;
type Tab = (typeof tabs)[number][0];

@Component({
  selector: 'app-reservations-admin',
  imports: [
    NgTemplateOutlet,
    ReservationIcon,
    ReservationPicture,
    DriveForms,
    FieldRule,
    Feedback,
    AccidentPanel,
    CarCondition,
    ContractPanel,
    FinePanel,
    LostPanel,
  ],
  templateUrl: './reservations-admin.html',
  styleUrls: ['./reservation-ui.css', './reservations-admin.css'],
})
export class ReservationsAdmin extends Workspace {
  private readonly billing = inject(FacturationApiService);
  readonly tabs = tabs;
  readonly money = money;
  readonly frDate = frDate;
  readonly frDateTime = frDateTime;
  readonly label = label;
  readonly openProposals = openProposals;
  readonly today = new Intl.DateTimeFormat('fr-CA', { timeZone: 'Africa/Tunis' }).format(
    new Date(),
  );
  readonly months = [
    'janv.',
    'févr.',
    'mars',
    'avr.',
    'mai',
    'juin',
    'juil.',
    'août',
    'sept.',
    'oct.',
    'nov.',
    'déc.',
  ];
  readonly reasons = [
    ['PANNE', 'Panne'],
    ['RETARD_RESTITUTION', 'Voiture rendue en retard'],
    ['AUTRE', 'Autre'],
  ];
  debut = this.today.slice(0, 4) + '-01-01';
  fin = this.today;

  tab = signal<Tab>('bord');
  names = signal<Record<number, string>>({});
  cars = signal<Car[]>([]);
  clients = signal<User[]>([]);
  /** Réservation dont le contrat et les détails sont affichés. */
  opened = signal<number | null>(null);
  /** Contrat dont l'état des lieux est affiché. */
  condition = signal<number | null>(null);
  /** Tâches planifiées du serveur (@Scheduled dans reservation-service). */
  readonly tasks = [
    ['waiting', 'Liste d’attente : offrir les voitures libérées', 'toutes les 5 min'],
    ['timer', 'Annuler les demandes non confirmées sous 24 h', 'chaque heure'],
    ['car', 'Remplacer les voitures en panne', 'chaque heure'],
    ['compass', 'Signaler les voitures à déplacer d’urgence', 'à 7 h'],
    ['dates', 'Rappeler les départs du lendemain', 'à 8 h'],
    ['flag', 'Signaler les retours en retard', 'à 9 h'],
  ] as const;
  agencies = signal<AgenceResponse[]>([]);

  summary = signal<Summary | null>(null);
  monthly = signal<Monthly | null>(null);
  late = signal<Late[]>([]);
  reservations = signal<Page<Reservation> | null>(null);
  contracts = signal<Page<Contract> | null>(null);
  options = signal<CatalogOption[]>([]);
  stock = signal<OptionStock[]>([]);
  waits = signal<Waiting[]>([]);
  /** Clients qui attendent une voiture et à qui l'agence peut en proposer une autre. */
  toHandle = computed(
    () => this.waits().filter((w) => w.statut === 'EN_ATTENTE' && !openProposals(w).length).length,
  );
  /** Demande pour laquelle on cherche des voitures semblables. */
  proposing = signal<Waiting | null>(null);
  candidates = signal<Candidate[]>([]);
  picked = signal<number[]>([]);
  fleet = signal<Fleet | null>(null);
  transfers = signal<Transfer[]>([]);

  page = 0;
  status = '';
  client: number | null = null;
  vehicle: number | null = null;
  /** Locations qui touchent la période [from, until]. */
  from = '';
  until = '';
  contractStatus = '';
  contractNumber = '';
  stockAgency: number | null = null;

  action = signal<Action | null>(null);
  value: number | null = null;
  reason = 'PANNE';
  draft: CatalogOption = this.blank();

  peak = computed(() => Math.max(1, ...(this.monthly()?.mois.map((m) => m.chiffreAffaires) ?? [])));

  constructor() {
    super();
    const optional = <T>(request: Observable<T>) => request.pipe(catchError(() => of(null)));
    // Les noms rendent les tableaux lisibles ; sans eux, on affiche les numéros.
    this.run(
      forkJoin({
        cars: optional(this.http.get<Car[]>('/api/vehicules')),
        agencies: optional(this.http.get<AgenceResponse[]>('/api/agences')),
        users: optional(this.http.get<User[]>('/api/users')),
        waits: optional(this.http.get<Waiting[]>(base + '/attente')),
      }),
      (d) => {
        this.cars.set(d.cars ?? []);
        this.names.set(
          Object.fromEntries((d.cars ?? []).map((c) => [c.idVehicule, c.marque + ' ' + c.modele])),
        );
        this.agencies.set(d.agencies ?? []);
        this.waits.set(d.waits ?? []);
        this.clients.set((d.users ?? []).filter((u) => u.role !== 'ADMIN'));
        this.stockAgency = d.agencies?.[0]?.id ?? 1;
        this.load();
      },
    );
  }
  readonly car = (id: number) => this.names()[id] ?? 'Véhicule n° ' + id;
  readonly agency = (id: number) =>
    this.agencies().find((a) => a.id === id)?.nom ?? 'Agence n° ' + id;
  readonly clientName = (id: number) => {
    const u = this.clients().find((c) => c.idUser === id);
    return u ? u.prenom + ' ' + u.nom : 'Client n° ' + id;
  };
  contact(id: number) {
    const u = this.clients().find((c) => c.idUser === id);
    return [u?.email, u?.telephone].filter(Boolean).join(' · ');
  }
  toggle(id: number) {
    this.condition.set(null);
    this.opened.update((o) => (o === id ? null : id));
  }
  inspect(c: Contract) {
    this.opened.set(null);
    this.condition.update((o) => (o === c.idContrat ? null : c.idContrat));
  }

  show(tab: Tab) {
    if (this.busy()) return;
    this.tab.set(tab);
    this.action.set(null);
    this.opened.set(null);
    this.condition.set(null);
    this.proposing.set(null);
    this.page = 0;
    this.load();
  }
  load(page = this.page, message = '') {
    this.page = page;
    switch (this.tab()) {
      case 'bord': {
        const params = { debut: this.debut, fin: this.fin };
        this.run(
          forkJoin({
            summary: this.http.get<Summary>(base + '/statistiques/resume', { params }),
            monthly: this.http.get<Monthly>(base + '/statistiques/chiffre-affaires-mensuel', {
              params: { annee: this.fin.slice(0, 4) },
            }),
            late: this.http.get<Late[]>(base + '/contrats/en-retard'),
          }),
          (d) => {
            this.summary.set(d.summary);
            this.monthly.set(d.monthly);
            this.late.set(d.late);
          },
          message,
        );
        break;
      }
      case 'reservations': {
        const params: Record<string, string | number> = { page, sort: 'dateReservation,desc' };
        if (this.status) params['statut'] = this.status;
        if (this.client) params['clientId'] = this.client;
        if (this.vehicle) params['vehiculeId'] = this.vehicle;
        if (this.from) params['dateDebut'] = this.from;
        if (this.until) params['dateFin'] = this.until;
        this.run(
          this.http.get<Page<Reservation>>(base, { params }),
          (d) => this.reservations.set(d),
          message,
        );
        break;
      }
      case 'contrats': {
        const number = this.contractNumber.trim();
        if (number) {
          this.run(
            this.http
              .get<Contract>(base + '/contrats/numero/' + encodeURIComponent(number))
              .pipe(catchError((e) => (e.status === 404 ? of(null) : throwError(() => e)))),
            (c) =>
              this.contracts.set({
                content: c ? [c] : [],
                totalElements: c ? 1 : 0,
                totalPages: 1,
              }),
            message,
          );
          break;
        }
        const params: Record<string, string | number> = { page, sort: 'idContrat,desc' };
        if (this.contractStatus) params['statut'] = this.contractStatus;
        this.run(
          this.http.get<Page<Contract>>(base + '/contrats', { params }),
          (d) => this.contracts.set(d),
          message,
        );
        break;
      }
      case 'options':
        this.run(
          forkJoin({
            options: this.http.get<CatalogOption[]>(base + '/options/catalogue'),
            stock: this.http.get<OptionStock[]>(base + '/options/disponibilite', {
              params: {
                agenceId: this.stockAgency ?? 1,
                dateDebut: this.today,
                dateFin: this.today,
              },
            }),
          }),
          (d) => {
            this.options.set(d.options);
            this.stock.set(d.stock.filter((s) => s.stockLimite));
          },
          message,
        );
        break;
      case 'attente':
        this.run(this.http.get<Waiting[]>(base + '/attente'), (d) => this.waits.set(d), message);
        break;
      case 'flotte':
        this.run(
          forkJoin({
            fleet: this.http.get<Fleet>(base + '/flotte/agences'),
            transfers: this.http.get<Transfer[]>(base + '/flotte/transferts'),
          }),
          (d) => {
            this.fleet.set(d.fleet);
            this.transfers.set(d.transfers);
          },
          message,
        );
    }
  }
  /** Envoie une modification, puis recharge l'onglet. */
  private send(request: Observable<unknown>, message: string) {
    this.run(request, () => {
      this.action.set(null);
      this.opened.set(null);
      this.proposing.set(null);
      this.load(this.page, message);
    });
  }
  private open(action: Action, value: number | null = null) {
    this.value = value;
    this.action.set(action);
  }
  submit() {
    const a = this.action();
    if (a?.run) this.send(a.run(), a.done);
  }

  // ---------- Réservations ----------
  confirm(r: Reservation) {
    this.send(
      this.http.patch(base + '/' + r.idReservation + '/confirmation', {}),
      'Réservation n° ' + r.idReservation + ' confirmée. Vous pouvez établir le contrat.',
    );
  }
  /** Affiche le contrat, ou demande la caution s'il n'existe pas encore. */
  establish(r: Reservation) {
    this.run(
      this.http
        .get<Contract>(base + '/' + r.idReservation + '/contrat')
        .pipe(catchError((e) => (e.status === 404 ? of(null) : throwError(() => e)))),
      (c) => (c ? this.opened.set(r.idReservation) : this.askDeposit(r)),
    );
  }
  private askDeposit(r: Reservation) {
    this.open(
      {
        kind: 'contract',
        id: r.idReservation,
        title: 'Établir le contrat de la réservation n° ' + r.idReservation,
        field: 'Caution (DT)',
        min: 0,
        run: () =>
          this.http.post(base + '/contrats', {
            reservationId: r.idReservation,
            caution: this.value,
          }),
        done: 'Contrat établi. Le client peut le signer.',
      },
      500,
    );
  }
  upgrade(r: Reservation) {
    this.open({
      kind: 'upgrade',
      id: r.idReservation,
      title: 'Remplacer la voiture de la réservation n° ' + r.idReservation,
      run: () =>
        this.http.post(
          base + '/' + r.idReservation + '/surclassement',
          {},
          {
            params: { motif: this.reason },
          },
        ),
      done: 'Voiture remplacée au même prix.',
    });
  }
  private ask(id: number, title: string, run: () => Observable<unknown>, done: string) {
    this.open({ kind: 'confirmation', id, title, run, done });
  }
  cancel(r: Reservation) {
    this.ask(
      r.idReservation,
      'Annuler la réservation n° ' +
        r.idReservation +
        ' ? Des frais de 20 % s’appliquent à moins de 48 h du départ.',
      () => this.http.patch(base + '/' + r.idReservation + '/annulation', {}),
      'Réservation annulée.',
    );
  }
  remove(r: Reservation) {
    this.ask(
      r.idReservation,
      'Supprimer définitivement la réservation n° ' + r.idReservation + ' ?',
      () => this.http.delete(base + '/' + r.idReservation),
      'Réservation supprimée.',
    );
  }

  // ---------- Contrats ----------
  departure(c: Contract) {
    this.open({
      kind: 'departure',
      id: c.idContrat,
      title: 'Départ de la voiture · ' + c.numeroContrat,
      field: 'Kilométrage au départ',
      min: 0,
      run: () =>
        this.http.patch(base + '/contrats/' + c.idContrat + '/depart', {
          kilometrageDepart: this.value,
        }),
      done: 'Départ enregistré.',
    });
  }
  comeBack(c: Contract) {
    this.open(
      {
        kind: 'return',
        id: c.idContrat,
        title: 'Retour de la voiture · ' + c.numeroContrat,
        field: 'Kilométrage au retour',
        min: c.kilometrageDepart ?? 0,
        run: () =>
          this.http.patch(base + '/contrats/' + c.idContrat + '/retour', {
            kilometrageRetour: this.value,
          }),
        done: 'Retour enregistré, contrat terminé.',
      },
      c.kilometrageDepart,
    );
  }
  deposit(c: Contract) {
    this.open(
      {
        kind: 'deposit',
        id: c.idContrat,
        title: 'Modifier la caution · ' + c.numeroContrat,
        field: 'Caution (DT)',
        min: 0,
        run: () =>
          this.http.patch(base + '/contrats/' + c.idContrat + '/caution', { caution: this.value }),
        done: 'Caution modifiée.',
      },
      c.caution,
    );
  }
  terminate(c: Contract) {
    this.ask(
      c.idContrat,
      'Résilier le contrat ' + c.numeroContrat + ' ? La réservation sera annulée.',
      () => this.http.patch(base + '/contrats/' + c.idContrat + '/resiliation', {}),
      'Contrat résilié.',
    );
  }
  removeContract(c: Contract) {
    this.ask(
      c.idContrat,
      'Supprimer définitivement le contrat ' + c.numeroContrat + ' ?',
      () => this.http.delete(base + '/contrats/' + c.idContrat),
      'Contrat supprimé.',
    );
  }
  pdf(c: Contract) {
    this.run(
      this.http.get(base + '/contrats/' + c.idContrat + '/pdf', { responseType: 'blob' }),
      (blob) => {
        const link = document.createElement('a');
        link.href = URL.createObjectURL(blob);
        link.download = c.numeroContrat + '.pdf';
        link.click();
        setTimeout(() => URL.revokeObjectURL(link.href), 1000);
      },
    );
  }

  // ---------- Options et stock ----------
  private blank(): CatalogOption {
    return {
      code: '',
      libelle: '',
      prixJournalier: 5,
      plafond: null,
      quantiteMax: 1,
      stockLimite: true,
      conducteurRequis: false,
      actif: true,
    };
  }
  save(o: CatalogOption) {
    const { code, ...body } = o;
    this.send(
      this.http.put(base + '/options/catalogue/' + encodeURIComponent(code.trim()), body),
      'Option « ' + o.libelle + ' » enregistrée.',
    );
  }
  add() {
    this.save(this.draft);
    this.draft = this.blank();
  }
  saveStock(s: OptionStock) {
    this.send(
      this.http.put(base + '/options/stock/' + this.stockAgency + '/' + s.code, {
        quantite: s.stock,
      }),
      'Stock de « ' + s.libelle + ' » enregistré.',
    );
  }

  // ---------- Liste d'attente et flotte ----------
  process() {
    this.run(
      this.http.post<{ offresEnvoyees: number; offresExpirees: number }>(
        base + '/attente/traitement',
        {},
      ),
      (r) =>
        this.load(
          0,
          r.offresEnvoyees + ' offre(s) envoyée(s), ' + r.offresExpirees + ' offre(s) expirée(s).',
        ),
    );
  }
  /** Cherche les voitures libres aux dates du client, avec leur tarif. */
  propose(w: Waiting) {
    if (this.proposing()?.idDemande === w.idDemande) {
      this.proposing.set(null);
      return;
    }
    this.proposing.set(null);
    this.run(
      forkJoin({
        cars: this.http.get<SimilarCar[]>(
          base + '/attente/' + w.idDemande + '/voitures-semblables',
        ),
        rates: this.billing.vehicles(),
      }),
      ({ cars, rates }) => {
        const prices = new Map(rates.map((r) => [r.id, r.prix]));
        this.candidates.set(
          cars
            .map((c) => {
              const prix = prices.get('vehicule-' + c.vehiculeId) ?? null;
              return { ...c, prix, ecart: prix == null ? Infinity : prix - w.prixJournalier };
            })
            // Même catégorie d'abord, puis le prix le plus proche de la demande.
            .sort(
              (a, b) =>
                Number(b.memeCategorie) - Number(a.memeCategorie) ||
                Math.abs(a.ecart) - Math.abs(b.ecart),
            ),
        );
        this.picked.set([]);
        this.proposing.set(w);
      },
    );
  }
  pick(id: number) {
    this.picked.update((p) => (p.includes(id) ? p.filter((x) => x !== id) : [...p, id]));
  }
  sendProposals(w: Waiting) {
    const voitures = this.candidates()
      .filter((c) => this.picked().includes(c.vehiculeId))
      .map((c) => ({ vehiculeId: c.vehiculeId, prixJournalier: c.prix }));
    this.send(
      this.http.post(base + '/attente/' + w.idDemande + '/propositions', { voitures }),
      voitures.length +
        ' voiture(s) proposée(s) à ' +
        this.clientName(w.clientId) +
        '. La demande reste en attente jusqu’à sa réponse.',
    );
  }
  /** Ce que l'agence doit savoir sur la demande : réponse attendue, refusée, sans réponse. */
  waitState(w: Waiting) {
    const open = openProposals(w);
    if (w.statut === 'OFFRE_ENVOYEE') return 'Offre envoyée';
    if (open.length)
      return (
        open.length + ' voiture(s) proposée(s), réponse avant ' + open[0].expireA.slice(11, 16)
      );
    const last = w.propositions?.at(-1);
    if (w.statut === 'EN_ATTENTE' && last?.statut === 'REFUSEE')
      return 'En attente · propositions refusées';
    if (w.statut === 'EN_ATTENTE' && last?.statut === 'EXPIREE')
      return 'En attente · propositions sans réponse';
    const chosen = w.propositions?.find((p) => p.statut === 'ACCEPTEE');
    if (chosen) return 'Acceptée : ' + this.car(chosen.vehiculeId);
    return label(w.statut);
  }
  leave(w: Waiting) {
    this.ask(
      w.idDemande,
      'Retirer ' + this.clientName(w.clientId) + ' de la liste d’attente ?',
      () => this.http.delete(base + '/attente/' + w.idDemande),
      'Demande retirée.',
    );
  }
  check() {
    this.run(
      this.http.post<{ reservationsReaffectees: number }>(base + '/surclassement/controle', {}),
      (r) =>
        this.load(
          0,
          r.reservationsReaffectees + ' réservation(s) avec une voiture en panne réaffectée(s).',
        ),
    );
  }
}
