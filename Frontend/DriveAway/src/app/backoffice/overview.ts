import { HttpErrorResponse } from '@angular/common/http';
import { Component, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { catchError, forkJoin, map, Observable, of } from 'rxjs';
import { Feedback } from '../feedback';
import { base, Page, Reservation } from '../reservations/reservation.models';
import { DriveForms } from '../validation';
import { Car, Category } from '../vehicules/vehicule.models';
import { Workspace } from '../workspace';

interface LoadResult<T> {
  data: T | null;
  error: string;
}

interface Annual {
  annee: number;
  chiffreAffairesTotal: number;
  nombreContrats: number;
  mois: { mois: number; libelle: string; chiffreAffaires: number; nombreContrats: number }[];
}

interface AgenceStats {
  totalAgences: number;
  agencesActives: number;
  totalPointsRetrait: number;
  pointsActifs?: number;
  pointsRetraitActifs?: number;
  capaciteTotaleActive?: number;
  capaciteTotaleParc?: number;
}

interface BillingStats {
  factures: number;
  reglees: number;
  total: number;
  cautions: number;
  solde: number;
}

interface MaintenanceDash {
  totalInterventions: number;
  interventionsPlanifiees: number;
  interventionsEnCours: number;
  interventionsTerminees: number;
  vehiculesImmobilises: number;
  coutTotalGlobal: number;
}

interface NotificationStats {
  total: number;
  nonLues: number;
  storageBackend: string;
}

interface UserRecord {
  idUser: number;
  statut: string;
  role: string;
}

export interface MicroserviceCircle {
  name: string;
  subtitle: string;
  tab: string;
  percent: number;
  centerLabel: string;
  accent: string;
  online: boolean;
  fields: { label: string; value: string }[];
}

@Component({
  selector: 'app-overview',
  imports: [DriveForms, RouterLink, Feedback],
  templateUrl: './overview.html',
})
export class Overview extends Workspace {
  year = new Date().getFullYear();
  report = signal<Annual | null>(null);
  pending = signal<Page<Reservation> | null>(null);
  fleet = signal<Car[]>([]);
  serviceCircles = signal<MicroserviceCircle[]>([]);
  reportError = signal('');
  fleetError = signal('');
  pendingError = signal('');
  peak = 1;
  breakdown: { label: string; count: number }[] = [];
  constructor() {
    super();
    this.load();
  }
  load() {
    this.run(
      forkJoin({
        annual: this.capture(
          this.http.get<Annual>(base + '/statistiques/chiffre-affaires-mensuel', {
            params: { annee: this.year },
          }),
        ),
        fleet: this.capture(this.http.get<Car[]>('/api/vehicules')),
        categories: this.capture(this.http.get<Category[]>('/api/categories')),
        pending: this.capture(
          this.http.get<Page<Reservation>>(base, {
            params: { statut: 'EN_ATTENTE', page: 0 },
          }),
        ),
        allReservations: this.capture(
          this.http.get<Page<Reservation>>(base, { params: { page: 0, size: 100 } }),
        ),
        agences: this.capture(this.http.get<AgenceStats>('/api/agences/statistiques')),
        billing: this.capture(this.http.get<BillingStats>('/api/factures/stats')),
        maintenance: this.capture(this.http.get<MaintenanceDash>('/api/maintenance/interventions/dashboard')),
        users: this.capture(this.http.get<UserRecord[]>('/api/users')),
        notifications: this.capture(this.http.get<NotificationStats>('/api/notifications/stats')),
      }),
      (results) => {
        this.report.set(results.annual.data);
        this.fleet.set(results.fleet.data ?? []);
        this.pending.set(results.pending.data);
        this.reportError.set(results.annual.error);
        this.fleetError.set(results.fleet.error);
        this.pendingError.set(results.pending.error);
        this.peak = Math.max(1, ...(results.annual.data?.mois.map((m) => m.chiffreAffaires) ?? []));
        const cars = results.fleet.data ?? [];
        this.breakdown = [...new Set(cars.map((c) => c.statut))].map((label) => ({
          label,
          count: cars.filter((c) => c.statut === label).length,
        }));
        this.serviceCircles.set(this.buildCircles(results));
      },
    );
  }

  private pct(num: number, den: number): number {
    if (!den || den <= 0) return 0;
    return Math.min(100, Math.max(0, Math.round((num * 100) / den)));
  }

  private buildCircles(results: {
    annual: LoadResult<Annual>;
    fleet: LoadResult<Car[]>;
    categories: LoadResult<Category[]>;
    pending: LoadResult<Page<Reservation>>;
    allReservations: LoadResult<Page<Reservation>>;
    agences: LoadResult<AgenceStats>;
    billing: LoadResult<BillingStats>;
    maintenance: LoadResult<MaintenanceDash>;
    users: LoadResult<UserRecord[]>;
    notifications: LoadResult<NotificationStats>;
  }): MicroserviceCircle[] {
    const cars = results.fleet.data ?? [];
    const availCars = cars.filter((c) => c.statut === 'DISPONIBLE').length;
    const rentedCars = cars.filter((c) => c.statut === 'LOUE').length;
    const maintCars = cars.filter((c) => c.statut === 'EN_MAINTENANCE').length;
    const cats = results.categories.data?.length ?? 0;

    const ag = results.agences.data;
    const agPointsActifs = ag ? (ag.pointsActifs ?? ag.pointsRetraitActifs ?? 0) : 0;
    const agCapaciteParc = ag ? (ag.capaciteTotaleActive ?? ag.capaciteTotaleParc ?? 0) : 0;
    const resRows = results.allReservations.data?.content ?? [];
    const confirmedOrDone = resRows.filter(
      (r) => r.statut === 'CONFIRMEE' || r.statut === 'TERMINEE',
    ).length;
    const resTotal = results.allReservations.data?.totalElements ?? resRows.length;
    const pendingCount = results.pending.data?.totalElements ?? 0;

    const bill = results.billing.data;
    const mnt = results.maintenance.data;
    const users = results.users.data ?? [];
    const activeUsers = users.filter((u) => u.statut === 'ACTIVE').length;
    const blockedUsers = users.filter((u) => u.statut === 'BLOCKED').length;
    const notif = results.notifications.data;
    const readNotifs = notif ? Math.max(0, notif.total - notif.nonLues) : 0;

    return [
      {
        name: 'Véhicules',
        subtitle: 'Port 8087 · H2',
        tab: 'vehicules',
        percent: this.pct(availCars, cars.length),
        centerLabel: `${this.pct(availCars, cars.length)}%`,
        accent: '#ed1745',
        online: !results.fleet.error,
        fields: [
          { label: 'Total flotte', value: String(cars.length) },
          { label: 'Disponibles', value: String(availCars) },
          { label: 'Loués / Maint.', value: `${rentedCars} / ${maintCars}` },
          { label: 'Catégories', value: String(cats) },
        ],
      },
      {
        name: 'Agences',
        subtitle: 'Port 8085 · H2',
        tab: 'agences',
        percent: ag ? this.pct(ag.agencesActives, ag.totalAgences) : 0,
        centerLabel: ag ? `${this.pct(ag.agencesActives, ag.totalAgences)}%` : '—',
        accent: '#22c55e',
        online: !!ag,
        fields: [
          { label: 'Actives', value: ag ? `${ag.agencesActives}/${ag.totalAgences}` : '—' },
          { label: 'Points actifs', value: ag ? `${agPointsActifs}/${ag.totalPointsRetrait}` : '—' },
          { label: 'Capacité parc', value: ag ? `${agCapaciteParc} pl.` : '—' },
        ],
      },
      {
        name: 'Réservations',
        subtitle: 'Port 8082 · MySQL',
        tab: 'reservations',
        percent: this.pct(confirmedOrDone, resTotal),
        centerLabel: !results.allReservations.error ? `${this.pct(confirmedOrDone, resTotal)}%` : '—',
        accent: '#38bdf8',
        online: !results.allReservations.error,
        fields: [
          { label: 'Total dossiers', value: String(resTotal) },
          { label: 'Confirm./Term.', value: String(confirmedOrDone) },
          { label: 'En attente', value: String(pendingCount) },
          {
            label: 'CA annuel',
            value: results.annual.data ? `${results.annual.data.chiffreAffairesTotal} DT` : '—',
          },
        ],
      },
      {
        name: 'Facturation',
        subtitle: 'Port 8083 · MySQL',
        tab: 'facturation',
        percent: bill ? this.pct(bill.reglees, bill.factures) : 0,
        centerLabel: bill ? `${this.pct(bill.reglees, bill.factures)}%` : '—',
        accent: '#f59e0b',
        online: !!bill,
        fields: [
          { label: 'Factures réglées', value: bill ? `${bill.reglees}/${bill.factures}` : '—' },
          { label: 'Total facturé', value: bill ? `${bill.total} DT` : '—' },
          { label: 'Solde dû', value: bill ? `${bill.solde} DT` : '—' },
          { label: 'Cautions', value: bill ? `${bill.cautions} DT` : '—' },
        ],
      },
      {
        name: 'Maintenance',
        subtitle: 'Port 8086 · H2',
        tab: 'maintenance',
        percent: mnt ? this.pct(mnt.interventionsTerminees, mnt.totalInterventions) : 0,
        centerLabel: mnt ? `${this.pct(mnt.interventionsTerminees, mnt.totalInterventions)}%` : '—',
        accent: '#a855f7',
        online: !!mnt,
        fields: [
          { label: 'Interventions', value: mnt ? String(mnt.totalInterventions) : '—' },
          { label: 'En cours', value: mnt ? String(mnt.interventionsEnCours) : '—' },
          { label: 'Immobilisés', value: mnt ? String(mnt.vehiculesImmobilises) : '—' },
          { label: 'Coût global', value: mnt ? `${mnt.coutTotalGlobal} DT` : '—' },
        ],
      },
      {
        name: 'Utilisateurs',
        subtitle: 'Port 8081 · H2',
        tab: 'utilisateurs',
        percent: this.pct(activeUsers, users.length),
        centerLabel: !results.users.error ? `${this.pct(activeUsers, users.length)}%` : '—',
        accent: '#14b8a6',
        online: !results.users.error,
        fields: [
          { label: 'Comptes', value: String(users.length) },
          { label: 'Actifs', value: String(activeUsers) },
          { label: 'Bloqués', value: String(blockedUsers) },
        ],
      },
      {
        name: 'Notifications',
        subtitle: 'Port 8088 · MongoDB',
        tab: 'gateway',
        percent: notif ? this.pct(readNotifs, notif.total) : 0,
        centerLabel: notif ? `${this.pct(readNotifs, notif.total)}%` : '—',
        accent: '#ec4899',
        online: !!notif,
        fields: [
          { label: 'Total', value: notif ? String(notif.total) : '—' },
          { label: 'Non lues', value: notif ? String(notif.nonLues) : '—' },
          { label: 'Stockage', value: notif ? notif.storageBackend : '—' },
        ],
      },
    ];
  }

  private capture<T>(request: Observable<T>): Observable<LoadResult<T>> {
    return request.pipe(
      map((data): LoadResult<T> => ({ data, error: '' })),
      catchError((error: unknown) =>
        of<LoadResult<T>>({
          data: null,
          error:
            error instanceof HttpErrorResponse
              ? error.status === 0
                ? 'Connexion réseau impossible. Vérifiez le proxy et le service API.'
                : `HTTP ${error.status}${error.statusText ? ` · ${error.statusText}` : ''}`
              : error instanceof Error
                ? error.message
                : 'Erreur inconnue.',
        }),
      ),
    );
  }
}
