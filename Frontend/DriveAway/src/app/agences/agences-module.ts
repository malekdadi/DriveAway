import { CommonModule } from '@angular/common';
import { Component, OnInit, inject, input, signal } from '@angular/core';
import { NgForm } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { DriveForms } from '../validation';
import { AgenceApiService } from './agence-api.service';
import {
  iconForPointType,
  labelForPointType,
  photoForAgence,
  photoForPoint,
} from './agence-media';
import { AgencyMap, AvailableFleet } from './agency-map';
import {
  AgenceFilterParams,
  AgenceRecommandationResponse,
  AgenceRequest,
  AgenceResponse,
  OuvertureResponse,
  PointRetraitRequest,
  PointRetraitResponse,
  ProblemDetail,
  ReseauStatistiquesResponse,
  RetourAutoriseResponse,
  StatutAgence,
  TrajetAllerSimpleResponse,
  TypePointRetrait,
} from './agence.models';

export interface GallerySlide {
  kind: 'agence' | 'point';
  id: string;
  eyebrow: string;
  title: string;
  subtitle: string;
  photo: string;
  meta: string;
  hint?: string;
  point?: PointRetraitResponse;
}

const FALLBACK_AGENCES: AgenceResponse[] = [
  {
    id: 1,
    nom: 'Tunis-Carthage',
    adresse: 'Aéroport International Tunis-Carthage, Zone Arrivées',
    ville: 'Tunis',
    telephone: '+216 71 755 000',
    heureOuverture: '00:00:00',
    heureFermeture: '23:59:59',
    ouvert24h: true,
    joursOuverture: 'LUN,MAR,MER,JEU,VEN,SAM,DIM',
    statut: 'ACTIVE',
    ouverteMaintenant: true,
    latitude: 36.851,
    longitude: 10.2272,
    nombrePointsRetrait: 1,
    pointsRetrait: [
      {
        id: 1,
        agenceId: 1,
        agenceNom: 'Tunis-Carthage',
        agenceVille: 'Tunis',
        nom: 'Terminal 1 — Hall Arrivées',
        adresse: 'Aéroport Tunis-Carthage, Terminal 1, Guichet n°4',
        typePoint: 'AEROPORT',
        retraitAutorise: true,
        retourAutorise: true,
        autreVilleAutorise: true,
        actif: true,
        capaciteMax: 40,
        instructionsAcces: 'À droite après la sortie douane, parking P1.',
        latitude: 36.8512,
        longitude: 10.2275,
      },
    ],
  },
  {
    id: 2,
    nom: 'La Marsa',
    adresse: '14 Avenue Habib Bourguiba, La Marsa',
    ville: 'Tunis',
    telephone: '+216 71 742 310',
    heureOuverture: '08:00:00',
    heureFermeture: '20:00:00',
    ouvert24h: false,
    joursOuverture: 'LUN,MAR,MER,JEU,VEN,SAM',
    statut: 'ACTIVE',
    ouverteMaintenant: true,
    latitude: 36.8784,
    longitude: 10.3247,
    nombrePointsRetrait: 1,
    pointsRetrait: [
      {
        id: 3,
        agenceId: 2,
        agenceNom: 'La Marsa',
        agenceVille: 'Tunis',
        nom: 'Agence Corniche La Marsa',
        adresse: '14 Avenue Habib Bourguiba, La Marsa Plage',
        typePoint: 'CENTRE_VILLE',
        retraitAutorise: true,
        retourAutorise: true,
        autreVilleAutorise: true,
        actif: true,
        capaciteMax: 18,
        instructionsAcces: 'Stationnement réservé devant l’agence.',
        latitude: 36.8784,
        longitude: 10.3247,
      },
    ],
  },
  {
    id: 3,
    nom: 'Sousse',
    adresse: 'Avenue de la Corniche, Boujaafar',
    ville: 'Sousse',
    telephone: '+216 73 228 450',
    heureOuverture: '08:00:00',
    heureFermeture: '19:00:00',
    ouvert24h: false,
    joursOuverture: 'LUN,MAR,MER,JEU,VEN,SAM',
    statut: 'ACTIVE',
    ouverteMaintenant: true,
    latitude: 35.8256,
    longitude: 10.6369,
    nombrePointsRetrait: 1,
    pointsRetrait: [
      {
        id: 5,
        agenceId: 3,
        agenceNom: 'Sousse',
        agenceVille: 'Sousse',
        nom: 'Corniche Boujaafar',
        adresse: 'Avenue de la Corniche, face hôtel Riadh Palms',
        typePoint: 'CENTRE_VILLE',
        retraitAutorise: true,
        retourAutorise: true,
        autreVilleAutorise: true,
        actif: true,
        capaciteMax: 22,
        instructionsAcces: 'Guichet principal au rez-de-chaussée.',
        latitude: 35.8256,
        longitude: 10.6369,
      },
    ],
  },
];

@Component({
  selector: 'app-agences-module',
  imports: [CommonModule, DriveForms, RouterLink, AgencyMap, AvailableFleet],
  templateUrl: './agences-module.html',
  styleUrl: './agences-module.css',
})
export class AgencesModule implements OnInit {
  private readonly api = inject(AgenceApiService);

  protected readonly agences = signal<AgenceResponse[]>(FALLBACK_AGENCES);
  protected readonly stats = signal<ReseauStatistiquesResponse | null>(null);
  protected readonly backendConnected = signal(false);
  protected readonly loading = signal(false);
  readonly admin = input(false);

  protected readonly problem = signal<ProblemDetail | null>(null);
  protected readonly successMessage = signal('');

  // Galerie photo (modale Astra)
  protected readonly galleryAgence = signal<AgenceResponse | null>(null);
  protected readonly gallerySlides = signal<GallerySlide[]>([]);
  protected readonly activeSlideIndex = signal(0);

  // Filtres client (query strings)
  protected filterVille = '';
  protected filterNom = '';
  protected filterStatut: StatutAgence | '' = '';
  protected filterTypePoint: TypePointRetrait | '' = '';
  protected filterOuverteMaintenant = false;
  protected filterAutreVille = false;
  protected sortBy = 'nom';
  protected sortDirection: 'asc' | 'desc' = 'asc';
  protected sortKey = 'nom:asc';

  // Proximite GPS (Haversine)
  protected proxLat = 36.851;
  protected proxLng = 10.2272;
  protected proxRayonKm = 25;
  protected readonly distancesByAgenceId = signal<Record<number, number>>({});
  protected readonly proximiteActive = signal(false);

  // Verifications metiers par agence
  protected checkDateHeure = new Date(Date.now() - new Date().getTimezoneOffset() * 60000)
    .toISOString()
    .slice(0, 16);
  protected readonly ouvertureResults = signal<Record<number, OuvertureResponse>>({});
  protected readonly retourResults = signal<Record<number, RetourAutoriseResponse>>({});

  // Métiers avancés : Recommandation (/100) + Simulateur Aller-Simple OSRM + Pass PDF/QR
  protected readonly smartTab = signal<'recommandation' | 'trajet'>('recommandation');
  protected recoTypePoint: TypePointRetrait | '' = '';
  protected recoAutreVille = false;
  protected recoUseLocation = true;
  protected readonly recoLoading = signal(false);
  protected readonly recommandations = signal<AgenceRecommandationResponse[]>([]);

  protected trajetDepartId: number | null = 1;
  protected trajetRetourId: number | null = 3;
  protected readonly trajetLoading = signal(false);
  protected readonly trajetResult = signal<TrajetAllerSimpleResponse | null>(null);

  // Formulaire CRUD Agence
  protected editingAgenceId: number | null = null;
  protected agenceForm: AgenceRequest = this.emptyAgenceForm();
  protected readonly savingAgence = signal(false);

  // Formulaire PATCH Horaires
  protected horairesTargetId: number | null = null;
  protected horairesForm = {
    heureOuverture: '08:00',
    heureFermeture: '19:00',
    ouvert24h: false,
    joursOuverture: 'LUN,MAR,MER,JEU,VEN,SAM',
  };

  // Formulaire CRUD Point de retrait
  protected pointAgenceId: number | null = null;
  protected editingPointId: number | null = null;
  protected pointForm: PointRetraitRequest = this.emptyPointForm();
  protected readonly savingPoint = signal(false);

  protected readonly statuts: StatutAgence[] = [
    'ACTIVE',
    'FERMEE_TEMPORAIREMENT',
    'FERMEE_DEFINITIVEMENT',
  ];
  protected readonly typesPoint: TypePointRetrait[] = [
    'AEROPORT',
    'CENTRE_VILLE',
    'PORT',
    'GARE',
    'HOTEL',
  ];

  ngOnInit(): void {
    if (this.api.isHttpAvailable) {
      this.refreshAll();
    }
  }

  protected refreshAll(): void {
    this.clearMessages();
    this.loadAgences();
    this.loadStatistiques();
  }

  protected selectTypePill(type: TypePointRetrait | ''): void {
    this.filterTypePoint = type;
    if (this.api.isHttpAvailable) {
      this.loadAgences();
    } else {
      this.agences.set(this.filterFallback());
    }
  }

  protected onSortChange(key: string): void {
    this.sortKey = key;
    const [by, dir] = key.split(':');
    this.sortBy = by || 'nom';
    this.sortDirection = dir === 'desc' ? 'desc' : 'asc';
    this.loadAgences();
  }

  protected openGallery(
    agence: AgenceResponse,
    focusPoint: PointRetraitResponse | null,
    dialog: HTMLDialogElement,
  ): void {
    const slides: GallerySlide[] = [
      {
        kind: 'agence',
        id: `ag-${agence.id}`,
        eyebrow: `${agence.ville.toUpperCase()} · AGENCE DRIVEAWAY`,
        title: agence.nom,
        subtitle: agence.adresse,
        photo: photoForAgence(agence),
        meta: `${this.formatHours(agence)} · ${agence.joursOuverture} · ${agence.telephone}`,
      },
      ...agence.pointsRetrait.map((pt): GallerySlide => ({
        kind: 'point',
        id: `pt-${pt.id}`,
        eyebrow: `${labelForPointType(pt.typePoint).toUpperCase()} · ${agence.nom.toUpperCase()}`,
        title: pt.nom,
        subtitle: pt.adresse,
        photo: photoForPoint(pt),
        meta: `${labelForPointType(pt.typePoint)} · Capacité ${pt.capaciteMax} places`,
        hint: pt.instructionsAcces ?? undefined,
        point: pt,
      })),
    ];

    const startIndex = focusPoint
      ? Math.max(
          0,
          slides.findIndex((s) => s.id === `pt-${focusPoint.id}`),
        )
      : 0;

    this.galleryAgence.set(agence);
    this.gallerySlides.set(slides);
    this.activeSlideIndex.set(startIndex);
    dialog.showModal?.();
  }

  protected activeSlide(): GallerySlide | null {
    const slides = this.gallerySlides();
    return slides[this.activeSlideIndex()] ?? slides[0] ?? null;
  }

  protected loadAgences(): void {
    if (!this.api.isHttpAvailable) return;
    this.loading.set(true);
    this.proximiteActive.set(false);
    this.distancesByAgenceId.set({});

    const params: AgenceFilterParams = {
      ville: this.filterVille,
      nom: this.filterNom,
      statut: this.filterStatut,
      typePoint: this.filterTypePoint,
      ouverteMaintenant: this.filterOuverteMaintenant ? true : undefined,
      autreVilleAutorise: this.filterAutreVille ? true : undefined,
      sortBy: this.sortBy,
      direction: this.sortDirection,
    };

    this.api.findAll(params).subscribe({
      next: (list) => {
        this.agences.set(list);
        this.backendConnected.set(true);
        this.loading.set(false);
        if (this.pointAgenceId === null && list.length > 0) {
          this.pointAgenceId = list[0].id;
        }
        if (list.length > 0 && !list.some((a) => a.id === this.trajetDepartId)) {
          this.trajetDepartId = list[0].id;
        }
        if (list.length > 1 && !list.some((a) => a.id === this.trajetRetourId)) {
          this.trajetRetourId = list[Math.min(2, list.length - 1)].id;
        }
      },
      error: (err) => {
        this.loading.set(false);
        this.backendConnected.set(false);
        this.agences.set(this.admin() ? [] : this.filterFallback());
        const pd = this.api.extractProblem(err);
        if (pd.status !== 0) {
          this.problem.set(pd);
        }
      },
    });
  }

  protected loadStatistiques(): void {
    if (!this.api.isHttpAvailable) return;
    this.api.getStatistiques().subscribe({
      next: (s) => this.stats.set(s),
      error: () => this.stats.set(null),
    });
  }

  protected resetFilters(): void {
    this.filterVille = '';
    this.filterNom = '';
    this.filterStatut = '';
    this.filterTypePoint = '';
    this.filterOuverteMaintenant = false;
    this.filterAutreVille = false;
    this.sortBy = 'nom';
    this.sortDirection = 'asc';
    this.sortKey = 'nom:asc';
    this.loadAgences();
  }

  protected searchProximite(): void {
    if (!this.api.isHttpAvailable) return;
    this.clearMessages();
    this.loading.set(true);
    this.api.findProximite(this.proxLat, this.proxLng, this.proxRayonKm, true).subscribe({
      next: (items) => {
        const map: Record<number, number> = {};
        for (const item of items) {
          map[item.agence.id] = item.distanceKm;
        }
        this.distancesByAgenceId.set(map);
        this.agences.set(items.map((i) => i.agence));
        this.proximiteActive.set(true);
        this.backendConnected.set(true);
        this.loading.set(false);
      },
      error: (err) => {
        this.loading.set(false);
        this.problem.set(this.api.extractProblem(err));
      },
    });
  }

  protected onMapUserLocated(pos: { latitude: number; longitude: number }): void {
    this.proxLat = Number(pos.latitude.toFixed(4));
    this.proxLng = Number(pos.longitude.toFixed(4));
  }

  protected useBrowserLocation(): void {
    const useSavedOrPrompt = () => {
      try {
        const saved = localStorage.getItem('driveaway.userPos.v2');
        if (saved) {
          const parsed = JSON.parse(saved) as { latitude?: number; longitude?: number };
          if (Number.isFinite(parsed.latitude) && Number.isFinite(parsed.longitude)) {
            this.proxLat = Number(parsed.latitude!.toFixed(4));
            this.proxLng = Number(parsed.longitude!.toFixed(4));
            this.searchProximite();
            return;
          }
        }
      } catch {
        // ignore storage errors
      }
      this.problem.set({
        title: 'Position GPS non autorisée',
        detail:
          'Autorisez la localisation du navigateur, ou recherchez votre ville/quartier sur la carte ci-dessus (ex : Radès).',
      });
    };

    if (typeof navigator === 'undefined' || !navigator.geolocation) {
      useSavedOrPrompt();
      return;
    }
    navigator.geolocation.getCurrentPosition(
      (pos) => {
        this.proxLat = Number(pos.coords.latitude.toFixed(4));
        this.proxLng = Number(pos.coords.longitude.toFixed(4));
        this.searchProximite();
      },
      () => useSavedOrPrompt(),
      { enableHighAccuracy: true, timeout: 8000, maximumAge: 30000 },
    );
  }

  protected checkOuverture(agenceId: number): void {
    if (!this.api.isHttpAvailable) return;
    this.clearMessages();
    const iso = this.checkDateHeure ? `${this.checkDateHeure}:00` : undefined;
    this.api.verifierOuverture(agenceId, iso).subscribe({
      next: (res) => this.ouvertureResults.update((prev) => ({ ...prev, [agenceId]: res })),
      error: (err) => this.problem.set(this.api.extractProblem(err)),
    });
  }

  protected checkRetour(agenceId: number, autreVille: boolean): void {
    if (!this.api.isHttpAvailable) return;
    this.clearMessages();
    this.api.verifierRetourAutorise(agenceId, autreVille).subscribe({
      next: (res) => this.retourResults.update((prev) => ({ ...prev, [agenceId]: res })),
      error: (err) => this.problem.set(this.api.extractProblem(err)),
    });
  }

  protected runRecommandation(): void {
    if (!this.api.isHttpAvailable) return;
    this.clearMessages();
    this.recoLoading.set(true);
    const iso = this.checkDateHeure ? `${this.checkDateHeure}:00` : undefined;
    this.api
      .recommanderAgences({
        latitude: this.recoUseLocation ? this.proxLat : null,
        longitude: this.recoUseLocation ? this.proxLng : null,
        dateHeure: iso,
        autreVille: this.recoAutreVille,
        typePoint: this.recoTypePoint,
        limit: 3,
      })
      .subscribe({
        next: (rows) => {
          this.recommandations.set(rows);
          this.recoLoading.set(false);
        },
        error: (err) => {
          this.recoLoading.set(false);
          this.problem.set(this.api.extractProblem(err));
        },
      });
  }

  protected runTrajetAllerSimple(): void {
    if (!this.api.isHttpAvailable || this.trajetDepartId === null || this.trajetRetourId === null) {
      return;
    }
    this.clearMessages();
    this.trajetLoading.set(true);
    this.api.calculerTrajet(this.trajetDepartId, this.trajetRetourId).subscribe({
      next: (res) => {
        this.trajetResult.set(res);
        this.trajetLoading.set(false);
      },
      error: (err) => {
        this.trajetLoading.set(false);
        this.problem.set(this.api.extractProblem(err));
      },
    });
  }

  protected clearTrajet(): void {
    this.trajetResult.set(null);
  }

  protected passPdfUrl(agenceId: number, pointId: number): string {
    return this.api.passPdfUrl(agenceId, pointId);
  }

  protected formatDuration(minutes: number): string {
    if (minutes <= 0) return '0 min';
    const h = Math.floor(minutes / 60);
    const m = minutes % 60;
    return h > 0 ? `${h} h ${String(m).padStart(2, '0')} min` : `${m} min`;
  }

  protected simulatedRouteLabel(): string {
    const tr = this.trajetResult();
    if (!tr) return '';
    return `${tr.agenceDepartNom} → ${tr.agenceRetourNom} · ${tr.distanceRouteKm} km · ${this.formatDuration(tr.dureeMinutes)} · ${tr.fraisAllerSimpleDt} DT`;
  }

  // ==================== CRUD Agences ====================

  protected isBlank(value: unknown): boolean {
    return value === null || value === undefined || String(value).trim() === '';
  }

  protected onOuvert24hChange(open24h: boolean): void {
    if (open24h) {
      this.agenceForm.heureOuverture = '00:00';
      this.agenceForm.heureFermeture = '23:59';
    }
  }

  protected onPointRetourChange(retour: boolean): void {
    if (!retour) {
      this.pointForm.autreVilleAutorise = false;
    }
  }

  protected onPointInterChange(inter: boolean): void {
    if (inter) {
      this.pointForm.retourAutorise = true;
    }
  }

  protected startEditAgence(agence: AgenceResponse, formEl?: HTMLElement, form?: NgForm): void {
    this.clearMessages();
    this.editingAgenceId = agence.id;
    this.agenceForm = {
      nom: agence.nom,
      adresse: agence.adresse,
      ville: agence.ville,
      telephone: agence.telephone,
      heureOuverture: this.toTimeInput(agence.heureOuverture),
      heureFermeture: this.toTimeInput(agence.heureFermeture),
      ouvert24h: agence.ouvert24h,
      joursOuverture: agence.joursOuverture,
      statut: agence.statut,
      latitude: agence.latitude,
      longitude: agence.longitude,
    };
    this.clearFormErrors(form);
    this.focusForm(formEl);
  }

  protected cancelEditAgence(form?: NgForm): void {
    this.editingAgenceId = null;
    this.agenceForm = this.emptyAgenceForm();
    this.clearFormErrors(form);
  }

  protected submitAgence(form?: NgForm): void {
    if (!this.api.isHttpAvailable || this.savingAgence()) return;
    this.clearMessages();
    this.savingAgence.set(true);
    const wasEditing = this.editingAgenceId !== null;
    const payload: AgenceRequest = {
      ...this.agenceForm,
      heureOuverture: this.normalizeTime(this.agenceForm.heureOuverture),
      heureFermeture: this.normalizeTime(this.agenceForm.heureFermeture),
      latitude: this.toNullableNumber(this.agenceForm.latitude),
      longitude: this.toNullableNumber(this.agenceForm.longitude),
    };

    const obs =
      this.editingAgenceId !== null
        ? this.api.updateAgence(this.editingAgenceId, payload)
        : this.api.createAgence(payload);

    obs.subscribe({
      next: (saved) => {
        this.savingAgence.set(false);
        this.successMessage.set(
          wasEditing
            ? `Agence « ${saved.nom} » mise à jour.`
            : `Agence « ${saved.nom} » créée avec succès.`,
        );
        this.cancelEditAgence(form);
        this.loadAgences();
        this.loadStatistiques();
      },
      error: (err) => {
        this.savingAgence.set(false);
        this.problem.set(this.api.extractProblem(err));
      },
    });
  }

  protected changeStatut(agence: AgenceResponse, statut: StatutAgence): void {
    if (!this.api.isHttpAvailable) return;
    this.clearMessages();
    this.api.updateStatut(agence.id, statut).subscribe({
      next: (updated) => {
        this.successMessage.set(`Statut de « ${updated.nom} » passé à ${updated.statut}.`);
        this.loadAgences();
        this.loadStatistiques();
      },
      error: (err) => this.problem.set(this.api.extractProblem(err)),
    });
  }

  protected openHorairesEditor(agence: AgenceResponse): void {
    this.horairesTargetId = agence.id;
    this.horairesForm = {
      heureOuverture: this.toTimeInput(agence.heureOuverture),
      heureFermeture: this.toTimeInput(agence.heureFermeture),
      ouvert24h: agence.ouvert24h,
      joursOuverture: agence.joursOuverture,
    };
  }

  protected submitHorairesPatch(): void {
    if (!this.api.isHttpAvailable || this.horairesTargetId === null) return;
    this.clearMessages();
    this.api
      .updateHoraires(this.horairesTargetId, {
        heureOuverture: this.normalizeTime(this.horairesForm.heureOuverture),
        heureFermeture: this.normalizeTime(this.horairesForm.heureFermeture),
        ouvert24h: this.horairesForm.ouvert24h,
        joursOuverture: this.horairesForm.joursOuverture,
      })
      .subscribe({
        next: (updated) => {
          this.successMessage.set(`Horaires de « ${updated.nom} » mis à jour.`);
          this.horairesTargetId = null;
          this.loadAgences();
        },
        error: (err) => this.problem.set(this.api.extractProblem(err)),
      });
  }

  protected removeAgence(agence: AgenceResponse): void {
    if (!confirm('Supprimer ' + agence.nom + ' ?')) return;
    if (!this.api.isHttpAvailable) return;
    this.clearMessages();
    this.api.deleteAgence(agence.id).subscribe({
      next: () => {
        this.successMessage.set(`Agence « ${agence.nom} » supprimée.`);
        this.loadAgences();
        this.loadStatistiques();
      },
      error: (err) => this.problem.set(this.api.extractProblem(err)),
    });
  }

  // ==================== CRUD Points de retrait ====================

  protected startEditPoint(point: PointRetraitResponse, formEl?: HTMLElement, form?: NgForm): void {
    this.clearMessages();
    this.pointAgenceId = point.agenceId;
    this.editingPointId = point.id;
    this.pointForm = {
      nom: point.nom,
      adresse: point.adresse,
      typePoint: point.typePoint,
      retraitAutorise: point.retraitAutorise,
      retourAutorise: point.retourAutorise,
      autreVilleAutorise: point.autreVilleAutorise,
      actif: point.actif,
      capaciteMax: point.capaciteMax,
      instructionsAcces: point.instructionsAcces,
      latitude: point.latitude,
      longitude: point.longitude,
    };
    this.clearFormErrors(form);
    this.focusForm(formEl);
  }

  protected cancelEditPoint(form?: NgForm): void {
    this.editingPointId = null;
    this.pointForm = this.emptyPointForm();
    this.clearFormErrors(form);
  }

  protected submitPoint(form?: NgForm): void {
    if (!this.api.isHttpAvailable || this.pointAgenceId === null || this.savingPoint()) return;
    this.clearMessages();
    this.savingPoint.set(true);
    const wasEditing = this.editingPointId !== null;
    const payload: PointRetraitRequest = {
      ...this.pointForm,
      latitude: this.toNullableNumber(this.pointForm.latitude),
      longitude: this.toNullableNumber(this.pointForm.longitude),
    };

    const obs =
      this.editingPointId !== null
        ? this.api.updatePoint(this.pointAgenceId, this.editingPointId, payload)
        : this.api.createPoint(this.pointAgenceId, payload);

    obs.subscribe({
      next: (saved) => {
        this.savingPoint.set(false);
        this.successMessage.set(
          wasEditing
            ? `Point « ${saved.nom} » mis à jour.`
            : `Point « ${saved.nom} » ajouté à l’agence.`,
        );
        this.cancelEditPoint(form);
        this.loadAgences();
        this.loadStatistiques();
      },
      error: (err) => {
        this.savingPoint.set(false);
        this.problem.set(this.api.extractProblem(err));
      },
    });
  }

  protected togglePointFlag(
    point: PointRetraitResponse,
    field: 'retraitAutorise' | 'retourAutorise' | 'autreVilleAutorise' | 'actif',
  ): void {
    if (!this.api.isHttpAvailable) return;
    this.clearMessages();
    const nextValue = !point[field];
    const patch: Record<string, boolean> = { [field]: nextValue };
    if (field === 'retourAutorise' && !nextValue && point.autreVilleAutorise) {
      patch['autreVilleAutorise'] = false;
    }
    if (field === 'autreVilleAutorise' && nextValue && !point.retourAutorise) {
      patch['retourAutorise'] = true;
    }
    this.api.updatePointParametres(point.agenceId, point.id, patch).subscribe({
      next: (updated) => {
        this.successMessage.set(`Paramètre « ${field} » mis à jour sur « ${updated.nom} ».`);
        this.loadAgences();
        this.loadStatistiques();
      },
      error: (err) => this.problem.set(this.api.extractProblem(err)),
    });
  }

  protected removePoint(point: PointRetraitResponse): void {
    if (!confirm('Supprimer ' + point.nom + ' ?')) return;
    if (!this.api.isHttpAvailable) return;
    this.clearMessages();
    this.api.deletePoint(point.agenceId, point.id).subscribe({
      next: () => {
        this.successMessage.set(`Point « ${point.nom} » supprimé.`);
        this.loadAgences();
        this.loadStatistiques();
      },
      error: (err) => this.problem.set(this.api.extractProblem(err)),
    });
  }

  // ==================== Helpers d'affichage & médias ====================

  protected agencyPhoto(agence: AgenceResponse): string {
    return photoForAgence(agence);
  }

  protected pointPhoto(point: PointRetraitResponse): string {
    return photoForPoint(point);
  }

  protected pointTypeLabel(type: TypePointRetrait): string {
    return labelForPointType(type);
  }

  protected pointTypeIcon(type: TypePointRetrait): string {
    return iconForPointType(type);
  }

  protected formatHours(agence: AgenceResponse): string {
    if (agence.ouvert24h) return 'Ouverte 24h/24';
    return `${agence.heureOuverture.slice(0, 5)} – ${agence.heureFermeture.slice(0, 5)}`;
  }

  protected statusLabel(statut: StatutAgence): string {
    if (statut === 'ACTIVE') return 'Active';
    if (statut === 'FERMEE_TEMPORAIREMENT') return 'Fermée temporairement';
    return 'Fermée définitivement';
  }

  private clearMessages(): void {
    this.problem.set(null);
    this.successMessage.set('');
  }

  private clearFormErrors(form?: NgForm): void {
    if (!form) return;
    const reset = () => {
      form.form.markAsPristine();
      form.form.markAsUntouched();
      Object.values(form.controls).forEach((c) => {
        c.markAsPristine();
        c.markAsUntouched();
      });
    };
    reset();
    queueMicrotask(reset);
  }

  private focusForm(el?: HTMLElement): void {
    if (!el) return;
    el.scrollIntoView?.({ behavior: 'smooth', block: 'center' });
    setTimeout(() => {
      el.querySelector<HTMLInputElement>('input:not([disabled])')?.focus?.({ preventScroll: true });
    }, 180);
  }

  private filterFallback(): AgenceResponse[] {
    return FALLBACK_AGENCES.filter((a) => {
      if (this.filterVille && !a.ville.toLowerCase().includes(this.filterVille.toLowerCase()))
        return false;
      if (this.filterNom && !a.nom.toLowerCase().includes(this.filterNom.toLowerCase()))
        return false;
      if (this.filterStatut && a.statut !== this.filterStatut) return false;
      if (
        this.filterTypePoint &&
        !a.pointsRetrait.some((p) => p.typePoint === this.filterTypePoint)
      )
        return false;
      return true;
    });
  }

  private emptyAgenceForm(): AgenceRequest {
    return {
      nom: '',
      adresse: '',
      ville: '',
      telephone: '+216 ',
      heureOuverture: '08:00',
      heureFermeture: '19:00',
      ouvert24h: false,
      joursOuverture: 'LUN,MAR,MER,JEU,VEN,SAM',
      statut: 'ACTIVE',
      latitude: null,
      longitude: null,
    };
  }

  private emptyPointForm(): PointRetraitRequest {
    return {
      nom: '',
      adresse: '',
      typePoint: 'CENTRE_VILLE',
      retraitAutorise: true,
      retourAutorise: true,
      autreVilleAutorise: false,
      actif: true,
      capaciteMax: 20,
      instructionsAcces: '',
      latitude: null,
      longitude: null,
    };
  }

  private toTimeInput(value: string): string {
    return value ? value.slice(0, 5) : '08:00';
  }

  private normalizeTime(value: string): string {
    if (!value) return '08:00:00';
    return value.length === 5 ? `${value}:00` : value;
  }

  private toNullableNumber(value: unknown): number | null {
    if (value === '' || value === null || value === undefined) return null;
    const n = Number(value);
    return Number.isFinite(n) ? n : null;
  }
}
