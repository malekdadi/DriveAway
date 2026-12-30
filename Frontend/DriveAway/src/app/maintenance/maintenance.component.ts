import { DatePipe, DecimalPipe } from '@angular/common';
import { HttpErrorResponse } from '@angular/common/http';
import { ChangeDetectorRef, Component, OnDestroy, OnInit, inject } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute } from '@angular/router';
import { firstValueFrom, forkJoin, Observable, of } from 'rxjs';
import { catchError } from 'rxjs/operators';
import {
  AGENCY_TUNIS_COORDS,
  CalendarDay,
  GARAGE_EXTRA,
  GarageDistance,
  Immobilisation,
  Intervention,
  InterventionRequest,
  MaintenanceAlert,
  MaintenanceDashboard,
  MaintenancePlan,
  MaintenanceQuote,
  MaintenanceSection,
  PieceRechange,
  PrioriteAlerte,
  STATUTS_INTERVENTION,
  SparePartStock,
  StatutImmobilisation,
  StatutIntervention,
  StockMovement,
  TYPES_INTERVENTION,
  TcoVehicule,
  TypeIntervention,
  VEHICLE_LABELS,
  VehicleHealth,
  WeatherSnapshot,
} from './maintenance.models';
import { MaintenanceService, OpenStreetMapGarage } from './maintenance.service';

const STORAGE_KEY_PLANS = 'driveaway-maint-plans-v1';
const STORAGE_KEY_STOCK = 'driveaway-maint-stock-v1';
const STORAGE_KEY_MOVES = 'driveaway-maint-moves-v1';
const STORAGE_KEY_QUOTES = 'driveaway-maint-quotes-v1';
const STORAGE_KEY_RESOLVED = 'driveaway-maint-resolved-alerts-v1';
const LOCAL_DEMO_DASHBOARD: MaintenanceDashboard = {
  totalInterventions: 5,
  interventionsPlanifiees: 1,
  interventionsEnCours: 1,
  interventionsTerminees: 3,
  coutTotalGlobal: 4685,
  vehiculesImmobilises: 2,
};

@Component({
  selector: 'app-maintenance',
  standalone: true,
  imports: [FormsModule, DecimalPipe, DatePipe],
  templateUrl: './maintenance.component.html',
  styleUrl: './maintenance.component.css',
})
export class MaintenanceComponent implements OnInit, OnDestroy {
  private static leafletPromise: Promise<NonNullable<Window['L']>> | null = null;
  private readonly api = inject(MaintenanceService);
  private readonly route = inject(ActivatedRoute);
  private readonly cdr = inject(ChangeDetectorRef);
  private garageMap?: ReturnType<NonNullable<Window['L']>['map']>;
  private garageMapTimer?: ReturnType<typeof setTimeout>;
  private destroyed = false;
  private garageMapLoading = false;
  private osmGaragesLoaded = false;
  private osmGarages: OpenStreetMapGarage[] = [];
  private osmGaragesError: unknown = null;

  protected readonly types = TYPES_INTERVENTION;
  protected readonly statuts = STATUTS_INTERVENTION;
  protected readonly agency = AGENCY_TUNIS_COORDS;

  protected readonly navItems: { id: MaintenanceSection; label: string; icon: string }[] = [
    { id: 'overview', label: 'Vue d’ensemble', icon: 'space_dashboard' },
    { id: 'interventions', label: 'Interventions', icon: 'build' },
    { id: 'planning', label: 'Planning & Immo.', icon: 'calendar_month' },
    { id: 'plans', label: 'Entretiens & Alertes', icon: 'notifications_active' },
    { id: 'sante', label: 'Santé & QR Code', icon: 'qr_code_2' },
    { id: 'stock', label: 'Stock pièces', icon: 'inventory_2' },
    { id: 'garages', label: 'Garages & Devis', icon: 'location_on' },
    { id: 'tco', label: 'TCO & Réforme', icon: 'analytics' },
    { id: 'reports', label: 'Rapports', icon: 'description' },
  ];

  protected activeSection: MaintenanceSection = 'overview';
  protected globalSearch = '';
  protected loading = false;
  protected apiOffline = false;
  protected unavailableLists: string[] = [];
  protected usingDemoDashboard = true;
  protected vehicleIds: number[] = [];
  protected vehicleIdsLoading = false;
  protected vehicleIdsUnavailable = false;
  protected notice = '';
  protected noticeKind: 'ok' | 'error' = 'ok';
  protected garageMapStatus = 'Chargement de la carte...';

  // Dashboard Back-End
  protected dashboard: MaintenanceDashboard = { ...LOCAL_DEMO_DASHBOARD };

  // Interventions
  protected interventions: Intervention[] = [];
  protected reportInterventionId: number | null = null;
  protected reportFormats = ['pdf', 'doc', 'txt', 'csv'] as const;
  protected filterVehiculeId = '';
  protected filterStatut: StatutIntervention | '' = '';
  protected filterType: TypeIntervention | '' = '';
  protected filterGarage = '';
  protected showInterventionForm = false;
  protected selectedIntervention: Intervention | null = null;
  protected editingInterventionId: number | null = null;

  protected newIntervention = this.emptyInterventionForm();
  protected draftPiece: PieceRechange = this.emptyPiece();
  protected draftPieces: PieceRechange[] = [];

  // Immobilisations
  protected immobilisations: Immobilisation[] = [];
  protected filterImmoStatut: StatutImmobilisation | '' = '';
  protected showImmoForm = false;
  protected newImmo = { vehiculeId: null as number | null, motif: '', dateFinPrevue: '' };

  // Planning (Calendrier mensuel)
  protected calMonth = new Date().getMonth();
  protected calYear = new Date().getFullYear();
  protected selectedCalendarDay: CalendarDay | null = null;

  // Entretiens périodiques & Alertes
  protected plans: MaintenancePlan[] = [];
  protected showPlanForm = false;
  protected newPlan = this.emptyPlanForm();
  protected backendAlerts: MaintenanceAlert[] = [];
  protected resolvedAlertKeys: string[] = [];
  protected plansSource: 'api' | 'local' = 'local';
  protected alertsSource: 'api' | 'local' = 'local';

  // Santé & QR Code
  protected selectedVehicleId = 1;
  protected qrVehicleIdInput = 1;
  protected monthlyKmEstimate = 1200;
  protected qrUseFallback = false;

  // Stock des pièces
  protected stockParts: SparePartStock[] = [];
  protected stockMoves: StockMovement[] = [];
  protected stockSearch = '';
  protected showStockForm = false;
  protected newStockPart = this.emptyStockPart();
  protected stockActionPartId: number | null = null;
  protected stockActionQty = 1;
  protected stockActionType: 'ENTREE' | 'SORTIE' = 'ENTREE';
  protected stockActionMotif = '';

  // Garages, Carte & Devis
  protected garages: GarageDistance[] = [];
  protected garageSpecialityFilter = '';
  protected weightPrix = 40;
  protected weightDelai = 25;
  protected weightQualite = 25;
  protected weightGarantie = 10;
  protected osrmResult: Record<string, { distanceKm: number; dureeMinutes: number } | 'loading' | 'error'> = {};
  protected selectedGarage: GarageDistance | null = null;

  protected quotes: MaintenanceQuote[] = [];
  protected quotesSource: 'api' | 'local' = 'local';
  protected showQuoteForm = false;
  protected newQuote = this.emptyQuoteForm();

  // Météo Open-Meteo
  protected weather: WeatherSnapshot | null = null;
  protected weatherError = false;

  // TCO
  protected tcoVehiculeId: number | null = 3;
  protected tcoResult: TcoVehicule | null = null;
  protected tcoLoading = false;

  ngOnInit(): void {
    this.loadLocalState();
    this.route.queryParamMap.subscribe((params) => {
      const v = Number(params.get('vehicule'));
      const tab = params.get('section') as MaintenanceSection | null;
      if (Number.isInteger(v) && v > 0) {
        this.selectedVehicleId = v;
        this.qrVehicleIdInput = v;
        this.activeSection = 'sante';
      } else if (tab && this.navItems.some((item) => item.id === tab)) {
        this.activeSection = tab;
      }
      if (this.activeSection === 'sante') this.loadVehicleIds();
      if (this.activeSection === 'garages') this.scheduleGarageMapInit();
    });
    this.chargerTout();
    this.chargerMeteo();
  }

  ngOnDestroy(): void {
    this.destroyed = true;
    if (this.garageMapTimer) {
      clearTimeout(this.garageMapTimer);
      this.garageMapTimer = undefined;
    }
    this.garageMap?.remove();
    this.garageMap = undefined;
  }

  private scheduleGarageMapInit(): void {
    if (this.garageMapTimer) clearTimeout(this.garageMapTimer);
    this.garageMapTimer = setTimeout(() => {
      this.garageMapTimer = undefined;
      if (!this.destroyed) this.initGarageMap();
    }, 0);
  }

  protected switchSection(section: MaintenanceSection): void {
    if (this.activeSection === 'garages' && section !== 'garages') {
      this.garageMap?.remove();
      this.garageMap = undefined;
    }
    this.activeSection = section;
    this.notice = '';
    if (section === 'sante') this.loadVehicleIds();
    if (section === 'tco' && !this.tcoResult && this.tcoVehiculeId) {
      this.calculerTco();
    }
    if (section === 'garages') this.scheduleGarageMapInit();
  }

  protected chargerTout(): void {
    this.loading = true;
    this.apiOffline = false;
    this.unavailableLists = [];
    this.notice = '';
    this.noticeKind = 'ok';
    if (this.activeSection === 'sante') this.loadVehicleIds();
    const failedRequests: string[] = [];
    const keepPartialResults = <T>(source: Observable<T>, name: string) =>
      source.pipe(
        catchError(() => {
          failedRequests.push(name);
          return of(null);
        }),
      );

    forkJoin({
      dashboard: keepPartialResults(this.api.getDashboard(), 'dashboard'),
      interventions: keepPartialResults(this.api.listerInterventions(), 'interventions'),
      immobilisations: keepPartialResults(this.api.listerImmobilisations(), 'immobilisations'),
      garages: keepPartialResults(this.api.getGaragesProches(), 'garages'),
      plans: keepPartialResults(this.api.listerPlans(), 'plans'),
      alerts: keepPartialResults(this.api.listerAlertes(), 'alertes'),
    }).subscribe({
      next: ({ dashboard, interventions, immobilisations, garages, plans, alerts }) => {
        if (dashboard) {
          this.dashboard = dashboard;
          this.usingDemoDashboard = false;
        } else {
          this.dashboard = { ...LOCAL_DEMO_DASHBOARD };
          this.usingDemoDashboard = true;
        }
        if (interventions) {
          this.interventions = [...interventions].sort((a, b) => b.id - a.id);
          if (!this.interventions.some((item) => item.id === this.reportInterventionId)) {
            this.reportInterventionId = this.interventions[0]?.id ?? null;
          }
        }
        if (immobilisations) this.immobilisations = [...immobilisations].sort((a, b) => b.id - a.id);
        if (garages) {
          this.garages = garages.map((g) => ({ ...g, ...(GARAGE_EXTRA[g.nomGarage] ?? {}) }));
          if (this.activeSection === 'garages') setTimeout(() => this.refreshGarageMap(), 0);
        }
        if (this.garages.length && !this.selectedGarage) {
          this.selectedGarage = this.garages[0];
        }

        if (plans) {
          this.plans = plans;
          this.plansSource = 'api';
        }
        if (alerts) {
          this.backendAlerts = alerts;
          this.alertsSource = 'api';
        }

        this.loading = false;
        this.apiOffline = dashboard === null;
        this.unavailableLists = failedRequests.filter((request) => request !== 'dashboard');
        if (failedRequests.length) {
          this.showError(
            dashboard
              ? `Statistiques chargées; listes indisponibles : ${failedRequests.join(', ')}.`
              : 'Le tableau de bord de maintenance est indisponible.',
          );
        }
        this.cdr.markForCheck();
      },
      error: (err: HttpErrorResponse) => {
        this.loading = false;
        if (err.status === 0) {
          this.apiOffline = true;
          this.dashboard = { ...LOCAL_DEMO_DASHBOARD };
          this.usingDemoDashboard = true;
          this.showError(
            'API indisponible : affichage des statistiques de démonstration. Réessayez avec « Actualiser l’API ».',
          );
        } else {
          this.apiOffline = true;
          this.dashboard = { ...LOCAL_DEMO_DASHBOARD };
          this.usingDemoDashboard = true;
          this.showError(this.extractMessage(err, 'Erreur lors du chargement des données de maintenance.'));
        }
        this.cdr.markForCheck();
      },
    });
  }

  protected chargerMeteo(): void {
    this.weatherError = false;
    this.api.getMeteoTunis().subscribe({
      next: (w) => {
        this.weather = w;
        this.cdr.markForCheck();
      },
      error: () => {
        this.weatherError = true;
        this.cdr.markForCheck();
      },
    });
  }

  // ══════════════════ INTERVENTIONS ══════════════════

  protected get displayedInterventions(): Intervention[] {
    const q = this.globalSearch.trim().toLowerCase();
    return this.interventions.filter((i) => {
      if (this.filterGarage && (i.garageNom ?? '') !== this.filterGarage) return false;
      if (!q) return true;
      return (
        this.vehicleName(i.vehiculeId).toLowerCase().includes(q) ||
        this.labelType(i.type).toLowerCase().includes(q) ||
        (i.garageNom ?? '').toLowerCase().includes(q) ||
        String(i.vehiculeId).includes(q) ||
        String(i.id).includes(q)
      );
    });
  }

  protected searchGlobal(): void {
    const query = this.globalSearch.trim().toLowerCase();
    if (!query) {
      this.showError('Saisissez un véhicule, un garage ou une intervention à rechercher.');
      return;
    }

    const interventionMatches = this.interventions.some((intervention) =>
      [
        this.vehicleName(intervention.vehiculeId),
        this.labelType(intervention.type),
        intervention.garageNom ?? '',
        String(intervention.vehiculeId),
        String(intervention.id ?? ''),
      ].some((value) => value.toLowerCase().includes(query)),
    );
    if (interventionMatches) {
      this.filterGarage = '';
      this.switchSection('interventions');
      this.showSuccess(`Résultats d’intervention pour « ${this.globalSearch.trim()} ».`);
      return;
    }

    const garageMatches = this.garages.some((garage) =>
      [garage.nomGarage, garage.adresse, garage.specialite ?? '', garage.telephone ?? '']
        .some((value) => value.toLowerCase().includes(query)),
    );
    if (garageMatches) {
      this.garageSpecialityFilter = '';
      this.switchSection('garages');
      this.showSuccess(`Garages trouvés pour « ${this.globalSearch.trim()} ».`);
      return;
    }

    const vehicleId = this.knownVehicleIds.find(
      (id) =>
        String(id).includes(query) ||
        this.vehicleName(id).toLowerCase().includes(query),
    );
    if (vehicleId !== undefined) {
      this.selectedVehicleId = vehicleId;
      this.qrVehicleIdInput = vehicleId;
      this.switchSection('sante');
      this.showSuccess(`Véhicule trouvé : ${this.vehicleName(vehicleId)}.`);
      return;
    }

    this.showError(`Aucun véhicule, garage ou intervention trouvé pour « ${this.globalSearch.trim()} ».`);
  }

  protected get uniqueGarages(): string[] {
    return [...new Set(this.interventions.map((i) => i.garageNom).filter((g): g is string => Boolean(g)))];
  }

  protected get averageCostByType(): Record<string, number> {
    const totals: Record<string, { sum: number; count: number }> = {};
    for (const i of this.interventions) {
      if (i.coutTotal > 0) {
        totals[i.type] ??= { sum: 0, count: 0 };
        totals[i.type].sum += i.coutTotal;
        totals[i.type].count += 1;
      }
    }
    const avg: Record<string, number> = {};
    for (const [k, v] of Object.entries(totals)) {
      avg[k] = v.sum / v.count;
    }
    return avg;
  }

  protected isCostAnomaly(item: Intervention): boolean {
    const avg = this.averageCostByType[item.type];
    return Boolean(avg && this.interventions.filter((i) => i.type === item.type).length >= 2 && item.coutTotal > avg * 1.5);
  }

  protected appliquerFiltres(): void {
    const parsedId = this.filterVehiculeId.trim() ? Number(this.filterVehiculeId) : null;
    if (parsedId !== null && (!Number.isInteger(parsedId) || parsedId <= 0)) {
      this.showError('L’ID du véhicule doit être un nombre entier positif.');
      return;
    }
    this.loading = true;
    this.api
      .rechercherInterventions({
        vehiculeId: parsedId,
        statut: this.filterStatut,
        type: this.filterType,
        page: 0,
        size: 50,
      })
      .subscribe({
        next: (page) => {
          this.interventions = page.content;
          this.loading = false;
          this.notice = '';
          this.cdr.markForCheck();
        },
        error: (err: HttpErrorResponse) => {
          this.loading = false;
          this.showError(this.extractMessage(err, 'Impossible de filtrer les interventions.'));
          this.cdr.markForCheck();
        },
      });
  }

  protected reinitialiserFiltres(): void {
    this.filterVehiculeId = '';
    this.filterStatut = '';
    this.filterType = '';
    this.filterGarage = '';
    this.globalSearch = '';
    this.chargerTout();
  }

  protected openNewIntervention(prefill?: { vehiculeId?: number; type?: TypeIntervention; garageNom?: string }): void {
    this.editingInterventionId = null;
    this.newIntervention = this.emptyInterventionForm();
    if (prefill?.vehiculeId) this.newIntervention.vehiculeId = prefill.vehiculeId;
    if (prefill?.type) this.newIntervention.type = prefill.type;
    if (prefill?.garageNom) this.newIntervention.garageNom = prefill.garageNom;
    this.draftPieces = [];
    this.showInterventionForm = true;
    this.activeSection = 'interventions';
    this.notice = '';
  }

  protected editIntervention(item: Intervention): void {
    this.editingInterventionId = item.id;
    this.newIntervention = {
      vehiculeId: item.vehiculeId,
      type: item.type,
      statut: item.statut,
      kilometrage: item.kilometrage,
      garageNom: item.garageNom ?? '',
      coutTotal: item.coutTotal,
      dateIntervention: item.dateIntervention ? item.dateIntervention.slice(0, 10) : '',
    };
    this.draftPieces = item.pieces ? [...item.pieces] : [];
    this.showInterventionForm = true;
    this.selectedIntervention = null;
    this.activeSection = 'interventions';
  }

  protected get totalPieces(): number {
    return this.draftPieces.reduce((sum, p) => sum + p.quantite * p.prixUnitaire, 0);
  }

  protected ajouterPiece(): void {
    if (!this.draftPiece.designation.trim() || this.draftPiece.quantite <= 0 || this.draftPiece.prixUnitaire < 0) {
      this.showError('Renseignez une désignation, une quantité > 0 et un prix unitaire valide.');
      return;
    }
    this.draftPieces = [
      ...this.draftPieces,
      {
        reference: this.draftPiece.reference.trim() || 'REF-' + (this.draftPieces.length + 1),
        designation: this.draftPiece.designation.trim(),
        quantite: Number(this.draftPiece.quantite),
        prixUnitaire: Number(this.draftPiece.prixUnitaire),
      },
    ];
    this.draftPiece = this.emptyPiece();
    this.notice = '';
  }

  protected selectStockPartForDraft(partId: string): void {
    const part = this.stockParts.find((p) => p.id === Number(partId));
    if (!part) return;
    this.draftPiece = {
      reference: part.reference,
      designation: part.designation,
      quantite: 1,
      prixUnitaire: part.prixUnitaire,
    };
  }

  protected retirerPiece(index: number): void {
    this.draftPieces = this.draftPieces.filter((_, i) => i !== index);
  }

  protected enregistrerIntervention(): void {
    if (!this.newIntervention.vehiculeId || this.newIntervention.vehiculeId <= 0) {
      this.showError('L’ID du véhicule est obligatoire (nombre positif).');
      return;
    }

    const payload: InterventionRequest = {
      vehiculeId: Number(this.newIntervention.vehiculeId),
      type: this.newIntervention.type,
      statut: this.newIntervention.statut,
      kilometrage: this.newIntervention.kilometrage ?? undefined,
      garageNom: this.newIntervention.garageNom.trim() || undefined,
      dateIntervention: this.newIntervention.dateIntervention
        ? `${this.newIntervention.dateIntervention}T10:00:00`
        : undefined,
      coutTotal:
        this.newIntervention.coutTotal !== null && this.newIntervention.coutTotal >= 0
          ? Number(this.newIntervention.coutTotal)
          : undefined,
      pieces: this.editingInterventionId ? undefined : this.draftPieces.length ? this.draftPieces : undefined,
    };

    const req$ = this.editingInterventionId
      ? this.api.mettreAJourIntervention(this.editingInterventionId, payload)
      : this.api.creerIntervention(payload);

    req$.subscribe({
      next: (saved) => {
        if (!this.editingInterventionId && this.draftPieces.length) {
          this.decrementStockFromPieces(this.draftPieces, `Intervention #${saved.id}`);
        }
        this.showSuccess(
          this.editingInterventionId
            ? `Intervention #${saved.id} mise à jour.`
            : `Intervention #${saved.id} créée (${this.labelType(saved.type)} — ${this.vehicleName(saved.vehiculeId)}).` +
                (saved.statut === 'PLANIFIEE' || saved.statut === 'EN_COURS'
                  ? ' Immobilisation automatique activée.'
                  : ''),
        );
        this.editingInterventionId = null;
        this.newIntervention = this.emptyInterventionForm();
        this.draftPieces = [];
        this.showInterventionForm = false;
        this.chargerTout();
      },
      error: (err: HttpErrorResponse) => {
        this.showError(
          err.status === 409
            ? this.extractMessage(err, 'Conflit : ce véhicule est déjà immobilisé.')
            : this.extractMessage(err, 'Impossible d’enregistrer l’intervention.'),
        );
      },
    });
  }

  protected changerStatut(item: Intervention, nouveauStatut: StatutIntervention): void {
    this.api.mettreAJourIntervention(item.id, { statut: nouveauStatut }).subscribe({
      next: () => {
        const msg =
          nouveauStatut === 'TERMINEE' || nouveauStatut === 'ANNULEE'
            ? ' L’immobilisation active éventuelle a été levée automatiquement.'
            : '';
        this.showSuccess(`Intervention #${item.id} → « ${this.labelStatut(nouveauStatut)} ».${msg}`);
        if (this.selectedIntervention?.id === item.id) {
          this.selectedIntervention = { ...this.selectedIntervention, statut: nouveauStatut };
        }
        this.chargerTout();
      },
      error: (err: HttpErrorResponse) => {
        this.showError(this.extractMessage(err, 'Erreur lors de la mise à jour du statut.'));
      },
    });
  }

  protected supprimerIntervention(item: Intervention): void {
    if (!confirm(`Supprimer définitivement l’intervention #${item.id} (véhicule #${item.vehiculeId}) ?`)) return;
    this.api.supprimerIntervention(item.id).subscribe({
      next: () => {
        if (this.selectedIntervention?.id === item.id) this.selectedIntervention = null;
        this.showSuccess(`Intervention #${item.id} supprimée.`);
        this.chargerTout();
      },
      error: (err: HttpErrorResponse) => {
        this.showError(this.extractMessage(err, 'Impossible de supprimer l’intervention.'));
      },
    });
  }

  protected imprimerOrdreReparation(item: Intervention): void {
    const win = window.open('', '_blank', 'width=820,height=900');
    if (!win) {
      this.showError('Autorisez les fenêtres contextuelles pour générer l’ordre de réparation PDF.');
      return;
    }
    const piecesRows = (item.pieces ?? [])
      .map(
        (p) =>
          `<tr><td>${p.reference}</td><td>${p.designation}</td><td style="text-align:center">${p.quantite}</td><td style="text-align:right">${p.prixUnitaire.toFixed(2)} DT</td><td style="text-align:right">${(p.quantite * p.prixUnitaire).toFixed(2)} DT</td></tr>`,
      )
      .join('');
    win.document.write(`<!DOCTYPE html><html lang="fr"><head><meta charset="utf-8">
      <title>Ordre de réparation #${item.id} — DriveAway</title>
      <style>
        body{font-family:Manrope,Arial,sans-serif;color:#071e3a;padding:36px;max-width:760px;margin:auto}
        header{display:flex;justify-content:space-between;align-items:center;border-bottom:3px solid #ce0023;padding-bottom:14px;margin-bottom:24px}
        h1{margin:0;font-size:22px} .tag{background:#fff0f2;color:#a9001d;padding:5px 12px;border-radius:6px;font-weight:700;font-size:12px}
        .grid{display:grid;grid-template-columns:1fr 1fr;gap:14px;margin-bottom:22px;background:#f5f8fc;padding:16px;border-radius:10px}
        table{width:100%;border-collapse:collapse;margin-top:12px}
        th,td{border:1px solid #d9e3ee;padding:9px;font-size:13px;text-align:left}
        th{background:#071e3a;color:#fff}
        .total{text-align:right;font-size:18px;font-weight:800;margin-top:18px}
        .sign{display:grid;grid-template-columns:1fr 1fr;gap:30px;margin-top:52px}
        .sign div{border-top:1px solid #485c73;padding-top:8px;font-size:12px;color:#485c73}
        @media print{button{display:none}}
      </style></head><body>
      <header><div><h1>DRIVEAWAY — Ordre de réparation</h1><small>Document généré le ${new Date().toLocaleString('fr-FR')}</small></div>
      <span class="tag">OR #${item.id} · ${this.labelStatut(item.statut)}</span></header>
      <div class="grid">
        <div><strong>Véhicule :</strong><br>${this.vehicleName(item.vehiculeId)} (ID #${item.vehiculeId})</div>
        <div><strong>Garage prestataire :</strong><br>${item.garageNom || 'Non assigné'}</div>
        <div><strong>Type d’intervention :</strong><br>${this.labelType(item.type)}</div>
        <div><strong>Date prévue :</strong><br>${new Date(item.dateIntervention).toLocaleString('fr-FR')}</div>
        <div><strong>Kilométrage :</strong><br>${item.kilometrage ? item.kilometrage.toLocaleString('fr-FR') + ' km' : '—'}</div>
        <div><strong>Référence interne :</strong><br>DA-OR-${String(item.id).padStart(4, '0')}</div>
      </div>
      <h3>Pièces de rechange & fournitures</h3>
      <table><thead><tr><th>Réf.</th><th>Désignation</th><th>Qté</th><th>PU</th><th>Sous-total</th></tr></thead>
      <tbody>${piecesRows || '<tr><td colspan="5">Main d’œuvre / forfait sans pièce enregistrée.</td></tr>'}</tbody></table>
      <p class="total">Total estimé : ${(item.coutTotal ?? 0).toFixed(2)} DT</p>
      <div class="sign"><div>Signature du responsable maintenance</div><div>Cachet & signature du garage</div></div>
      <p style="margin-top:28px;text-align:center"><button onclick="window.print()" style="padding:10px 20px;background:#ce0023;color:#fff;border:0;border-radius:8px;font-weight:700;cursor:pointer">Imprimer / Enregistrer en PDF</button></p>
      </body></html>`);
    win.document.close();
  }

  // ══════════════════ PLANNING & IMMOBILISATIONS ══════════════════

  protected get filteredImmobilisations(): Immobilisation[] {
    if (!this.filterImmoStatut) return this.immobilisations;
    return this.immobilisations.filter((i) => i.statut === this.filterImmoStatut);
  }

  protected get calendarTitle(): string {
    return new Intl.DateTimeFormat('fr-FR', { month: 'long', year: 'numeric' }).format(
      new Date(this.calYear, this.calMonth, 1),
    );
  }

  protected prevMonth(): void {
    if (this.calMonth === 0) {
      this.calMonth = 11;
      this.calYear -= 1;
    } else {
      this.calMonth -= 1;
    }
    this.selectedCalendarDay = null;
  }

  protected nextMonth(): void {
    if (this.calMonth === 11) {
      this.calMonth = 0;
      this.calYear += 1;
    } else {
      this.calMonth += 1;
    }
    this.selectedCalendarDay = null;
  }

  protected get calendarDays(): CalendarDay[] {
    const first = new Date(this.calYear, this.calMonth, 1);
    const startOffset = (first.getDay() + 6) % 7; // Monday first
    const startDate = new Date(this.calYear, this.calMonth, 1 - startOffset);
    const todayStr = new Date().toISOString().slice(0, 10);
    const days: CalendarDay[] = [];

    for (let i = 0; i < 42; i++) {
      const d = new Date(startDate.getFullYear(), startDate.getMonth(), startDate.getDate() + i);
      const dateStr = `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
      days.push({
        day: d.getDate(),
        dateStr,
        inMonth: d.getMonth() === this.calMonth,
        isToday: dateStr === todayStr,
        events: this.interventions.filter((ev) => (ev.dateIntervention ?? '').slice(0, 10) === dateStr),
      });
    }
    return days;
  }

  protected isOverdue(item: Intervention): boolean {
    if (item.statut === 'TERMINEE' || item.statut === 'ANNULEE') return false;
    return (item.dateIntervention ?? '').slice(0, 10) < new Date().toISOString().slice(0, 10);
  }

  protected eventColorClass(item: Intervention): string {
    if (this.isOverdue(item)) return 'cal-ev-late';
    if (item.statut === 'EN_COURS') return 'cal-ev-progress';
    if (item.statut === 'TERMINEE') return 'cal-ev-done';
    return 'cal-ev-plan';
  }

  protected creerImmobilisation(): void {
    if (!this.newImmo.vehiculeId || this.newImmo.vehiculeId <= 0 || !this.newImmo.motif.trim()) {
      this.showError('Renseignez un ID de véhicule valide et un motif d’immobilisation.');
      return;
    }
    this.api
      .creerImmobilisation({
        vehiculeId: Number(this.newImmo.vehiculeId),
        motif: this.newImmo.motif.trim(),
        dateFinPrevue: this.newImmo.dateFinPrevue ? `${this.newImmo.dateFinPrevue}T18:00:00` : undefined,
      })
      .subscribe({
        next: (created) => {
          this.showSuccess(`Véhicule #${created.vehiculeId} immobilisé (#${created.id}).`);
          this.newImmo = { vehiculeId: null, motif: '', dateFinPrevue: '' };
          this.showImmoForm = false;
          this.chargerTout();
        },
        error: (err: HttpErrorResponse) => {
          this.showError(
            err.status === 409
              ? this.extractMessage(err, 'Ce véhicule est déjà immobilisé (409 Conflict).')
              : this.extractMessage(err, 'Impossible de créer l’immobilisation.'),
          );
        },
      });
  }

  protected leverImmobilisation(immo: Immobilisation): void {
    this.api.leverImmobilisation(immo.id).subscribe({
      next: () => {
        this.showSuccess(`Immobilisation #${immo.id} levée — véhicule #${immo.vehiculeId} disponible.`);
        this.chargerTout();
      },
      error: (err: HttpErrorResponse) => {
        this.showError(this.extractMessage(err, 'Impossible de lever cette immobilisation.'));
      },
    });
  }

  protected supprimerImmobilisation(immo: Immobilisation): void {
    if (!confirm(`Supprimer l’immobilisation #${immo.id} ?`)) return;
    this.api.supprimerImmobilisation(immo.id).subscribe({
      next: () => {
        this.showSuccess(`Immobilisation #${immo.id} supprimée.`);
        this.chargerTout();
      },
      error: (err: HttpErrorResponse) => {
        this.showError(this.extractMessage(err, 'Impossible de supprimer cette immobilisation.'));
      },
    });
  }

  protected immoDays(immo: Immobilisation): number {
    const start = Date.parse(immo.dateDebut);
    const end = immo.dateFinPrevue ? Date.parse(immo.dateFinPrevue) : Date.now();
    if (!Number.isFinite(start) || !Number.isFinite(end)) return 0;
    return Math.max(1, Math.round((end - start) / 86_400_000));
  }

  // ══════════════════ ENTRETIENS PÉRIODIQUES & ALERTES ══════════════════

  protected get computedAlerts(): MaintenanceAlert[] {
    const alerts: MaintenanceAlert[] = [];
    const now = new Date().toISOString();

    if (this.alertsSource === 'api' && this.backendAlerts.length) {
      alerts.push(...this.backendAlerts.filter((a) => !a.resolved));
    }

    // 1. Alertes depuis les plans périodiques
    for (const plan of this.plans.filter((p) => p.active)) {
      const currentKm = this.latestKm(plan.vehiculeId) ?? plan.dernierKm;
      const diff = plan.nextKm - currentKm;
      const key = `plan-${plan.id}`;
      if (this.resolvedAlertKeys.includes(key)) continue;

      if (diff <= 0) {
        alerts.push({
          id: 1000 + plan.id,
          vehiculeId: plan.vehiculeId,
          operation: plan.operation,
          typeAlerte: 'ECHEANCE_DEPASSEE',
          priorite: 'CRITIQUE',
          message: `${plan.operation} dépassée de ${Math.abs(diff).toLocaleString('fr-FR')} km (${currentKm.toLocaleString('fr-FR')} / ${plan.nextKm.toLocaleString('fr-FR')} km).`,
          currentKm,
          nextKm: plan.nextKm,
          retardKm: Math.abs(diff),
          resolved: false,
          createdAt: now,
        });
      } else if (diff <= 1500) {
        alerts.push({
          id: 1000 + plan.id,
          vehiculeId: plan.vehiculeId,
          operation: plan.operation,
          typeAlerte: 'MAINTENANCE_PROCHAINE',
          priorite: 'MOYENNE',
          message: `${plan.operation} à prévoir dans ${diff.toLocaleString('fr-FR')} km (échéance : ${plan.nextKm.toLocaleString('fr-FR')} km).`,
          currentKm,
          nextKm: plan.nextKm,
          retardKm: 0,
          resolved: false,
          createdAt: now,
        });
      }
    }

    // 2. Alertes anomalies de coût
    for (const item of this.interventions) {
      if (this.isCostAnomaly(item)) {
        const key = `anom-${item.id}`;
        if (!this.resolvedAlertKeys.includes(key)) {
          alerts.push({
            id: 2000 + item.id,
            vehiculeId: item.vehiculeId,
            operation: this.labelType(item.type),
            typeAlerte: 'ANOMALIE_COUT',
            priorite: 'MOYENNE',
            message: `Coût inhabituellement élevé sur l’intervention #${item.id} (${item.coutTotal.toFixed(0)} DT vs moyenne ${this.averageCostByType[item.type].toFixed(0)} DT).`,
            resolved: false,
            createdAt: item.dateIntervention,
          });
        }
      }
    }

    // 3. Alertes stock faible / rupture
    for (const part of this.stockParts) {
      if (part.quantite <= part.seuilMinimal) {
        const key = `stock-${part.id}`;
        if (!this.resolvedAlertKeys.includes(key)) {
          alerts.push({
            id: 3000 + part.id,
            vehiculeId: 0,
            operation: part.designation,
            typeAlerte: 'STOCK_FAIBLE',
            priorite: part.quantite === 0 ? 'CRITIQUE' : 'FAIBLE',
            message:
              part.quantite === 0
                ? `Rupture de stock : ${part.designation} (${part.reference}).`
                : `Stock faible : ${part.designation} (${part.quantite} / seuil ${part.seuilMinimal}).`,
            resolved: false,
            createdAt: now,
          });
        }
      }
    }

    // 4. Alerte météo si défavorable
    if (this.weather && this.weather.niveau === 'warn' && !this.resolvedAlertKeys.includes('meteo-now')) {
      alerts.push({
        id: 9001,
        vehiculeId: 0,
        operation: 'Météo Tunis',
        typeAlerte: 'METEO',
        priorite: 'FAIBLE',
        message: this.weather.recommandation,
        resolved: false,
        createdAt: now,
      });
    }

    const order: Record<PrioriteAlerte, number> = { CRITIQUE: 0, MOYENNE: 1, FAIBLE: 2 };
    return alerts.sort((a, b) => order[a.priorite] - order[b.priorite]);
  }

  protected get criticalAlertsCount(): number {
    return this.computedAlerts.filter((a) => a.priorite === 'CRITIQUE').length;
  }

  protected repairOrderUrl(id: number, format: 'pdf' | 'doc' | 'txt' | 'csv'): string {
    return this.api.repairOrderUrl(id, format);
  }

  protected scanBackendAlerts(): void {
    this.api.scannerAlertes().subscribe({
      next: () => {
        this.showSuccess('Analyse des alertes lancée sur le Back-End.');
        this.chargerTout();
      },
      error: () => this.showError('Impossible de lancer le scan des alertes sur le Back-End.'),
    });
  }

  protected resolveAlert(alert: MaintenanceAlert): void {
    if (this.alertsSource === 'api' && this.backendAlerts.some((a) => a.id === alert.id)) {
      this.api.resoudreAlerte(alert.id).subscribe({
        next: () => {
          this.showSuccess('Alerte résolue dans le Back-End.');
          this.chargerTout();
        },
        error: () => this.showError('Impossible de résoudre cette alerte sur le Back-End.'),
      });
      return;
    }
    const key =
      alert.typeAlerte === 'STOCK_FAIBLE'
        ? `stock-${alert.id - 3000}`
        : alert.typeAlerte === 'ANOMALIE_COUT'
          ? `anom-${alert.id - 2000}`
          : alert.typeAlerte === 'METEO'
            ? 'meteo-now'
            : `plan-${alert.id - 1000}`;
    if (!this.resolvedAlertKeys.includes(key)) {
      this.resolvedAlertKeys = [...this.resolvedAlertKeys, key];
      this.saveLocalState();
    }
    this.showSuccess('Alerte marquée comme traitée.');
  }

  protected planInterventionFromAlert(alert: MaintenanceAlert): void {
    if (alert.typeAlerte === 'STOCK_FAIBLE') {
      this.activeSection = 'stock';
      return;
    }
    const op = alert.operation.toUpperCase();
    const mappedType: TypeIntervention = op.includes('VIDANGE')
      ? 'VIDANGE'
      : op.includes('FREIN')
        ? 'FREINS'
        : op.includes('PNEU')
          ? 'PNEUS'
          : op.includes('MOTEUR')
            ? 'MOTEUR'
            : 'PREVENTIVE';
    this.openNewIntervention({ vehiculeId: alert.vehiculeId || 1, type: mappedType });
  }

  protected addPlan(): void {
    if (!this.newPlan.operation.trim() || !this.newPlan.vehiculeId || this.newPlan.frequenceKm <= 0) {
      this.showError('Renseignez un véhicule, une opération et une fréquence kilométrique valide.');
      return;
    }
    const nextDateObj = new Date(this.newPlan.derniereDate || new Date().toISOString().slice(0, 10));
    nextDateObj.setMonth(nextDateObj.getMonth() + Number(this.newPlan.frequenceMois || 12));
    const planPayload = {
      vehiculeId: Number(this.newPlan.vehiculeId),
      operation: this.newPlan.operation.trim(),
      frequenceKm: Number(this.newPlan.frequenceKm),
      frequenceMois: Number(this.newPlan.frequenceMois || 12),
      dernierKm: Number(this.newPlan.dernierKm || 0),
      derniereDate: this.newPlan.derniereDate || new Date().toISOString().slice(0, 10),
      nextKm: Number(this.newPlan.dernierKm || 0) + Number(this.newPlan.frequenceKm),
      nextDate: nextDateObj.toISOString().slice(0, 10),
      responsable: this.newPlan.responsable.trim() || 'Farah — Maintenance',
      active: true,
    };
    if (!this.apiOffline && this.plansSource === 'api') {
      this.api.creerPlan(planPayload).subscribe({
        next: (created) => {
          this.newPlan = this.emptyPlanForm();
          this.showPlanForm = false;
          this.showSuccess(`Plan d’entretien « ${created.operation} » enregistré en base.`);
          this.chargerTout();
        },
        error: () => this.showError('Erreur lors de la création du plan sur le Back-End.'),
      });
      return;
    }
    const plan: MaintenancePlan = { id: Date.now(), ...planPayload };
    this.plans = [plan, ...this.plans];
    this.saveLocalState();
    this.newPlan = this.emptyPlanForm();
    this.showPlanForm = false;
    this.showSuccess(`Plan d’entretien « ${plan.operation} » ajouté pour le véhicule #${plan.vehiculeId}.`);
  }

  protected deletePlan(planId: number): void {
    if (!this.apiOffline && this.plansSource === 'api') {
      this.api.supprimerPlan(planId).subscribe({
        next: () => {
          this.showSuccess('Plan d’entretien supprimé.');
          this.chargerTout();
        },
        error: () => this.showError('Impossible de supprimer ce plan sur le Back-End.'),
      });
      return;
    }
    this.plans = this.plans.filter((p) => p.id !== planId);
    this.saveLocalState();
    this.showSuccess('Plan d’entretien supprimé.');
  }

  // ══════════════════ SANTÉ, PRÉDICTION & QR CODE ══════════════════

  protected get knownVehicleIds(): number[] {
    const ids = new Set<number>([
      ...Object.keys(VEHICLE_LABELS).map(Number),
      ...this.vehicleIds,
    ]);
    this.interventions.forEach((i) => ids.add(i.vehiculeId));
    this.immobilisations.forEach((i) => ids.add(i.vehiculeId));
    this.plans.forEach((p) => ids.add(p.vehiculeId));
    return [...ids].sort((a, b) => a - b);
  }

  private loadVehicleIds(): void {
    if (this.vehicleIdsLoading) return;
    this.vehicleIdsLoading = true;
    this.vehicleIdsUnavailable = false;
    this.api.listerVehiculeIds().subscribe({
      next: (ids) => {
        this.vehicleIds = [...new Set(ids)];
        this.vehicleIdsLoading = false;
        this.cdr.markForCheck();
      },
      error: () => {
        this.vehicleIdsLoading = false;
        this.vehicleIdsUnavailable = true;
        this.cdr.markForCheck();
      },
    });
  }

  protected get fleetHealth(): VehicleHealth[] {
    return this.knownVehicleIds.map((vid) => this.computeVehicleHealth(vid));
  }

  protected get selectedVehicleHealth(): VehicleHealth {
    return this.computeVehicleHealth(this.selectedVehicleId);
  }

  protected get selectedVehicleHistory(): Intervention[] {
    return this.interventions
      .filter((i) => i.vehiculeId === this.selectedVehicleId)
      .sort((a, b) => (b.dateIntervention ?? '').localeCompare(a.dateIntervention ?? ''));
  }

  protected selectQrVehicle(vehiculeId: number): void {
    this.selectedVehicleId = vehiculeId;
    this.qrVehicleIdInput = vehiculeId;
    this.qrUseFallback = false;
  }

  protected useQrVehicleId(): void {
    const vehiculeId = Number(this.qrVehicleIdInput);
    if (!Number.isSafeInteger(vehiculeId) || vehiculeId < 1) {
      this.showError('Saisissez un ID véhicule entier supérieur à zéro.');
      return;
    }
    this.selectQrVehicle(vehiculeId);
  }

  protected computeVehicleHealth(vehiculeId: number): VehicleHealth {
    const vJobs = this.interventions.filter((i) => i.vehiculeId === vehiculeId);
    const vAlerts = this.computedAlerts.filter((a) => a.vehiculeId === vehiculeId);
    const immobilise = this.immobilisations.some((im) => im.vehiculeId === vehiculeId && im.statut === 'ACTIVE');
    const coutTotal = vJobs.reduce((sum, i) => sum + (i.coutTotal ?? 0), 0);
    const kmActuel = this.latestKm(vehiculeId) ?? 30000 + vehiculeId * 7500;

    let score = 96;
    if (immobilise) score -= 22;
    score -= vAlerts.filter((a) => a.priorite === 'CRITIQUE').length * 16;
    score -= vAlerts.filter((a) => a.priorite === 'MOYENNE').length * 8;
    if (coutTotal >= 3000) score -= 18;
    else if (coutTotal >= 1500) score -= 8;
    score -= Math.min(10, vJobs.filter((j) => j.type === 'MOTEUR' || j.type === 'CURATIVE').length * 5);
    score = Math.max(15, Math.min(100, score));

    const label = score >= 80 ? 'Excellent' : score >= 55 ? 'À surveiller' : 'Critique';
    const niveau: 'ok' | 'warn' | 'crit' = score >= 80 ? 'ok' : score >= 55 ? 'warn' : 'crit';

    const lastVidange = vJobs
      .filter((j) => j.type === 'VIDANGE' && j.kilometrage)
      .sort((a, b) => (b.kilometrage ?? 0) - (a.kilometrage ?? 0))[0];
    const baseVidangeKm = lastVidange?.kilometrage ?? Math.floor(kmActuel / 10000) * 10000;
    const prochaineVidangeKm = baseVidangeKm + 10000;
    const remainingKm = Math.max(0, prochaineVidangeKm - kmActuel);
    const moisEstimes =
      this.monthlyKmEstimate > 0 ? Math.max(0, Math.round((remainingKm / this.monthlyKmEstimate) * 10) / 10) : 0;

    const latestJob = [...vJobs].sort((a, b) => (b.dateIntervention ?? '').localeCompare(a.dateIntervention ?? ''))[0];

    return {
      vehiculeId,
      nom: this.vehicleName(vehiculeId),
      score,
      label,
      niveau,
      kmActuel,
      prochaineVidangeKm,
      moisEstimes,
      nbInterventions: vJobs.length,
      nbAlertes: vAlerts.length,
      immobilise,
      coutTotal,
      derniereDate: latestJob?.dateIntervention ?? null,
    };
  }

  protected qrTargetUrl(vehiculeId: number): string {
    return `${window.location.origin}/maintenance/vehicle/${vehiculeId}`;
  }

  protected qrImageUrl(vehiculeId: number): string {
    if (!this.apiOffline && !this.qrUseFallback) {
      return this.api.qrCodeUrl(vehiculeId);
    }
    return `https://api.qrserver.com/v1/create-qr-code/?size=190x190&data=${encodeURIComponent(this.qrTargetUrl(vehiculeId))}`;
  }

  protected onQrError(): void {
    this.qrUseFallback = true;
  }

  protected copyQrLink(vehiculeId: number): void {
    navigator.clipboard?.writeText(this.qrTargetUrl(vehiculeId)).catch(() => {});
    this.showSuccess(`Lien du carnet numérique copié pour le véhicule #${vehiculeId}.`);
  }

  // ══════════════════ STOCK PIÈCES DE RECHANGE ══════════════════

  protected get filteredStockParts(): SparePartStock[] {
    const q = this.stockSearch.trim().toLowerCase();
    if (!q) return this.stockParts;
    return this.stockParts.filter(
      (p) =>
        p.reference.toLowerCase().includes(q) ||
        p.designation.toLowerCase().includes(q) ||
        p.categorie.toLowerCase().includes(q) ||
        p.fournisseur.toLowerCase().includes(q),
    );
  }

  protected get lowStockCount(): number {
    return this.stockParts.filter((p) => p.quantite <= p.seuilMinimal).length;
  }

  protected stockStatus(part: SparePartStock): { label: string; cls: string } {
    if (part.quantite === 0) return { label: 'Rupture', cls: 'badge-active' };
    if (part.quantite <= part.seuilMinimal) return { label: 'Faible', cls: 'badge-plan' };
    return { label: 'Normal', cls: 'badge-ok' };
  }

  protected addStockPart(): void {
    if (!this.newStockPart.reference.trim() || !this.newStockPart.designation.trim()) {
      this.showError('Renseignez la référence et la désignation de la pièce.');
      return;
    }
    const part: SparePartStock = {
      id: Date.now(),
      reference: this.newStockPart.reference.trim().toUpperCase(),
      designation: this.newStockPart.designation.trim(),
      categorie: this.newStockPart.categorie,
      quantite: Math.max(0, Number(this.newStockPart.quantite || 0)),
      seuilMinimal: Math.max(1, Number(this.newStockPart.seuilMinimal || 5)),
      prixUnitaire: Math.max(0, Number(this.newStockPart.prixUnitaire || 0)),
      fournisseur: this.newStockPart.fournisseur.trim() || 'Fournisseur Tunis',
    };
    this.stockParts = [part, ...this.stockParts];
    this.saveLocalState();
    this.newStockPart = this.emptyStockPart();
    this.showStockForm = false;
    this.showSuccess(`Pièce ${part.reference} ajoutée au stock.`);
  }

  protected applyStockMovement(): void {
    const part = this.stockParts.find((p) => p.id === this.stockActionPartId);
    if (!part || this.stockActionQty <= 0) return;

    const delta = this.stockActionType === 'ENTREE' ? this.stockActionQty : -this.stockActionQty;
    if (part.quantite + delta < 0) {
      this.showError('Stock insuffisant pour effectuer cette sortie.');
      return;
    }
    part.quantite += delta;
    this.stockMoves = [
      {
        id: Date.now(),
        partId: part.id,
        reference: part.reference,
        designation: part.designation,
        type: this.stockActionType,
        quantite: this.stockActionQty,
        motif: this.stockActionMotif.trim() || (this.stockActionType === 'ENTREE' ? 'Réapprovisionnement' : 'Sortie atelier'),
        date: new Date().toISOString(),
      },
      ...this.stockMoves,
    ].slice(0, 20);
    this.saveLocalState();
    this.stockActionPartId = null;
    this.stockActionQty = 1;
    this.stockActionMotif = '';
    this.showSuccess(`Mouvement enregistré pour ${part.reference} (nouveau stock : ${part.quantite}).`);
  }

  private decrementStockFromPieces(pieces: PieceRechange[], motif: string): void {
    let changed = false;
    for (const p of pieces) {
      const stock = this.stockParts.find(
        (s) => s.reference.toLowerCase() === p.reference.toLowerCase(),
      );
      if (stock && stock.quantite >= p.quantite) {
        stock.quantite -= p.quantite;
        this.stockMoves = [
          {
            id: Date.now() + Math.floor(Math.random() * 1000),
            partId: stock.id,
            reference: stock.reference,
            designation: stock.designation,
            type: 'SORTIE' as const,
            quantite: p.quantite,
            motif,
            date: new Date().toISOString(),
          },
          ...this.stockMoves,
        ].slice(0, 20);
        changed = true;
      }
    }
    if (changed) this.saveLocalState();
  }

  // ══════════════════ GARAGES, OSRM & COMPARATEUR DE DEVIS ══════════════════

  protected get rankedGarages(): (GarageDistance & { score: number })[] {
    const q = this.garageSpecialityFilter.trim().toLowerCase();
    const filtered = this.garages.filter(
      (g) =>
        !q ||
        (g.specialite ?? '').toLowerCase().includes(q) ||
        g.nomGarage.toLowerCase().includes(q),
    );
    const maxDist = Math.max(1, ...filtered.map((g) => g.distanceKm));
    const maxTarif = Math.max(1, ...filtered.map((g) => g.tarifHoraire ?? 70));

    return filtered
      .map((g) => {
        const distScore = 100 - (g.distanceKm / maxDist) * 55;
        const priceScore = 100 - ((g.tarifHoraire ?? 70) / maxTarif) * 50;
        const qualScore = ((g.note ?? 4.5) / 5) * 100;
        const availBonus = g.disponible === false ? -15 : 5;
        const score = Math.round(
          Math.max(0, Math.min(100, distScore * 0.35 + priceScore * 0.3 + qualScore * 0.35 + availBonus)),
        );
        return { ...g, score };
      })
      .sort((a, b) => b.score - a.score);
  }

  protected calculerItineraire(garage: GarageDistance): void {
    const lat = garage.lat ?? 36.85;
    const lon = garage.lon ?? 10.2;
    this.osrmResult[garage.nomGarage] = 'loading';
    this.api.calculerItineraireOsrm(this.agency.lat, this.agency.lon, lat, lon).subscribe({
      next: (res) => {
        this.osrmResult[garage.nomGarage] = res;
        garage.distanceKm = res.distanceKm;
        garage.dureeMinutes = res.dureeMinutes;
        this.selectedGarage = garage;
        this.cdr.markForCheck();
      },
      error: () => {
        this.osrmResult[garage.nomGarage] = 'error';
        this.cdr.markForCheck();
      },
    });
  }

  protected osmRouteUrl(garage: GarageDistance): string {
    const lat = garage.lat ?? 36.85;
    const lon = garage.lon ?? 10.2;
    return `https://www.openstreetmap.org/directions?engine=fossgis_osrm_car&route=${this.agency.lat}%2C${this.agency.lon}%3B${lat}%2C${lon}`;
  }

  private initGarageMap(): void {
    if (this.destroyed || this.activeSection !== 'garages') return;
    if (this.osmGaragesLoaded) {
      if (window.L) this.renderGarageMap(window.L);
      else this.loadLeaflet().then((leaflet) => this.renderGarageMap(leaflet)).catch((error: unknown) =>
        this.setGarageMapError(error),
      );
      return;
    }
    if (this.garageMapLoading) return;
    this.garageMapLoading = true;
    this.garageMapStatus = 'Chargement de la carte et des garages...';
    const nearbyRequest =
      typeof this.api.findNearbyOpenStreetMapGarages === 'function'
        ? firstValueFrom(
            this.api.findNearbyOpenStreetMapGarages(this.agency.lat, this.agency.lon),
          ).then(
            (garages) => {
              this.osmGarages = garages;
              this.osmGaragesLoaded = true;
            },
            (error: unknown) => {
              this.osmGarages = [];
              this.osmGaragesError = error;
              this.osmGaragesLoaded = true;
            },
          )
        : Promise.resolve().then(() => {
            this.osmGarages = [];
            this.osmGaragesLoaded = true;
          });
    Promise.all([this.loadLeaflet(), nearbyRequest])
      .then(([leaflet]) => {
        this.garageMapLoading = false;
        this.renderGarageMap(leaflet);
      })
      .catch((error: unknown) => {
        this.garageMapLoading = false;
        this.setGarageMapError(error);
      });
  }

  private refreshGarageMap(): void {
    if (!this.osmGaragesLoaded) {
      this.initGarageMap();
      return;
    }
    if (window.L) this.renderGarageMap(window.L);
  }

  private renderGarageMap(leaflet: NonNullable<Window['L']>): void {
    if (this.activeSection !== 'garages') return;
    const element = document.getElementById('maintenance-garage-map');
    if (!element) return;

    this.garageMap?.remove();
    const partnerGarages = this.rankedGarages.filter(
      (garage) =>
        typeof garage.lat === 'number' &&
        Number.isFinite(garage.lat) &&
        typeof garage.lon === 'number' &&
        Number.isFinite(garage.lon),
    );
    const map = leaflet.map(element).setView([this.agency.lat, this.agency.lon], 11);
    this.garageMap = map;
    leaflet.tileLayer('https://{s}.tile.openstreetmap.org/{z}/{x}/{y}.png', {
      attribution: '&copy; OpenStreetMap contributors',
    }).addTo(map);

    const agencyPopup = document.createElement('strong');
    agencyPopup.textContent = this.agency.name;
    leaflet.marker([this.agency.lat, this.agency.lon]).bindPopup(agencyPopup).addTo(map);
    for (const garage of partnerGarages) {
      const popup = document.createElement('div');
      const name = document.createElement('strong');
      name.textContent = garage.nomGarage;
      const address = document.createElement('div');
      address.textContent = garage.adresse;
      popup.append(name, address);
      leaflet.marker([garage.lat!, garage.lon!]).bindPopup(popup).addTo(map);
    }
    for (const garage of this.osmGarages) {
      this.addOpenStreetMapGarageMarker(leaflet, map, garage);
    }
    this.garageMapStatus = this.garageMapSummary(
      this.osmGarages.length,
      partnerGarages.length,
      this.osmGaragesError,
    );
    this.cdr.markForCheck();
  }

  private setGarageMapError(error: unknown): void {
    this.garageMapStatus =
      error instanceof Error
        ? `Carte indisponible : ${error.message}`
        : 'Carte indisponible : impossible de charger OpenStreetMap.';
    this.cdr.markForCheck();
  }

  private addOpenStreetMapGarageMarker(
    leaflet: NonNullable<Window['L']>,
    map: ReturnType<NonNullable<Window['L']>['map']>,
    garage: OpenStreetMapGarage,
  ): void {
    const popup = document.createElement('div');
    const name = document.createElement('strong');
    name.textContent = garage.nomGarage;
    const address = document.createElement('div');
    address.textContent = garage.adresse;
    const source = document.createElement('small');
    source.textContent = 'Garage répertorié sur OpenStreetMap';
    popup.append(name, address, source);
    leaflet.marker([garage.lat, garage.lon]).bindPopup(popup).addTo(map);
  }

  private garageMapSummary(
    openStreetMapCount: number,
    partnerCount: number,
    searchError: unknown,
  ): string {
    const locations = [
      `${openStreetMapCount} garage(s) OpenStreetMap trouvé(s)`,
      `${partnerCount} garage(s) partenaire(s) affiché(s)`,
    ];
    if (searchError) {
      return `${locations.join(' · ')}. Recherche OpenStreetMap indisponible; les partenaires restent visibles.`;
    }
    return `${locations.join(' · ')}.`;
  }

  private loadLeaflet(): Promise<NonNullable<Window['L']>> {
    if (window.L) return Promise.resolve(window.L);
    let leafletPromise = MaintenanceComponent.leafletPromise;
    if (!leafletPromise) {
      const cssUrl = 'https://unpkg.com/leaflet@1.9.4/dist/leaflet.css';
      if (!document.querySelector(`link[href="${cssUrl}"]`)) {
        const link = document.createElement('link');
        link.rel = 'stylesheet';
        link.href = cssUrl;
        document.head.appendChild(link);
      }

      leafletPromise = new Promise<NonNullable<Window['L']>>((resolve, reject) => {
        const script = document.createElement('script');
        script.src = 'https://unpkg.com/leaflet@1.9.4/dist/leaflet.js';
        script.onload = () => {
          if (window.L) resolve(window.L);
          else reject(new Error('La bibliothèque Leaflet ne s’est pas initialisée.'));
        };
        script.onerror = () => reject(new Error('Le chargement de Leaflet a échoué.'));
        document.head.appendChild(script);
      }).catch((error: unknown) => {
        MaintenanceComponent.leafletPromise = null;
        throw error;
      });
      MaintenanceComponent.leafletPromise = leafletPromise;
    }
    return leafletPromise;
  }

  protected get scoredQuotes(): (MaintenanceQuote & { score: number })[] {
    if (!this.quotes.length) return [];
    const totalW = Math.max(1, this.weightPrix + this.weightDelai + this.weightQualite + this.weightGarantie);
    const minPrix = Math.min(...this.quotes.map((q) => q.prixTotal));
    const minDelai = Math.min(...this.quotes.map((q) => Math.max(1, q.delaiJours)));
    const maxGarantie = Math.max(1, ...this.quotes.map((q) => q.garantieMois));

    return this.quotes
      .map((q) => {
        const sPrix = (minPrix / Math.max(1, q.prixTotal)) * 100;
        const sDelai = (minDelai / Math.max(1, q.delaiJours)) * 100;
        const sQual = (q.qualiteGarage / 5) * 100;
        const sGar = (q.garantieMois / maxGarantie) * 100;
        const score = Math.round(
          (sPrix * this.weightPrix + sDelai * this.weightDelai + sQual * this.weightQualite + sGar * this.weightGarantie) /
            totalW,
        );
        return { ...q, score };
      })
      .sort((a, b) => b.score - a.score);
  }

  protected get bestQuoteId(): number | null {
    return this.scoredQuotes[0]?.id ?? null;
  }

  protected selectQuote(id: number): void {
    this.quotes = this.quotes.map((q) => ({ ...q, selected: q.id === id }));
    this.saveLocalState();
    const chosen = this.quotes.find((q) => q.id === id);
    if (chosen) {
      this.showSuccess(`Devis retenu : ${chosen.garageNom} (${chosen.prixTotal.toFixed(0)} DT).`);
    }
  }

  protected addQuote(): void {
    if (!this.newQuote.garageNom.trim() || !this.newQuote.interventionLabel.trim()) {
      this.showError('Renseignez le garage et l’intitulé de l’intervention.');
      return;
    }
    const pieces = Math.max(0, Number(this.newQuote.prixPieces || 0));
    const mo = Math.max(0, Number(this.newQuote.mainOeuvre || 0));
    const quote: MaintenanceQuote = {
      id: Date.now(),
      vehiculeId: Number(this.newQuote.vehiculeId || 1),
      interventionLabel: this.newQuote.interventionLabel.trim(),
      garageNom: this.newQuote.garageNom.trim(),
      prixPieces: pieces,
      mainOeuvre: mo,
      prixTotal: pieces + mo,
      delaiJours: Math.max(1, Number(this.newQuote.delaiJours || 1)),
      garantieMois: Math.max(0, Number(this.newQuote.garantieMois || 6)),
      qualiteGarage: Math.max(1, Math.min(5, Number(this.newQuote.qualiteGarage || 4.5))),
      selected: false,
    };
    this.quotes = [...this.quotes, quote];
    this.saveLocalState();
    this.newQuote = this.emptyQuoteForm();
    this.showQuoteForm = false;
    this.showSuccess(`Devis de ${quote.garageNom} ajouté au comparateur.`);
  }

  protected deleteQuote(id: number): void {
    this.quotes = this.quotes.filter((q) => q.id !== id);
    this.saveLocalState();
  }

  // ══════════════════ TCO ══════════════════

  protected calculerTco(): void {
    if (!this.tcoVehiculeId || this.tcoVehiculeId <= 0) {
      this.showError('Entrez un ID de véhicule positif pour calculer son TCO.');
      return;
    }
    this.tcoLoading = true;
    this.api.getTco(Number(this.tcoVehiculeId)).subscribe({
      next: (res) => {
        this.tcoResult = res;
        this.tcoLoading = false;
        this.notice = '';
        this.cdr.markForCheck();
      },
      error: (err: HttpErrorResponse) => {
        this.tcoLoading = false;
        this.showError(this.extractMessage(err, 'Impossible de calculer le TCO pour ce véhicule.'));
      },
    });
  }

  protected get tcoPercent(): number {
    if (!this.tcoResult || !this.tcoResult.seuilReforme) return 0;
    return Math.min(100, Math.round((this.tcoResult.totalCoutEntretien / this.tcoResult.seuilReforme) * 100));
  }

  // ══════════════════ HELPERS & DONNÉES INITIALES ══════════════════

  protected vehicleName(id: number): string {
    return VEHICLE_LABELS[id] ?? `Véhicule #${id}`;
  }

  protected labelType(type: TypeIntervention): string {
    return this.types.find((t) => t.value === type)?.label ?? type;
  }

  protected iconType(type: TypeIntervention): string {
    return this.types.find((t) => t.value === type)?.icon ?? 'build';
  }

  protected labelStatut(statut: StatutIntervention): string {
    return this.statuts.find((s) => s.value === statut)?.label ?? statut;
  }

  protected badgeClass(statut: StatutIntervention | StatutImmobilisation): string {
    switch (statut) {
      case 'TERMINEE':
      case 'LEVEE':
        return 'badge-ok';
      case 'EN_COURS':
      case 'ACTIVE':
        return 'badge-active';
      case 'PLANIFIEE':
        return 'badge-plan';
      default:
        return 'badge-muted';
    }
  }

  protected alertBadgeClass(p: PrioriteAlerte): string {
    return p === 'CRITIQUE' ? 'badge-active' : p === 'MOYENNE' ? 'badge-plan' : 'badge-warn';
  }

  private latestKm(vehiculeId: number): number | null {
    const kms = this.interventions
      .filter((i) => i.vehiculeId === vehiculeId && i.kilometrage !== null)
      .map((i) => i.kilometrage as number);
    return kms.length ? Math.max(...kms) : null;
  }

  private loadLocalState(): void {
    try {
      const savedPlans = localStorage.getItem(STORAGE_KEY_PLANS);
      this.plans = savedPlans
        ? JSON.parse(savedPlans)
        : [
            {
              id: 1,
              vehiculeId: 1,
              operation: 'Vidange moteur & filtre à huile',
              frequenceKm: 10000,
              frequenceMois: 12,
              dernierKm: 40000,
              derniereDate: '2026-06-15',
              nextKm: 50000,
              nextDate: '2027-06-15',
              responsable: 'Farah — Maintenance',
              active: true,
            },
            {
              id: 2,
              vehiculeId: 2,
              operation: 'Contrôle des freins & plaquettes',
              frequenceKm: 20000,
              frequenceMois: 12,
              dernierKm: 42000,
              derniereDate: '2026-01-10',
              nextKm: 62000,
              nextDate: '2027-01-10',
              responsable: 'Farah — Maintenance',
              active: true,
            },
            {
              id: 3,
              vehiculeId: 3,
              operation: 'Révision complète & courroie',
              frequenceKm: 60000,
              frequenceMois: 24,
              dernierKm: 60000,
              derniereDate: '2025-02-01',
              nextKm: 120000,
              nextDate: '2027-02-01',
              responsable: 'Farah — Maintenance',
              active: true,
            },
          ];

      const savedStock = localStorage.getItem(STORAGE_KEY_STOCK);
      this.stockParts = savedStock
        ? JSON.parse(savedStock)
        : [
            { id: 1, reference: 'FLT-HUILE-01', designation: 'Filtre à huile universel', categorie: 'Filtration', quantite: 18, seuilMinimal: 6, prixUnitaire: 35, fournisseur: 'AutoPièces Tunis' },
            { id: 2, reference: 'PLQ-FRN-AV', designation: 'Plaquettes de frein avant', categorie: 'Freinage', quantite: 4, seuilMinimal: 6, prixUnitaire: 180, fournisseur: 'Brembo TN' },
            { id: 3, reference: 'PN-MICH-17', designation: 'Pneu Michelin 225/45 R17', categorie: 'Pneumatique', quantite: 0, seuilMinimal: 4, prixUnitaire: 340, fournisseur: 'Pneus Express' },
            { id: 4, reference: 'HUI-MOT-5W40', designation: 'Huile moteur 5W40 (4L)', categorie: 'Lubrifiant', quantite: 14, seuilMinimal: 5, prixUnitaire: 95, fournisseur: 'Total Tunisie' },
            { id: 5, reference: 'BAT-VARTA-70', designation: 'Batterie Varta 12V 70Ah', categorie: 'Électrique', quantite: 3, seuilMinimal: 3, prixUnitaire: 280, fournisseur: 'ElectroAuto' },
          ];

      const savedMoves = localStorage.getItem(STORAGE_KEY_MOVES);
      this.stockMoves = savedMoves ? JSON.parse(savedMoves) : [];

      const savedQuotes = localStorage.getItem(STORAGE_KEY_QUOTES);
      this.quotes = savedQuotes
        ? JSON.parse(savedQuotes)
        : [
            { id: 1, vehiculeId: 2, interventionLabel: 'Remplacement freins avant', garageNom: 'Garage Express Charguia', prixPieces: 420, mainOeuvre: 140, prixTotal: 560, delaiJours: 2, garantieMois: 12, qualiteGarage: 4.7, selected: false },
            { id: 2, vehiculeId: 2, interventionLabel: 'Remplacement freins avant', garageNom: 'Auto Service La Marsa', prixPieces: 480, mainOeuvre: 180, prixTotal: 660, delaiJours: 1, garantieMois: 24, qualiteGarage: 4.8, selected: false },
            { id: 3, vehiculeId: 2, interventionLabel: 'Remplacement freins avant', garageNom: 'Centre Mécanique Ariana', prixPieces: 390, mainOeuvre: 120, prixTotal: 510, delaiJours: 4, garantieMois: 6, qualiteGarage: 4.4, selected: false },
          ];

      const savedResolved = localStorage.getItem(STORAGE_KEY_RESOLVED);
      this.resolvedAlertKeys = savedResolved ? JSON.parse(savedResolved) : [];
    } catch {
      // Ignore storage errors if disabled
    }
  }

  private saveLocalState(): void {
    try {
      localStorage.setItem(STORAGE_KEY_PLANS, JSON.stringify(this.plans));
      localStorage.setItem(STORAGE_KEY_STOCK, JSON.stringify(this.stockParts));
      localStorage.setItem(STORAGE_KEY_MOVES, JSON.stringify(this.stockMoves));
      localStorage.setItem(STORAGE_KEY_QUOTES, JSON.stringify(this.quotes));
      localStorage.setItem(STORAGE_KEY_RESOLVED, JSON.stringify(this.resolvedAlertKeys));
    } catch {
      // Ignore storage errors if disabled
    }
  }

  private emptyInterventionForm() {
    return {
      vehiculeId: null as number | null,
      type: 'VIDANGE' as TypeIntervention,
      statut: 'PLANIFIEE' as StatutIntervention,
      kilometrage: null as number | null,
      garageNom: 'Garage Express Charguia',
      coutTotal: null as number | null,
      dateIntervention: new Date().toISOString().slice(0, 10),
    };
  }

  private emptyPiece(): PieceRechange {
    return { reference: '', designation: '', quantite: 1, prixUnitaire: 0 };
  }

  private emptyPlanForm() {
    return {
      vehiculeId: 1,
      operation: 'Vidange moteur',
      frequenceKm: 10000,
      frequenceMois: 12,
      dernierKm: 40000,
      derniereDate: new Date().toISOString().slice(0, 10),
      responsable: 'Farah — Maintenance',
    };
  }

  private emptyStockPart() {
    return {
      reference: '',
      designation: '',
      categorie: 'Filtration',
      quantite: 5,
      seuilMinimal: 3,
      prixUnitaire: 0,
      fournisseur: '',
    };
  }

  private emptyQuoteForm() {
    return {
      vehiculeId: 2,
      interventionLabel: 'Remplacement freins avant',
      garageNom: '',
      prixPieces: 0,
      mainOeuvre: 0,
      delaiJours: 2,
      garantieMois: 12,
      qualiteGarage: 4.5,
    };
  }

  private showSuccess(msg: string): void {
    this.noticeKind = 'ok';
    this.notice = msg;
    this.cdr.markForCheck();
  }

  private showError(msg: string): void {
    this.noticeKind = 'error';
    this.notice = msg;
    this.cdr.markForCheck();
  }

  private extractMessage(err: HttpErrorResponse, fallback: string): string {
    if (err.error && typeof err.error === 'object' && 'message' in err.error && err.error.message) {
      return String(err.error.message);
    }
    if (err.error && typeof err.error === 'object' && 'details' in err.error && err.error.details) {
      return Object.values(err.error.details as Record<string, string>).join(' · ');
    }
    if (typeof err.error === 'string' && err.error.trim()) {
      return err.error;
    }
    return fallback;
  }
}
