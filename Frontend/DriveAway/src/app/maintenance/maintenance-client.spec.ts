import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { Auth } from '../auth/auth';
import { MaintenanceClientComponent } from './maintenance-client';

function flushCascade(http: HttpTestingController) {
  http.expectOne('/api/agences?statut=ACTIVE').flush([
    {
      id: 1,
      nom: 'Tunis-Carthage',
      ville: 'Tunis',
      statut: 'ACTIVE',
      ouverteMaintenant: true,
      pointsRetrait: [
        { id: 1, nom: 'Terminal 1', typePoint: 'AEROPORT', actif: true },
        { id: 2, nom: 'Parking Express P2', typePoint: 'AEROPORT', actif: true },
      ],
    },
    {
      id: 2,
      nom: 'La Marsa',
      ville: 'Tunis',
      statut: 'ACTIVE',
      ouverteMaintenant: true,
      pointsRetrait: [{ id: 3, nom: 'Agence Corniche La Marsa', typePoint: 'CENTRE_VILLE', actif: true }],
    },
  ]);
  http.expectOne('/api/vehicules').flush([
    {
      idVehicule: 1,
      marque: 'Renault',
      modele: 'Clio',
      immatriculation: 'TU-1234-AB',
      statut: 'DISPONIBLE',
      idAgence: 1,
      idPointRetrait: 1,
    },
    {
      idVehicule: 3,
      marque: 'Volkswagen',
      modele: 'Golf',
      immatriculation: 'TU-9012-EF',
      statut: 'DISPONIBLE',
      idAgence: 2,
      idPointRetrait: 3,
    },
  ]);
}

it('lets a client choose a service and reflects the selection in the request form', () => {
  TestBed.configureTestingModule({
    imports: [MaintenanceClientComponent],
    providers: [
      provideRouter([]),
      provideHttpClient(),
      provideHttpClientTesting(),
      { provide: Auth, useValue: { user: () => ({ role: 'CLIENT' }), login: vi.fn(), openSignup: vi.fn() } },
    ],
  });

  const http = TestBed.inject(HttpTestingController);
  const fixture = TestBed.createComponent(MaintenanceClientComponent);
  fixture.detectChanges();
  flushCascade(http);
  fixture.detectChanges();
  const root = fixture.nativeElement as HTMLElement;

  expect(root.querySelector('.cm-form')).toBeNull();
  const serviceButton = Array.from(root.querySelectorAll<HTMLButtonElement>('.cm-card')).find(
    (button) => button.textContent?.includes('Freins & pneumatiques'),
  )!;
  serviceButton.click();
  root.querySelector<HTMLButtonElement>('.cm-intro .cm-button')!.click();
  fixture.detectChanges();

  expect(serviceButton.getAttribute('aria-pressed')).toBe('true');
  expect(root.querySelector('.cm-form')).not.toBeNull();
  expect(root.querySelector('.cm-selected-service')?.textContent).toContain('Freins & pneumatiques');
  expect(root.textContent).toContain('Mes demandes');
});

it('asks unauthenticated visitors to sign in before requesting maintenance', () => {
  const login = vi.fn();
  TestBed.configureTestingModule({
    imports: [MaintenanceClientComponent],
    providers: [
      provideRouter([]),
      provideHttpClient(),
      provideHttpClientTesting(),
      { provide: Auth, useValue: { user: () => null, login, openSignup: vi.fn() } },
    ],
  });

  const http = TestBed.inject(HttpTestingController);
  const fixture = TestBed.createComponent(MaintenanceClientComponent);
  fixture.detectChanges();
  flushCascade(http);
  fixture.detectChanges();
  const root = fixture.nativeElement as HTMLElement;

  expect(root.querySelector('.cm-form')).toBeNull();
  root.querySelector<HTMLButtonElement>('.cm-intro .cm-button')!.click();
  fixture.detectChanges();
  root.querySelector<HTMLButtonElement>('.cm-signin .cm-button')!.click();
  expect(login).toHaveBeenCalledOnce();
});

it('cascades agency -> pickup point -> assigned vehicles in the client maintenance form', () => {
  TestBed.configureTestingModule({
    imports: [MaintenanceClientComponent],
    providers: [
      provideRouter([]),
      provideHttpClient(),
      provideHttpClientTesting(),
      { provide: Auth, useValue: { user: () => ({ role: 'CLIENT' }), login: vi.fn(), openSignup: vi.fn() } },
    ],
  });

  const http = TestBed.inject(HttpTestingController);
  const fixture = TestBed.createComponent(MaintenanceClientComponent);
  fixture.detectChanges();
  flushCascade(http);
  fixture.detectChanges();
  const root = fixture.nativeElement as HTMLElement;
  root.querySelector<HTMLButtonElement>('.cm-intro .cm-button')!.click();
  fixture.detectChanges();

  const agencyOptions = Array.from(root.querySelectorAll<HTMLOptionElement>('select[name="agency"] option'))
    .filter((o) => !o.disabled);
  expect(agencyOptions.map((o) => o.textContent?.trim())).toEqual([
    'Tunis-Carthage · Tunis (Ouverte)',
    'La Marsa · Tunis (Ouverte)',
  ]);

  const pointOptions = Array.from(root.querySelectorAll<HTMLOptionElement>('select[name="pointRetrait"] option'))
    .filter((o) => !o.disabled);
  expect(pointOptions.map((o) => o.textContent?.trim())).toContain('Terminal 1 · AEROPORT');

  const vehicleOptions = Array.from(root.querySelectorAll<HTMLOptionElement>('select[name="vehicle"] option'))
    .filter((o) => !o.disabled);
  expect(vehicleOptions.map((o) => o.textContent?.trim())).toEqual([
    'Renault Clio · TU-1234-AB (DISPONIBLE)',
  ]);
});
