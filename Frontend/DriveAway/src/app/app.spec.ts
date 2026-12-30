import { TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { Auth } from './auth/auth';
import { RouterTestingHarness } from '@angular/router/testing';
import { App } from './app';
import { routes } from './app.routes';

describe('DriveAway', () => {
  beforeEach(() => {
    TestBed.configureTestingModule({ imports: [App], providers: [provideRouter(routes)] });
  });

  it('shows the DriveAway brand', () => {
    const fixture = TestBed.createComponent(App);
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('header img').getAttribute('alt')).toBe('DriveAway');
  });

  it('applies night mode and remembers it for a new visit', () => {
    localStorage.removeItem('driveaway-theme');
    try {
      const fixture = TestBed.createComponent(App);
      fixture.detectChanges();
      const page = fixture.nativeElement as HTMLElement;
      const toggle = page.querySelector<HTMLButtonElement>(
        '.theme-switch button[aria-label="Mode nuit"]',
      )!;
      toggle.click();
      fixture.detectChanges();
      expect(page.classList.contains('night-mode')).toBe(true);
      expect(toggle.getAttribute('aria-pressed')).toBe('true');

      const nextVisit = TestBed.createComponent(App);
      nextVisit.detectChanges();
      expect(nextVisit.nativeElement.classList.contains('night-mode')).toBe(true);
      nextVisit.nativeElement.querySelector('.theme-switch button[aria-label="Mode jour"]').click();
      nextVisit.detectChanges();
      expect(nextVisit.nativeElement.classList.contains('night-mode')).toBe(false);
    } finally {
      localStorage.removeItem('driveaway-theme');
    }
  });

  it('links each header module to its page and marks the current module', async () => {
    const fixture = TestBed.createComponent(App);
    fixture.detectChanges();
    const header = fixture.nativeElement as HTMLElement;
    const router = TestBed.inject(Router);
    const links = Array.from(
      header.querySelectorAll<HTMLAnchorElement>('header nav a:not(.primary-link)'),
    );

    expect(links.map((link) => link.getAttribute('href'))).toEqual([
      '/utilisateurs',
      '/vehicules',
      '/reservations',
      '/facturation',
      '/agences',
      '/entretiens',
    ]);

    const menu = header.querySelector<HTMLButtonElement>('.menu-toggle')!;
    menu.click();
    fixture.detectChanges();
    expect(menu.getAttribute('aria-expanded')).toBe('true');
    links[0].click();
    await fixture.whenStable();
    fixture.detectChanges();
    expect(menu.getAttribute('aria-expanded')).toBe('false');

    for (const link of links) {
      await router.navigateByUrl(link.getAttribute('href')!);
      await fixture.whenStable();
      fixture.detectChanges();
      expect(link.getAttribute('aria-current')).toBe('page');
      expect(header.querySelector('main h1')?.textContent?.toLowerCase()).toContain(
        link.querySelector('.nav-label')?.firstChild?.textContent?.trim().toLowerCase(),
      );
    }
  });

  it('opens billing directly from an authenticated home page', async () => {
    const email = 'client@example.test';
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: Auth, useValue: { user: () => ({ email }), admin: () => false } },
      ],
    });
    const http = TestBed.inject(HttpTestingController);
    const harness = await RouterTestingHarness.create('/');
    http.expectOne('/api/vehicules/disponibles').flush([]);
    http.expectOne('/api/agences').flush([]);
    await harness.navigateByUrl('/facturation');
    http
      .expectOne((req) => req.url === '/api/factures' && req.params.get('mine') === 'true')
      .flush([]);
    http.expectOne('/api/factures/vehicules').flush([]);
    http
      .expectOne('/api/paiements/disponibilite')
      .flush({ stripeConfigured: true, mailConfigured: true });
    harness.detectChanges();
    expect(
      harness.routeNativeElement!.querySelector('app-facturation-module')?.textContent,
    ).toContain('Nouvelle facture');
    const field =
      harness.routeNativeElement!.querySelector<HTMLInputElement>('input[name="email"]')!;
    expect(field.readOnly).toBe(false);
    http.verify();
  });

  it('uses a local driving film and offers a motion-free Porsche poster', async () => {
    const harness = await RouterTestingHarness.create('/');
    const video = harness.routeNativeElement!.querySelector('video')!;
    expect(video.getAttribute('poster')).toBe('media/porsche.jpg');
    expect(video.getAttribute('src')).toBe('media/road.mp4');
    expect(video.hasAttribute('playsinline')).toBe(true);
    expect(video.muted).toBe(true);
  });

  it('features only open branches with live addresses and keeps every open branch in search', async () => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    const http = TestBed.inject(HttpTestingController);
    const harness = await RouterTestingHarness.create('/');
    http.expectOne('/api/vehicules/disponibles').flush([]);
    http.expectOne('/api/agences').flush([
      { id: 5, nom: 'Sfax Centre', statut: 'ACTIVE' },
      { id: 2, nom: 'Sousse', statut: 'FERMEE_TEMPORAIREMENT' },
      { id: 3, nom: 'La Marsa', ville: 'Tunis', adresse: '14 Avenue', statut: 'ACTIVE' },
    ]);
    harness.detectChanges();
    const page = harness.routeNativeElement!;
    expect(page.querySelectorAll('.destination')).toHaveLength(1);
    expect(page.querySelector('.destination')?.textContent).toContain('14 Avenue');
    expect(page.querySelector('.destination')?.getAttribute('href')).toContain('agence=La%20Marsa');
    expect(page.querySelectorAll('select[name=agence] option')).toHaveLength(2);
    expect(page.querySelectorAll('.fleet .car')).toHaveLength(3);
    expect(page.querySelector('.fleet .car h3')?.textContent).toContain('Porsche Macan');
    http.verify();
  });

  it('carries the live vehicle id and active agency through a dated catalogue search', async () => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    const http = TestBed.inject(HttpTestingController);
    const harness = await RouterTestingHarness.create(
      '/vehicules?agence=Sfax%20Centre&agenceRetour=Sousse&depart=2099-02-01&retour=2099-02-08',
    );
    http
      .expectOne('/api/vehicules')
      .flush([{ idVehicule: 42, marque: 'BMW', modele: 'X5', statut: 'DISPONIBLE', categorie: { nom: 'SUV' } }]);
    http.expectOne('/api/categories').flush([{ idCategorie: 1, nom: 'SUV', statut: true, nombreVehicules: 1 }]);
    http.expectOne('/api/agences').flush([{ nom: 'Sfax Centre', statut: 'ACTIVE' }]);
    harness.detectChanges();
    const link = harness.routeNativeElement!.querySelector<HTMLAnchorElement>(
      '.car a[aria-label="Réserver BMW X5"]',
    )!;
    const query = new URL(link.href).searchParams;
    expect(Object.fromEntries(query)).toMatchObject({
      vehiculeId: '42',
      voiture: 'x5',
      agence: 'Sfax Centre',
      agenceRetour: 'Sousse',
      depart: '2099-02-01',
      retour: '2099-02-08',
    });
    http.verify();
  });

  it('retains the exact vehicle when sign-in starts before the fleet loads', async () => {
    const login = vi.fn();
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: Auth, useValue: { user: () => null, login } },
      ],
    });
    const http = TestBed.inject(HttpTestingController);
    const harness = await RouterTestingHarness.create(
      '/reservations?voiture=x5&vehiculeId=42&agence=Sousse&depart=2099-02-01&retour=2099-02-08',
    );
    http.expectOne('/api/agences').flush([{ nom: 'Sousse', statut: 'ACTIVE' }]);
    await harness.fixture.whenStable();
    const signIn = harness.routeNativeElement!.querySelector<HTMLButtonElement>('form button.outline')!;
    signIn.click();
    expect(login).toHaveBeenCalledWith(expect.objectContaining({ vehiculeId: '42' }));
    http.expectOne('/api/vehicules/disponibles').flush([
      { idVehicule: 19, marque: 'BMW', modele: 'X5' },
      { idVehicule: 42, marque: 'BMW', modele: 'X5' },
    ]);
    signIn.click();
    expect(login).toHaveBeenLastCalledWith(expect.objectContaining({ vehiculeId: '42' }));
    http.verify();
  });

  it('opens the catalogue filtered from the fleet statistics', async () => {
    const harness = await RouterTestingHarness.create('/');
    const links = [
      ...harness.routeNativeElement!.querySelectorAll<HTMLAnchorElement>('.fleet-breakdown a'),
    ];
    const suvLink = links.find((link) => link.textContent?.includes('SUV'))!;

    await harness.navigateByUrl(suvLink.getAttribute('href')!);

    expect(
      harness
        .routeNativeElement!.querySelector('.filters [aria-pressed="true"]')
        ?.textContent?.trim(),
    ).toBe('SUV');
    expect(harness.routeNativeElement!.querySelectorAll('.car')).toHaveLength(4);
  });

  it('filters the catalogue and carries the booking estimate into billing', async () => {
    const harness = await RouterTestingHarness.create('/vehicules');
    const buttons = Array.from(
      harness.routeNativeElement!.querySelectorAll<HTMLButtonElement>('.filters button'),
    );
    expect(harness.routeNativeElement!.querySelectorAll('.car')).toHaveLength(7);
    buttons.find((button) => button.textContent?.trim() === 'Prestige')!.click();
    harness.detectChanges();
    await harness.fixture.whenStable();
    expect(harness.routeNativeElement!.querySelectorAll('.car')).toHaveLength(4);

    const sort =
      harness.routeNativeElement!.querySelector<HTMLSelectElement>('.fleet-sort select')!;
    sort.value = 'price-desc';
    sort.dispatchEvent(new Event('change'));
    harness.detectChanges();
    expect(harness.routeNativeElement!.querySelector('.car h3')!.textContent).toBe(
      'Range Rover Sport',
    );

    buttons.find((button) => button.textContent?.trim() === 'Berline')!.click();
    harness.detectChanges();

    expect(harness.routeNativeElement!.querySelectorAll('.car')).toHaveLength(1);
    expect(harness.routeNativeElement!.querySelector('.car h3')!.textContent).toBe(
      'Mercedes-Benz Classe E',
    );

    await harness.navigateByUrl(
      '/reservations?voiture=classe-e&depart=2099-01-01&retour=2099-01-04',
    );
    await harness.fixture.whenStable();
    harness
      .routeNativeElement!.querySelector('form')!
      .dispatchEvent(new Event('submit', { bubbles: true, cancelable: true }));
    harness.detectChanges();
    expect(harness.routeNativeElement!.querySelector('article')!.textContent).toContain('1960 DT');

    await harness.navigateByUrl('/facturation');
    expect(harness.routeNativeElement!.querySelector('article')!.textContent).toContain('1960 DT');
  });

  it('refreshes the reservation when its URL changes and rejects invalid calendar dates', async () => {
    const harness = await RouterTestingHarness.create(
      '/reservations?voiture=macan&depart=2099-02-30&retour=2099-03-04',
    );
    await harness.fixture.whenStable();
    const page = harness.routeNativeElement!;

    expect(page.querySelector<HTMLInputElement>('input[name="depart"]')!.value).toBe('');
    expect(page.querySelector('.estimate-total')).toBeNull();

    await harness.navigateByUrl(
      '/reservations?voiture=x5&agence=Sousse&depart=2099-01-01&retour=2099-01-03',
    );
    await harness.fixture.whenStable();
    expect(page.querySelector<HTMLImageElement>('.vehicle-preview img')!.alt).toBe('BMW X5');
    expect(page.querySelector<HTMLSelectElement>('select[name="agence"]')!.value).toBe('Sousse');
    expect(page.querySelector('form')!.noValidate).toBe(true);
    expect(page.querySelector('.estimate-total')!.textContent).toContain('2070 DT');
  });

  it('shows the Backoffice/Front-office toggle button only for ADMIN accounts', async () => {
    const auth = TestBed.inject(Auth) as unknown as {
      user: () => { name: string; initials: string; role: string; email: string } | null;
      admin: () => boolean;
      error: () => string;
      modalOpen: () => boolean;
      authMode: () => string;
      busy: () => boolean;
      loginError: () => string;
    };
    let currentRole: 'CLIENT' | 'ADMIN' | null = 'CLIENT';
    vi.spyOn(auth, 'user').mockImplementation(() =>
      currentRole
        ? { name: currentRole.toLowerCase(), initials: 'DA', role: currentRole, email: 'a@b.tn' }
        : null,
    );
    vi.spyOn(auth, 'admin').mockImplementation(() => currentRole === 'ADMIN');

    const router = TestBed.inject(Router);
    const fixture = TestBed.createComponent(App);
    fixture.detectChanges();

    expect(fixture.nativeElement.querySelector('a.admin-link')).toBeNull();

    currentRole = 'ADMIN';
    await router.navigateByUrl('/');
    fixture.detectChanges();
    const toBack = fixture.nativeElement.querySelector('a.admin-link') as HTMLAnchorElement | null;
    expect(toBack).not.toBeNull();
    expect(toBack?.getAttribute('href')).toBe('/backoffice');
    expect(toBack?.textContent).toContain('Backoffice');

    await router.navigateByUrl('/backoffice');
    fixture.detectChanges();
    const toFront = fixture.nativeElement.querySelector('a.admin-link') as HTMLAnchorElement | null;
    expect(toFront).not.toBeNull();
    expect(toFront?.getAttribute('href')).toBe('/');
    expect(toFront?.textContent).toContain('Front-office');
  });
});
