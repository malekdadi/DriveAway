import { TestBed } from '@angular/core/testing';
import { ActivatedRoute, convertToParamMap } from '@angular/router';
import { NEVER, of, throwError } from 'rxjs';
import { MaintenanceComponent } from './maintenance.component';
import { MaintenanceService } from './maintenance.service';

it('keeps dashboard statistics visible when detail endpoints fail', () => {
  const service = {
    getDashboard: () =>
      of({
        totalInterventions: 5,
        interventionsPlanifiees: 1,
        interventionsEnCours: 1,
        interventionsTerminees: 3,
        vehiculesImmobilises: 2,
        coutTotalGlobal: 4685,
      }),
    listerInterventions: () => throwError(() => new Error('HTTP 500')),
    listerImmobilisations: () => throwError(() => new Error('HTTP 500')),
    getGaragesProches: () => throwError(() => new Error('HTTP 500')),
    listerPlans: () => throwError(() => new Error('HTTP 500')),
    listerAlertes: () => throwError(() => new Error('HTTP 500')),
    getMeteoTunis: () => of(null),
  };
  TestBed.configureTestingModule({
    imports: [MaintenanceComponent],
    providers: [
      { provide: ActivatedRoute, useValue: { queryParamMap: of(convertToParamMap({})) } },
      { provide: MaintenanceService, useValue: service },
    ],
  });

  const fixture = TestBed.createComponent(MaintenanceComponent);
  fixture.detectChanges();

  const root = fixture.nativeElement as HTMLElement;
  const values = Array.from(root.querySelectorAll<HTMLElement>('.m-kpis dd'), (element) =>
    element.textContent?.replace(/\D/g, ''),
  );
  expect(values).toEqual(['1', '1', '3', '2', '3', '4685']);
  expect(fixture.nativeElement.textContent).toContain('listes indisponibles');
  expect(fixture.nativeElement.textContent).toContain('Liste des interventions indisponible');
  expect(fixture.nativeElement.textContent).not.toContain('Aucune intervention enregistrée.');
  const lowPriorityBadges = Array.from(root.querySelectorAll<HTMLElement>('.maint-badge')).filter(
    (badge) => badge.textContent?.trim() === 'FAIBLE',
  );
  expect(lowPriorityBadges.length).toBeGreaterThan(0);
  expect(lowPriorityBadges.every((badge) => badge.classList.contains('badge-warn'))).toBe(true);
});

it('offers all repair-order report formats in the Reports section', () => {
  const intervention = {
    id: 5,
    vehiculeId: 1,
    type: 'VIDANGE' as const,
    statut: 'TERMINEE' as const,
    dateIntervention: '2026-12-01T10:00:00',
    kilometrage: 45000,
    coutTotal: 130,
    garageNom: 'Garage Express Charguia',
    pieces: [],
  };
  const service = {
    getDashboard: () =>
      of({
        totalInterventions: 1,
        interventionsPlanifiees: 0,
        interventionsEnCours: 0,
        interventionsTerminees: 1,
        vehiculesImmobilises: 0,
        coutTotalGlobal: 130,
      }),
    listerInterventions: () => of([intervention]),
    listerImmobilisations: () => of([]),
    getGaragesProches: () => of([]),
    listerPlans: () => of([]),
    listerAlertes: () => of([]),
    getMeteoTunis: () => of(null),
    repairOrderUrl: (id: number, format: string) =>
      `/api/maintenance/interventions/${id}/repair-order.${format}`,
  };
  TestBed.configureTestingModule({
    imports: [MaintenanceComponent],
    providers: [
      { provide: ActivatedRoute, useValue: { queryParamMap: of(convertToParamMap({})) } },
      { provide: MaintenanceService, useValue: service },
    ],
  });

  const fixture = TestBed.createComponent(MaintenanceComponent);
  fixture.detectChanges();
  const root = fixture.nativeElement as HTMLElement;
  const reportsButton = Array.from(root.querySelectorAll<HTMLButtonElement>('.m-side-btn')).find(
    (button) => button.textContent?.includes('Rapports'),
  );
  expect(reportsButton).toBeDefined();
  reportsButton!.click();
  fixture.detectChanges();

  const downloads = Array.from(root.querySelectorAll<HTMLAnchorElement>('.m-actions a'));
  expect(downloads.map((link) => link.getAttribute('href'))).toEqual([
    '/api/maintenance/interventions/5/repair-order.pdf',
    '/api/maintenance/interventions/5/repair-order.doc',
    '/api/maintenance/interventions/5/repair-order.txt',
    '/api/maintenance/interventions/5/repair-order.csv',
  ]);
});

it('shows preloaded demo statistics when the dashboard API is unreachable', () => {
  const unavailable = () => throwError(() => new Error('network unavailable'));
  TestBed.configureTestingModule({
    imports: [MaintenanceComponent],
    providers: [
      { provide: ActivatedRoute, useValue: { queryParamMap: of(convertToParamMap({})) } },
      {
        provide: MaintenanceService,
        useValue: {
          getDashboard: unavailable,
          listerInterventions: unavailable,
          listerImmobilisations: unavailable,
          getGaragesProches: unavailable,
          listerPlans: unavailable,
          listerAlertes: unavailable,
          getMeteoTunis: () => of(null),
        },
      },
    ],
  });

  const fixture = TestBed.createComponent(MaintenanceComponent);
  fixture.detectChanges();
  const root = fixture.nativeElement as HTMLElement;
  const values = Array.from(root.querySelectorAll<HTMLElement>('.m-kpis dd'), (element) =>
    element.textContent?.replace(/\D/g, ''),
  );
  expect(values).toEqual(['1', '1', '3', '2', '3', '4685']);
  expect(root.textContent).toContain('données de démonstration préchargées');
});

it('shows loading instead of empty Planning and Interventions while their data is pending', () => {
  const service = {
    getDashboard: () => of(null),
    listerInterventions: () => NEVER,
    listerImmobilisations: () => of([]),
    getGaragesProches: () => of([]),
    listerPlans: () => of([]),
    listerAlertes: () => of([]),
    getMeteoTunis: () => of(null),
  };
  TestBed.configureTestingModule({
    imports: [MaintenanceComponent],
    providers: [
      {
        provide: ActivatedRoute,
        useValue: { queryParamMap: of(convertToParamMap({ section: 'interventions' })) },
      },
      { provide: MaintenanceService, useValue: service },
    ],
  });

  const fixture = TestBed.createComponent(MaintenanceComponent);
  fixture.detectChanges();
  const root = fixture.nativeElement as HTMLElement;
  expect(root.textContent).toContain('Chargement des interventions…');
  expect(root.textContent).not.toContain('Aucune intervention trouvée.');

  const planningButton = Array.from(root.querySelectorAll<HTMLButtonElement>('.m-side-btn')).find(
    (button) => button.textContent?.includes('Planning & Immo.'),
  );
  expect(planningButton).toBeDefined();
  planningButton!.click();
  fixture.detectChanges();
  expect(root.textContent).toContain('Chargement du planning…');
});

it('generates the selected QR code for vehicle IDs returned by the full fleet list', () => {
  const service = {
    getDashboard: () =>
      of({
        totalInterventions: 0,
        interventionsPlanifiees: 0,
        interventionsEnCours: 0,
        interventionsTerminees: 0,
        vehiculesImmobilises: 0,
        coutTotalGlobal: 0,
      }),
    listerInterventions: () => of([]),
    listerImmobilisations: () => of([]),
    getGaragesProches: () => of([]),
    listerPlans: () => of([]),
    listerAlertes: () => of([]),
    listerVehiculeIds: () => of([2, 8]),
    qrCodeUrl: (id: number) => `/api/maintenance/vehicles/${id}/qr`,
    getMeteoTunis: () => of(null),
  };
  TestBed.configureTestingModule({
    imports: [MaintenanceComponent],
    providers: [
      {
        provide: ActivatedRoute,
        useValue: { queryParamMap: of(convertToParamMap({ section: 'sante' })) },
      },
      { provide: MaintenanceService, useValue: service },
    ],
  });

  const fixture = TestBed.createComponent(MaintenanceComponent);
  fixture.detectChanges();
  const root = fixture.nativeElement as HTMLElement;
  expect(root.querySelector('.m-qr-id-form input[name="qrVehicleId"]')).not.toBeNull();
  const vehicleButton = Array.from(root.querySelectorAll<HTMLButtonElement>('.m-veh-pill')).find(
    (button) => button.textContent?.includes('Véhicule #8'),
  );
  expect(vehicleButton).toBeDefined();
  vehicleButton!.click();
  fixture.detectChanges();

  expect(root.querySelector<HTMLImageElement>('.m-qr-img')?.getAttribute('src')).toBe(
    '/api/maintenance/vehicles/8/qr',
  );
  expect(root.querySelector('.m-qr-url code')?.textContent).toContain('/maintenance/vehicle/8');
});

it('plots garages returned by OpenStreetMap alongside partner garages', async () => {
  const map = {
    setView() {
      return this;
    },
    remove() {},
  };
  const tileLayer = {
    addTo() {
      return this;
    },
  };
  const marker = {
    bindPopup() {
      return this;
    },
    addTo() {
      return this;
    },
  };
  const markerLocations: [number, number][] = [];
  const originalLeaflet = window.L;
  window.L = {
    map: () => map,
    tileLayer: () => tileLayer,
    marker: (location) => {
      markerLocations.push(location);
      return marker;
    },
  };

  const service = {
    getDashboard: () =>
      of({
        totalInterventions: 0,
        interventionsPlanifiees: 0,
        interventionsEnCours: 0,
        interventionsTerminees: 0,
        vehiculesImmobilises: 0,
        coutTotalGlobal: 0,
      }),
    listerInterventions: () => of([]),
    listerImmobilisations: () => of([]),
    getGaragesProches: () =>
      of([
        {
          nomGarage: 'Garage Express Charguia',
          adresse: 'Zone Industrielle Charguia, Tunis',
          distanceKm: 2,
          dureeMinutes: 5,
        },
      ]),
    findNearbyOpenStreetMapGarages: () =>
      of([
        {
          id: 12,
          nomGarage: 'Garage OSM',
          adresse: 'Ariana',
          lat: 36.87,
          lon: 10.19,
        },
      ]),
    listerPlans: () => of([]),
    listerAlertes: () => of([]),
    getMeteoTunis: () => of(null),
  };

  TestBed.configureTestingModule({
    imports: [MaintenanceComponent],
    providers: [
      {
        provide: ActivatedRoute,
        useValue: { queryParamMap: of(convertToParamMap({ section: 'garages' })) },
      },
      { provide: MaintenanceService, useValue: service },
    ],
  });

  try {
    const fixture = TestBed.createComponent(MaintenanceComponent);
    fixture.detectChanges();
    await new Promise((resolve) => setTimeout(resolve, 10));
    fixture.detectChanges();

    expect(markerLocations).toContainEqual([36.87, 10.19]);
    expect(markerLocations).toContainEqual([36.8468, 10.2072]);
    expect(fixture.nativeElement.textContent).toContain('1 garage(s) OpenStreetMap trouvé(s)');
  } finally {
    window.L = originalLeaflet;
  }
});

it('searches and opens the matching partner garage from the global search', () => {
  const service = {
    getDashboard: () =>
      of({
        totalInterventions: 0,
        interventionsPlanifiees: 0,
        interventionsEnCours: 0,
        interventionsTerminees: 0,
        vehiculesImmobilises: 0,
        coutTotalGlobal: 0,
      }),
    listerInterventions: () => of([]),
    listerImmobilisations: () => of([]),
    getGaragesProches: () =>
      of([
        {
          nomGarage: 'Garage Express Charguia',
          adresse: 'Zone Industrielle Charguia, Tunis',
          distanceKm: 2.3,
          dureeMinutes: 7,
        },
      ]),
    listerPlans: () => of([]),
    listerAlertes: () => of([]),
    getMeteoTunis: () => of(null),
  };
  TestBed.configureTestingModule({
    imports: [MaintenanceComponent],
    providers: [
      { provide: ActivatedRoute, useValue: { queryParamMap: of(convertToParamMap({})) } },
      { provide: MaintenanceService, useValue: service },
    ],
  });

  const fixture = TestBed.createComponent(MaintenanceComponent);
  fixture.detectChanges();
  const root = fixture.nativeElement as HTMLElement;
  const search = root.querySelector<HTMLInputElement>('[aria-label="Recherche globale maintenance"]')!;
  search.value = 'Charguia';
  search.dispatchEvent(new Event('input'));
  root.querySelector<HTMLButtonElement>('.m-search-submit')!.click();
  fixture.detectChanges();

  expect(root.querySelector('.m-side-btn.active')?.textContent).toContain('Garages & Devis');
  expect(root.textContent).toContain('Garage Express Charguia');
  expect(root.textContent).toContain('Garages trouvés pour');
});
