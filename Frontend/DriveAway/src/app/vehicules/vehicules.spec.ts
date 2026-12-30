import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { routes } from '../app.routes';
import { Auth } from '../auth/auth';
import { allPhotos, Car, Category, categoryPhoto, photo, rateOf } from './vehicule.models';
import { VehiculesAdmin } from './vehicules-admin';

const sampleCategories: Category[] = [
  {
    idCategorie: 1,
    nom: 'Citadine',
    description: 'Compactes urbaines',
    statut: true,
    imageUrl: '/uploads/citadine.png',
    nombreVehicules: 2,
  },
  {
    idCategorie: 2,
    nom: 'SUV',
    description: 'Tout-terrain & confort',
    statut: true,
    imageUrl: null,
    nombreVehicules: 1,
  },
  {
    idCategorie: 3,
    nom: 'Collection',
    description: 'Anciennes séries',
    statut: false,
    imageUrl: null,
    nombreVehicules: 0,
  },
];

const sampleCars: Car[] = [
  {
    idVehicule: 1,
    immatriculation: '180-TU-1111',
    marque: 'Renault',
    modele: 'Clio',
    annee: 2023,
    kilometrage: 24000,
    prixJournalier: 145,
    statut: 'DISPONIBLE',
    images: [],
    categorie: sampleCategories[0],
  },
  {
    idVehicule: 2,
    immatriculation: '220-TU-2222',
    marque: 'BMW',
    modele: 'X5',
    annee: 2025,
    kilometrage: 9000,
    prixJournalier: 690,
    statut: 'EN_MAINTENANCE',
    images: ['/uploads/x5-custom.jpg'],
    categorie: sampleCategories[1],
  },
  {
    idVehicule: 3,
    immatriculation: '240-TU-3333',
    marque: 'Audi',
    modele: 'A4',
    annee: 2024,
    kilometrage: 15000,
    prixJournalier: 380,
    statut: 'DISPONIBLE',
    images: ['/uploads/a4-front.png'],
    categorie: sampleCategories[0],
  },
];

describe('Véhicules & Catégories CRUD, filters & Front-Office integration', () => {
  afterEach(() => {
    vi.restoreAllMocks();
  });

  it('computes photo priority, gallery list, category photo and fallback daily rate', () => {
    expect(photo(sampleCars[0])).toBe('media/fleet/clio.jpg');
    expect(photo(sampleCars[1])).toBe('/uploads/x5-custom.jpg');
    expect(allPhotos(sampleCars[1])).toEqual(['/uploads/x5-custom.jpg', 'media/fleet/x5.jpg']);
    expect(categoryPhoto(sampleCategories[0])).toBe('/uploads/citadine.png');
    expect(rateOf(sampleCars[2])).toBe(380);
  });

  it('filters and sorts vehicles & categories across all attributes in Backoffice', () => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(VehiculesAdmin);
    const comp = fixture.componentInstance;

    http.expectOne('/api/vehicules').flush(sampleCars);
    http.expectOne('/api/categories').flush(sampleCategories);
    fixture.detectChanges();

    expect(comp.filteredCars()).toHaveLength(3);
    expect(comp.metrics()).toEqual({
      total: 3,
      available: 2,
      rentedOrMaintenance: 1,
      categoriesActive: 2,
      categoriesTotal: 3,
    });

    comp.query.set('240-TU');
    expect(comp.filteredCars().map((c) => c.idVehicule)).toEqual([3]);

    comp.resetCarFilters();
    comp.categoryFilter.set('1');
    comp.status.set('DISPONIBLE');
    comp.marqueFilter.set('Audi');
    comp.anneeMin.set(2024);
    comp.anneeMax.set(2025);
    comp.kmMax.set(16000);
    comp.prixMax.set(400);
    expect(comp.filteredCars().map((c) => c.modele)).toEqual(['A4']);

    comp.resetCarFilters();
    comp.sortCarsBy('prixJournalier');
    expect(comp.filteredCars().map((c) => c.idVehicule)).toEqual([1, 3, 2]);
    comp.sortCarsBy('prixJournalier');
    expect(comp.filteredCars().map((c) => c.idVehicule)).toEqual([2, 3, 1]);

    comp.sortCarsBy('kilometrage');
    expect(comp.filteredCars().map((c) => c.idVehicule)).toEqual([2, 3, 1]);

    // Category filters & sorting
    comp.catQuery.set('tout-terrain');
    expect(comp.filteredCategories().map((c) => c.nom)).toEqual(['SUV']);

    comp.resetCategoryFilters();
    comp.catStatus.set('false');
    expect(comp.filteredCategories().map((c) => c.nom)).toEqual(['Collection']);

    comp.resetCategoryFilters();
    comp.sortCategoriesBy('nombreVehicules');
    expect(comp.filteredCategories().map((c) => c.idCategorie)).toEqual([3, 2, 1]);
    http.verify();
  });

  it('performs full vehicle and category CRUD + REST image upload/delete + inline status change', () => {
    vi.spyOn(window, 'confirm').mockReturnValue(true);
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(VehiculesAdmin);
    const comp = fixture.componentInstance;

    http.expectOne('/api/vehicules').flush(sampleCars);
    http.expectOne('/api/categories').flush(sampleCategories);

    // Create car + upload multipart image
    comp.editCar();
    comp.car.update((c) => ({
      ...c!,
      immatriculation: '250-TU-9999',
      marque: 'Kia',
      modele: 'Sportage',
      annee: 2025,
      kilometrage: 500,
      prixJournalier: 310,
      idCategorie: 2,
    }));
    const carImg = new File([new Uint8Array([137, 80, 78, 71])], 'kia.png', { type: 'image/png' });
    comp.files.set([carImg]);
    comp.saveCar();

    const postCar = http.expectOne('/api/vehicules');
    expect(postCar.request.method).toBe('POST');
    expect(postCar.request.body.prixJournalier).toBe(310);
    postCar.flush({
      ...sampleCars[1],
      idVehicule: 99,
      immatriculation: '250-TU-9999',
      marque: 'Kia',
      modele: 'Sportage',
      prixJournalier: 310,
    });

    const uploadCarImg = http.expectOne('/api/vehicules/99/images');
    expect(uploadCarImg.request.method).toBe('POST');
    expect(uploadCarImg.request.body instanceof FormData).toBe(true);
    uploadCarImg.flush({ ...sampleCars[1], idVehicule: 99, images: ['/uploads/kia.png'] });

    http.expectOne('/api/vehicules').flush(sampleCars);
    http.expectOne('/api/categories').flush(sampleCategories);

    // Inline status PATCH
    comp.changeCarStatus(sampleCars[0], 'LOUE');
    const patch = http.expectOne('/api/vehicules/1/statut?statut=LOUE');
    expect(patch.request.method).toBe('PATCH');
    patch.flush({ ...sampleCars[0], statut: 'LOUE' });
    http.expectOne('/api/vehicules').flush(sampleCars);
    http.expectOne('/api/categories').flush(sampleCategories);

    // Remove existing car photo + delete car
    comp.editCar(sampleCars[1]);
    comp.removeCarImage('/uploads/x5-custom.jpg');
    const delImg = http.expectOne('/api/vehicules/2/images?url=/uploads/x5-custom.jpg');
    expect(delImg.request.method).toBe('DELETE');
    delImg.flush({ ...sampleCars[1], images: [] });
    http.expectOne('/api/vehicules').flush(sampleCars);
    http.expectOne('/api/categories').flush(sampleCategories);

    comp.removeCar(sampleCars[2]);
    const delCar = http.expectOne('/api/vehicules/3');
    expect(delCar.request.method).toBe('DELETE');
    delCar.flush(null);
    http.expectOne('/api/vehicules').flush(sampleCars.slice(0, 2));
    http.expectOne('/api/categories').flush(sampleCategories);

    // Create category + upload category image + 409 delete conflict
    comp.editCategory();
    comp.category.update((c) => ({ ...c!, nom: 'Électrique', description: 'Zéro émission' }));
    const catFile = new File([new Uint8Array([137, 80, 78, 71])], 'ev.png', { type: 'image/png' });
    comp.categoryFile.set(catFile);
    comp.saveCategory();

    const postCat = http.expectOne('/api/categories');
    expect(postCat.request.method).toBe('POST');
    postCat.flush({ idCategorie: 10, nom: 'Électrique', description: 'Zéro émission', statut: true, imageUrl: null, nombreVehicules: 0 });
    const uploadCatImg = http.expectOne('/api/categories/10/image');
    expect(uploadCatImg.request.method).toBe('POST');
    uploadCatImg.flush({ idCategorie: 10, nom: 'Électrique', description: 'Zéro émission', statut: true, imageUrl: '/uploads/ev.png', nombreVehicules: 0 });
    http.expectOne('/api/vehicules').flush(sampleCars);
    http.expectOne('/api/categories').flush(sampleCategories);

    comp.removeCategory(sampleCategories[0]);
    const delCat = http.expectOne('/api/categories/1');
    delCat.flush({ detail: 'Impossible de supprimer : des véhicules utilisent cette catégorie' }, { status: 409, statusText: 'Conflict' });
    expect(comp.error()).toContain('catégorie');

    http.match('/api/agences').forEach((r) => r.flush([]));
    http.verify();
  });

  it('renders live DB vehicles and supports multi-attribute filtering and sorting on /vehicules', async () => {
    TestBed.configureTestingModule({
      providers: [provideRouter(routes), provideHttpClient(), provideHttpClientTesting()],
    });
    const http = TestBed.inject(HttpTestingController);
    const harness = await RouterTestingHarness.create('/vehicules');

    http.expectOne('/api/vehicules').flush(sampleCars);
    http.expectOne('/api/categories').flush(sampleCategories);
    http.expectOne('/api/agences').flush([{ nom: 'Tunis-Carthage', statut: 'ACTIVE' }]);
    harness.detectChanges();

    const root = harness.routeNativeElement!;
    const cards = Array.from(root.querySelectorAll('.car h3')).map((h) => h.textContent?.trim());
    expect(cards).toContain('Audi A4');
    expect(cards).toContain('BMW X5');
    expect(cards).toContain('Renault Clio');

    // Newly created Audi A4 links directly to /reservations with vehiculeId=3 and displays uploaded image
    const audiLink = root.querySelector<HTMLAnchorElement>('.car a[aria-label="Réserver Audi A4"]')!;
    expect(new URL(audiLink.href).searchParams.get('vehiculeId')).toBe('3');
    const audiImg = root.querySelector<HTMLImageElement>('.car img[alt="Audi A4"]')!;
    expect(audiImg.getAttribute('src')).toBe('/uploads/a4-front.png');

    // Filter by status EN_MAINTENANCE via search panel
    const statusSelect = Array.from(root.querySelectorAll<HTMLSelectElement>('.search-panel select')).find(
      (s) => Array.from(s.options).some((o) => o.value === 'EN_MAINTENANCE'),
    )!;
    statusSelect.value = 'EN_MAINTENANCE';
    statusSelect.dispatchEvent(new Event('change'));
    harness.detectChanges();
    expect(root.querySelectorAll('.car')).toHaveLength(1);
    expect(root.querySelector('.car h3')!.textContent?.trim()).toBe('BMW X5');

    // Reset and sort by kilometrage ascending
    root.querySelector<HTMLButtonElement>('.reset-filters')!.click();
    harness.detectChanges();
    const sortSelect = root.querySelector<HTMLSelectElement>('.fleet-sort select')!;
    sortSelect.value = 'km-asc';
    sortSelect.dispatchEvent(new Event('change'));
    harness.detectChanges();
    const sortedNames = Array.from(root.querySelectorAll('.car h3')).map((h) => h.textContent?.trim());
    expect(sortedNames).toEqual(['BMW X5', 'Audi A4', 'Renault Clio']);

    http.verify();
  });

  it('hides AI recommendations for guests and renders animated yellow Top-3 Star box for signed-in users', async () => {
    localStorage.clear();
    // 1. Guest visit -> no recommendation box and no /api/reservations/recommandations request
    TestBed.configureTestingModule({
      providers: [
        provideRouter(routes),
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: Auth, useValue: { user: () => null } },
      ],
    });
    const guestHttp = TestBed.inject(HttpTestingController);
    const guestHarness = await RouterTestingHarness.create('/vehicules');
    guestHttp.expectOne('/api/vehicules').flush(sampleCars);
    guestHttp.expectOne('/api/categories').flush(sampleCategories);
    guestHttp.expectOne('/api/agences').flush([{ nom: 'Tunis-Carthage', statut: 'ACTIVE' }]);
    guestHarness.detectChanges();
    expect(guestHarness.routeNativeElement!.querySelector('.rec-star-box')).toBeNull();
    guestHttp.verify();

    // 2. Signed-in client -> requests /api/reservations/recommandations and shows 3 cards in .rec-star-box
    TestBed.resetTestingModule();
    TestBed.configureTestingModule({
      providers: [
        provideRouter(routes),
        provideHttpClient(),
        provideHttpClientTesting(),
        {
          provide: Auth,
          useValue: {
            user: () => ({ id: 'kc-client-1', name: 'client', initials: 'CL', role: 'CLIENT', email: 'client@driveaway.tn' }),
          },
        },
      ],
    });
    const authHttp = TestBed.inject(HttpTestingController);
    const authHarness = await RouterTestingHarness.create('/vehicules');
    authHttp.expectOne('/api/vehicules').flush(sampleCars);
    authHttp.expectOne('/api/categories').flush(sampleCategories);
    authHttp.expectOne('/api/agences').flush([{ nom: 'Tunis-Carthage', statut: 'ACTIVE' }]);
    authHttp.expectOne('/api/users/keycloak/kc-client-1').flush({ idUser: 42, email: 'client@driveaway.tn' });

    const recReq = authHttp.expectOne('/api/reservations/recommandations');
    expect(recReq.request.method).toBe('POST');
    expect(recReq.request.body.clientId).toBe(42);
    recReq.flush({
      modeleIa: 'gemini-2.5-flash',
      utiliseIa: true,
      totalReservationsAnalysees: 3,
      resumeProfil: 'Client fidèle aux SUV et berlines récentes.',
      top3: [
        { idVehicule: 2, marque: 'BMW', modele: 'X5', categorie: 'SUV', prixJournalier: 690, images: ['/uploads/x5-custom.jpg'], score: 97, raison: 'Votre SUV favori.' },
        { idVehicule: 3, marque: 'Audi', modele: 'A4', categorie: 'Citadine', prixJournalier: 380, images: ['/uploads/a4-front.png'], score: 91, raison: 'Consultée récemment.' },
        { idVehicule: 1, marque: 'Renault', modele: 'Clio', categorie: 'Citadine', prixJournalier: 145, images: [], score: 82, raison: 'Économique en ville.' },
      ],
    });
    authHarness.detectChanges();

    const box = authHarness.routeNativeElement!.querySelector('.rec-star-box')!;
    expect(box).not.toBeNull();
    expect(box.textContent).toContain('GOOGLE GEMINI IA');
    expect(box.querySelectorAll('.rec-card')).toHaveLength(3);
    expect(box.querySelector('.rec-card')!.textContent).toContain('BMW X5');
    authHttp.verify();
  });
});
