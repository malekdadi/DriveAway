import { Component, computed, signal } from '@angular/core';
import { DriveForms } from '../validation';
import { forkJoin } from 'rxjs';
import { Feedback } from '../feedback';
import { Workspace } from '../workspace';

interface Piece {
  reference: string;
  designation: string;
  quantite: number;
  prixUnitaire: number;
}

interface Intervention {
  id?: number;
  vehiculeId: number | null;
  type: string;
  statut: string;
  kilometrage: number | null;
  garageNom: string;
  dateIntervention: string;
  coutTotal: number | null;
  pieces: Piece[];
}

interface Immobilisation {
  id: number;
  vehiculeId: number;
  interventionId?: number | null;
  motif: string;
  statut: string;
  dateDebut: string;
  dateFinPrevue: string | null;
}

interface Dashboard {
  totalInterventions: number;
  interventionsPlanifiees: number;
  interventionsEnCours: number;
  interventionsTerminees: number;
  vehiculesImmobilises: number;
  coutTotalGlobal: number;
}

interface Tco {
  vehiculeId: number;
  totalCoutEntretien: number;
  nombreInterventions: number;
  seuilReforme: number;
  seuilReformeAtteint: boolean;
  recommandation: string;
}

interface Garage {
  nomGarage: string;
  adresse: string;
  distanceKm: number;
  dureeMinutes: number;
}

interface MaintenancePlan {
  id?: number;
  vehiculeId: number;
  operation: string;
  frequenceKm: number | null;
  frequenceMois: number | null;
  dernierKm: number | null;
  derniereDate: string | null;
  nextKm: number | null;
  nextDate: string | null;
  responsable: string;
  active: boolean;
}

interface MaintenanceAlert {
  id: number;
  vehiculeId: number;
  operation: string;
  typeAlerte: string;
  priorite: string;
  message: string;
  currentKm: number | null;
  nextKm: number | null;
  retardKm: number | null;
  resolved: boolean;
}

interface Quote {
  id?: number;
  interventionId: number;
  garageNom: string;
  prixPieces: number;
  mainOeuvre: number;
  prixTotal: number;
  delaiJours: number;
  garantieMois: number;
  qualiteGarage: number;
  selected: boolean;
}

interface HealthHistory {
  vehiculeId: number;
  score: number;
  status: string;
  estimated: boolean;
  tco: number;
  lastIntervention: Intervention | null;
  interventions: Intervention[];
  immobilisations: Immobilisation[];
  alerts: MaintenanceAlert[];
}

interface Page<T> {
  content: T[];
}

interface LeafletMap {
  setView(coords: [number, number], zoom: number): LeafletMap;
  remove(): void;
}
interface LeafletLayer { addTo(map: LeafletMap): LeafletLayer; }
interface LeafletMarker { bindPopup(html: string | HTMLElement): LeafletMarker; addTo(map: LeafletMap): LeafletMarker; }
interface LeafletApi {
  map(id: string | HTMLElement): LeafletMap;
  tileLayer(url: string, options?: { attribution?: string }): LeafletLayer;
  marker(coords: [number, number]): LeafletMarker;
}
declare global { interface Window { L?: LeafletApi; } }

@Component({
  selector: 'app-maintenance-admin',
  imports: [Feedback, DriveForms],
  templateUrl: './maintenance-admin.html',
})
export class MaintenanceAdmin extends Workspace {
  private readonly base = '/api/maintenance/';
  readonly interventions = signal<Intervention[]>([]);
  readonly holds = signal<Immobilisation[]>([]);
  readonly dashboard = signal<Dashboard | null>(null);
  readonly garages = signal<Garage[]>([]);
  readonly tco = signal<Tco | null>(null);
  readonly plans = signal<MaintenancePlan[]>([]);
  readonly alerts = signal<MaintenanceAlert[]>([]);
  readonly quotes = signal<Quote[]>([]);
  readonly health = signal<HealthHistory | null>(null);
  readonly recommendedQuote = signal<Quote | null>(null);
  readonly active = computed(() => this.holds().filter((h) => h.statut === 'ACTIVE'));
  readonly types = ['PREVENTIVE', 'CURATIVE', 'CORRECTIVE', 'VIDANGE', 'FREINS', 'PNEUS', 'MOTEUR'];
  readonly statuses = ['PLANIFIEE', 'EN_COURS', 'TERMINEE', 'ANNULEE'];
  readonly tab = signal<'interventions' | 'immobilisations' | 'tco' | 'plans' | 'history' | 'quotes' | 'reports'>('interventions');
  readonly filterVehicle = signal<number | null>(null);
  readonly filterStatus = signal('');
  readonly filterType = signal('');
  readonly tcoVehicle = signal<number | null>(null);
  readonly historyVehicle = signal<number | null>(null);
  readonly quoteIntervention = signal<number | null>(null);
  readonly reportIntervention = signal<number | null>(null);
  readonly reportFormat = signal<'pdf' | 'doc' | 'txt' | 'csv'>('pdf');
  readonly qrPreview = signal('');
  planDraft: MaintenancePlan = { vehiculeId: 1, operation: 'VIDANGE', frequenceKm: 10000, frequenceMois: 12, dernierKm: 0, derniereDate: '', nextKm: null, nextDate: null, responsable: '', active: true };
  quoteDraft: Quote = { interventionId: 1, garageNom: '', prixPieces: 0, mainOeuvre: 0, prixTotal: 0, delaiJours: 1, garantieMois: 0, qualiteGarage: 4, selected: false };
  draft = this.blank();
  hold = { vehiculeId: null as number | null, motif: '', dateFinPrevue: '' };

  constructor() {
    super();
    this.load();
  }

  blank(): Intervention {
    return {
      vehiculeId: null,
      type: 'PREVENTIVE',
      statut: 'PLANIFIEE',
      dateIntervention: '',
      kilometrage: null,
      coutTotal: null,
      garageNom: '',
      pieces: [],
    };
  }

  load() {
    this.run(
      forkJoin({
        dashboard: this.http.get<Dashboard>(this.base + 'interventions/dashboard'),
        jobs: this.http.get<Intervention[]>(this.base + 'interventions'),
        holds: this.http.get<Immobilisation[]>(this.base + 'immobilisations'),
        garages: this.http.get<Garage[]>(this.base + 'interventions/garages-proches'),
        plans: this.http.get<MaintenancePlan[]>(this.base + 'plans'),
        alerts: this.http.get<MaintenanceAlert[]>(this.base + 'alerts'),
      }),
      (d) => {
        this.dashboard.set(d.dashboard);
        this.interventions.set(d.jobs);
        this.holds.set(d.holds);
        this.garages.set(d.garages);
        this.plans.set(d.plans);
        this.alerts.set(d.alerts);
        if (!d.jobs.some((job) => job.id === this.reportIntervention())) {
          this.reportIntervention.set(d.jobs.find((job) => job.id)?.id ?? null);
        }
      },
    );
  }

  applyFilters() {
    const params: Record<string, string> = { page: '0', size: '100' };
    if (this.filterVehicle()) params['vehiculeId'] = String(this.filterVehicle());
    if (this.filterStatus()) params['statut'] = this.filterStatus();
    if (this.filterType()) params['type'] = this.filterType();
    this.run(
      this.http.get<Page<Intervention>>(this.base + 'interventions/recherche', { params }),
      (page) => this.interventions.set(page.content),
    );
  }

  resetFilters() {
    this.filterVehicle.set(null);
    this.filterStatus.set('');
    this.filterType.set('');
    this.load();
  }

  edit(row: Intervention) {
    this.draft = structuredClone(row);
  }

  save() {
    const { id, pieces, ...fields } = this.draft;
    const url = this.base + 'interventions';
    const body = { ...fields, dateIntervention: fields.dateIntervention || undefined };
    this.run(
      id
        ? this.http.patch(url + '/' + id, body)
        : this.http.post(url, { ...body, pieces }),
      () => {
        this.draft = this.blank();
        this.load();
      },
      'Intervention enregistrée.',
    );
  }

  changeStatus(row: Intervention, statut: string) {
    if (!row.id) return;
    this.run(
      this.http.patch(this.base + 'interventions/' + row.id, { statut }),
      () => this.load(),
      'Statut mis à jour.',
    );
  }

  immobilise() {
    this.run(
      this.http.post(this.base + 'immobilisations', {
        ...this.hold,
        dateFinPrevue: this.hold.dateFinPrevue || undefined,
      }),
      () => {
        this.hold = { vehiculeId: null, motif: '', dateFinPrevue: '' };
        this.load();
      },
      'Immobilisation enregistrée.',
    );
  }

  release(row: Immobilisation) {
    if (confirm('Remettre en circulation le véhicule ' + row.vehiculeId + ' ?')) {
      this.run(
        this.http.patch(this.base + 'immobilisations/' + row.id + '/lever', {}),
        () => this.load(),
        'Immobilisation levée.',
      );
    }
  }

  remove(kind: string, id: number) {
    if (confirm('Supprimer définitivement la fiche n° ' + id + ' ?')) {
      this.run(
        this.http.delete(this.base + kind + '/' + id),
        () => {
          if (kind === 'interventions' && id === this.draft.id) this.draft = this.blank();
          this.load();
        },
        'Fiche supprimée.',
      );
    }
  }

  calculateTco() {
    const id = this.tcoVehicle();
    if (!id) return;
    this.run(
      this.http.get<Tco>(this.base + 'interventions/tco/' + id),
      (result) => this.tco.set(result),
    );
  }

  openTco() {
    this.tab.set('tco');
    setTimeout(() => this.initMap(), 0);
  }
  openPlans() {
    this.tab.set('plans');
  }
  openHistory() {
    this.tab.set('history');
  }
  openQuotes() {
    this.tab.set('quotes');
  }
  openReports() {
    this.tab.set('reports');
    if (!this.reportIntervention()) {
      this.reportIntervention.set(this.interventions().find((job) => job.id)?.id ?? null);
    }
  }

  scanAlerts() {
    this.run(this.http.post(this.base + 'alerts/scan', {}), () => this.load(), 'Alertes vérifiées.');
  }
  resolveAlert(alert: MaintenanceAlert) {
    this.run(this.http.patch(this.base + 'alerts/' + alert.id + '/resolve', {}), () => this.load(), 'Alerte résolue.');
  }
  savePlan() {
    const request = this.planDraft.id
      ? this.http.patch(this.base + 'plans/' + this.planDraft.id, this.planDraft)
      : this.http.post(this.base + 'plans', this.planDraft);
    this.run(
      forkJoin({
        save: request,
        scan: this.http.post(this.base + 'alerts/scan', {}),
      }),
      () => this.load(),
      'Plan enregistré. Alertes vérifiées.',
    );
  }
  deletePlan(id: number) {
    this.run(this.http.delete(this.base + 'plans/' + id), () => this.load(), 'Plan supprimé.');
  }
  loadHealth() {
    const id = this.historyVehicle();
    if (!id) return;
    this.run(this.http.get<HealthHistory>(this.base + 'vehicles/' + id + '/health-history'), (v) => this.health.set(v));
  }
  loadQuotes() {
    const id = this.quoteIntervention();
    if (!id) return;
    this.run(this.http.get<Quote[]>(this.base + 'interventions/' + id + '/quotes'), (v) => this.quotes.set(v));
  }
  saveQuote() {
    const id = this.quoteIntervention();
    if (!id) return;
    this.quoteDraft.interventionId = id;
    this.run(this.http.post(this.base + 'interventions/' + id + '/quotes', this.quoteDraft), () => this.loadQuotes(), 'Devis enregistré.');
  }
  recommendQuote() {
    const id = this.quoteIntervention();
    if (!id) return;
    const list = this.quotes();
    const best = list.reduce<Quote | null>((current, quote) => {
      const score = (quote.prixTotal ? -quote.prixTotal * .4 : 0)
        + (quote.delaiJours ? -quote.delaiJours * .25 : 0)
        + (quote.qualiteGarage || 0) * .25
        + (quote.garantieMois || 0) * .1;
      const currentScore = current ? (current.prixTotal ? -current.prixTotal * .4 : 0)
        + (current.delaiJours ? -current.delaiJours * .25 : 0)
        + (current.qualiteGarage || 0) * .25
        + (current.garantieMois || 0) * .1 : -Infinity;
      return score > currentScore ? quote : current;
    }, null);
    this.recommendedQuote.set(best);
    if (best) this.success.set('Devis recommandé : ' + best.garageNom);
  }
  selectQuote(quote: Quote) {
    if (!quote.id) return;
    this.run(this.http.patch(this.base + 'quotes/' + quote.id + '/select', {}), () => this.loadQuotes(), 'Devis sélectionné.');
  }
  reportUrl(id: number, format: 'pdf' | 'doc' | 'txt' | 'csv') {
    return this.base + 'interventions/' + id + '/repair-order.' + format;
  }
  reportDownloadUrl() {
    const id = this.reportIntervention();
    return id ? this.reportUrl(id, this.reportFormat()) : '';
  }
  qrUrl(id: number) { return this.base + 'vehicles/' + id + '/qr'; }
  openQr(event: Event, id: number) {
    event.preventDefault();
    this.run(
      this.http.get(this.qrUrl(id), { responseType: 'blob' }),
      (blob) => {
        const reader = new FileReader();
        reader.onload = () => this.qrPreview.set(typeof reader.result === 'string' ? reader.result : '');
        reader.readAsDataURL(blob);
      },
      'QR Code du véhicule #' + id + ' chargé.',
    );
  }
  initMap() {
    if (this.mapInstance) return;
    const draw = () => {
      const L = window.L;
      if (!L) return;
      const map = L.map('garage-map').setView([36.8, 10.18], 10);
      this.mapInstance = map;
      L.tileLayer('https://{s}.tile.openstreetmap.org/{z}/{x}/{y}.png').addTo(map);
      const coords: Record<string, [number, number]> = {
        'Garage Express Charguia': [36.846,10.195],
        'Auto Service La Marsa': [36.878,10.325],
        'Centre Mécanique Ariana': [36.866,10.193],
        'Garage Mégauto': [36.824,10.188],
      };
      this.garages().forEach((g) => {
        const coord = coords[g.nomGarage] ?? [36.8,10.18];
        L.marker(coord).bindPopup('<b>' + g.nomGarage + '</b><br>' + g.adresse).addTo(map);
      });
    };
    if (window.L) draw();
    else {
      const css = document.createElement('link');
      css.rel = 'stylesheet'; css.href = 'https://unpkg.com/leaflet@1.9.4/dist/leaflet.css'; document.head.appendChild(css);
      const script = document.createElement('script');
      script.src = 'https://unpkg.com/leaflet@1.9.4/dist/leaflet.js'; script.onload = draw; document.head.appendChild(script);
    }
  }
  private mapInstance?: LeafletMap;
}
