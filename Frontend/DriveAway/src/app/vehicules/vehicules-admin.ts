import { Component, computed, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { NgbDropdownModule, NgbPagination } from '@ng-bootstrap/ng-bootstrap';
import { forkJoin, of, switchMap } from 'rxjs';
import { catchError } from 'rxjs/operators';
import { AgenceResponse, PointRetraitResponse } from '../agences/agence.models';
import { Feedback } from '../feedback';
import { DriveForms } from '../validation';
import { Workspace } from '../workspace';
import { Car, Category, categoryPhoto, photo, rateOf } from './vehicule.models';

export interface CarFormModel {
  idVehicule?: number;
  immatriculation: string;
  marque: string;
  modele: string;
  annee: number | null;
  kilometrage: number | null;
  prixJournalier: number | null;
  statut: string;
  idCategorie: number | null;
  idAgence: number | null;
  idPointRetrait: number | null;
  images: string[];
}

export interface CategoryFormModel {
  idCategorie?: number;
  nom: string;
  description: string;
  statut: boolean;
  imageUrl: string | null;
}

export type CarSortField =
  | 'idVehicule'
  | 'immatriculation'
  | 'marque'
  | 'modele'
  | 'categorie'
  | 'annee'
  | 'kilometrage'
  | 'prixJournalier'
  | 'statut';

export type CategorySortField =
  | 'idCategorie'
  | 'nom'
  | 'description'
  | 'nombreVehicules'
  | 'statut';

const PAGE_SIZE = 6;

@Component({
  selector: 'app-vehicules-admin',
  imports: [FormsModule, NgbDropdownModule, NgbPagination, DriveForms, Feedback],
  templateUrl: './vehicules-admin.html',
})
export class VehiculesAdmin extends Workspace {
  readonly statuses = ['DISPONIBLE', 'LOUE', 'EN_MAINTENANCE', 'HORS_SERVICE'] as const;
  readonly pageSize = PAGE_SIZE;

  cars = signal<Car[]>([]);
  categories = signal<Category[]>([]);
  agences = signal<AgenceResponse[]>([]);

  // Vehicle filters & sort (all attributes)
  query = signal('');
  status = signal('');
  categoryFilter = signal<string>('');
  marqueFilter = signal('');
  anneeMin = signal<number | null>(null);
  anneeMax = signal<number | null>(null);
  kmMax = signal<number | null>(null);
  prixMax = signal<number | null>(null);
  sortBy = signal<CarSortField>('idVehicule');
  sortDir = signal<'asc' | 'desc'>('desc');
  page = signal(1);

  // Category filters & sort (all attributes)
  catQuery = signal('');
  catStatus = signal<'' | 'true' | 'false'>('');
  catSortBy = signal<CategorySortField>('nom');
  catSortDir = signal<'asc' | 'desc'>('asc');
  catPage = signal(1);

  // Editor state
  car = signal<CarFormModel | null>(null);
  category = signal<CategoryFormModel | null>(null);
  files = signal<File[]>([]);
  categoryFile = signal<File | null>(null);

  readonly brands = computed(() =>
    Array.from(new Set(this.cars().map((c) => c.marque).filter(Boolean))).sort((a, b) =>
      a.localeCompare(b, 'fr'),
    ),
  );

  readonly metrics = computed(() => {
    const all = this.cars();
    const cats = this.categories();
    return {
      total: all.length,
      available: all.filter((c) => c.statut === 'DISPONIBLE').length,
      rentedOrMaintenance: all.filter((c) => c.statut === 'LOUE' || c.statut === 'EN_MAINTENANCE')
        .length,
      categoriesActive: cats.filter((c) => c.statut).length,
      categoriesTotal: cats.length,
    };
  });

  readonly filteredCars = computed(() => {
    const term = this.query().trim().toLowerCase();
    const st = this.status();
    const catId = this.categoryFilter();
    const brand = this.marqueFilter();
    const yMin = this.anneeMin();
    const yMax = this.anneeMax();
    const kMax = this.kmMax();
    const pMax = this.prixMax();
    const field = this.sortBy();
    const dir = this.sortDir() === 'asc' ? 1 : -1;

    const list = this.cars().filter((c) => {
      if (st && c.statut !== st) return false;
      if (catId && String(c.categorie?.idCategorie ?? '') !== catId) return false;
      if (brand && c.marque !== brand) return false;
      if (yMin != null && (c.annee == null || c.annee < yMin)) return false;
      if (yMax != null && (c.annee == null || c.annee > yMax)) return false;
      if (kMax != null && (c.kilometrage == null || c.kilometrage > kMax)) return false;
      const daily = rateOf(c);
      if (pMax != null && (daily == null || daily > pMax)) return false;
      if (!term) return true;
      return [
        c.idVehicule,
        c.immatriculation,
        c.marque,
        c.modele,
        c.categorie?.nom,
        c.statut,
        c.annee,
        c.kilometrage,
        daily,
      ]
        .filter((v) => v != null)
        .some((v) => String(v).toLowerCase().includes(term));
    });

    return [...list].sort((a, b) => {
      const cmp = this.compareCar(a, b, field);
      return (cmp !== 0 ? cmp : a.idVehicule - b.idVehicule) * dir;
    });
  });

  readonly pagedCars = computed(() => {
    const start = (this.page() - 1) * this.pageSize;
    return this.filteredCars().slice(start, start + this.pageSize);
  });

  readonly filteredCategories = computed(() => {
    const term = this.catQuery().trim().toLowerCase();
    const st = this.catStatus();
    const field = this.catSortBy();
    const dir = this.catSortDir() === 'asc' ? 1 : -1;

    const list = this.categories().filter((c) => {
      if (st === 'true' && !c.statut) return false;
      if (st === 'false' && c.statut) return false;
      if (!term) return true;
      return [c.idCategorie, c.nom, c.description, c.nombreVehicules]
        .filter((v) => v != null)
        .some((v) => String(v).toLowerCase().includes(term));
    });

    return [...list].sort((a, b) => {
      const cmp = this.compareCategory(a, b, field);
      return (cmp !== 0 ? cmp : a.idCategorie - b.idCategorie) * dir;
    });
  });

  readonly pagedCategories = computed(() => {
    const start = (this.catPage() - 1) * this.pageSize;
    return this.filteredCategories().slice(start, start + this.pageSize);
  });

  constructor() {
    super();
    this.load();
  }

  load() {
    this.run(
      forkJoin({
        cars: this.http.get<Car[]>('/api/vehicules'),
        categories: this.http.get<Category[]>('/api/categories'),
      }),
      ({ cars, categories }) => {
        this.cars.set(cars ?? []);
        this.categories.set(categories ?? []);
      },
    );
  }

  private ensureAgencesLoaded() {
    if (this.agences().length) return;
    this.http
      .get<AgenceResponse[]>('/api/agences')
      .pipe(catchError(() => of([] as AgenceResponse[])))
      .subscribe((list) => this.agences.set((list ?? []).filter((a) => a.statut === 'ACTIVE')));
  }

  pointsForCarForm(): PointRetraitResponse[] {
    const agId = this.car()?.idAgence;
    if (!agId) return [];
    const ag = this.agences().find((a) => a.id === Number(agId));
    return (ag?.pointsRetrait ?? []).filter((p) => p.actif);
  }

  onCarAgenceChange(agenceId: number | null) {
    const form = this.car();
    if (!form) return;
    form.idAgence = agenceId != null ? Number(agenceId) : null;
    const pts = this.pointsForCarForm();
    form.idPointRetrait = pts[0]?.id ?? null;
  }

  agenceLabel(idAgence?: number | null): string {
    if (!idAgence) return 'Non affecté';
    return this.agences().find((a) => a.id === idAgence)?.nom ?? `Agence #${idAgence}`;
  }

  carPhoto(c: Car): string {
    return photo(c);
  }

  catPhoto(c: Category): string {
    return categoryPhoto(c);
  }

  carRate(c: Car): number | null {
    return rateOf(c);
  }

  resetCarFilters() {
    this.query.set('');
    this.status.set('');
    this.categoryFilter.set('');
    this.marqueFilter.set('');
    this.anneeMin.set(null);
    this.anneeMax.set(null);
    this.kmMax.set(null);
    this.prixMax.set(null);
    this.sortBy.set('idVehicule');
    this.sortDir.set('desc');
    this.page.set(1);
  }

  resetCategoryFilters() {
    this.catQuery.set('');
    this.catStatus.set('');
    this.catSortBy.set('nom');
    this.catSortDir.set('asc');
    this.catPage.set(1);
  }

  sortCarsBy(field: CarSortField) {
    if (this.sortBy() === field) {
      this.sortDir.set(this.sortDir() === 'asc' ? 'desc' : 'asc');
    } else {
      this.sortBy.set(field);
      this.sortDir.set('asc');
    }
    this.page.set(1);
  }

  sortCategoriesBy(field: CategorySortField) {
    if (this.catSortBy() === field) {
      this.catSortDir.set(this.catSortDir() === 'asc' ? 'desc' : 'asc');
    } else {
      this.catSortBy.set(field);
      this.catSortDir.set('asc');
    }
    this.catPage.set(1);
  }

  editCar(existing?: Car) {
    this.ensureAgencesLoaded();
    this.category.set(null);
    this.categoryFile.set(null);
    this.files.set([]);
    if (existing) {
      this.car.set({
        idVehicule: existing.idVehicule,
        immatriculation: existing.immatriculation,
        marque: existing.marque,
        modele: existing.modele,
        annee: existing.annee,
        kilometrage: existing.kilometrage,
        prixJournalier: existing.prixJournalier ?? rateOf(existing),
        statut: existing.statut,
        idCategorie: existing.categorie?.idCategorie ?? null,
        idAgence: existing.idAgence ?? null,
        idPointRetrait: existing.idPointRetrait ?? null,
        images: [...(existing.images ?? [])],
      });
      return;
    }
    const firstCat = this.categories()[0]?.idCategorie ?? null;
    const firstAgence = this.agences()[0]?.id ?? null;
    const firstPt = this.agences()[0]?.pointsRetrait?.find((p) => p.actif)?.id ?? null;
    this.car.set({
      immatriculation: '',
      marque: '',
      modele: '',
      annee: new Date().getFullYear(),
      kilometrage: 0,
      prixJournalier: 180,
      statut: 'DISPONIBLE',
      idCategorie: firstCat,
      idAgence: firstAgence,
      idPointRetrait: firstPt,
      images: [],
    });
  }

  editCategory(existing?: Category) {
    this.car.set(null);
    this.files.set([]);
    this.categoryFile.set(null);
    if (existing) {
      this.category.set({
        idCategorie: existing.idCategorie,
        nom: existing.nom,
        description: existing.description ?? '',
        statut: existing.statut,
        imageUrl: existing.imageUrl ?? null,
      });
      return;
    }
    this.category.set({
      nom: '',
      description: '',
      statut: true,
      imageUrl: null,
    });
  }

  cancelEditors() {
    this.car.set(null);
    this.category.set(null);
    this.files.set([]);
    this.categoryFile.set(null);
  }

  onCarFiles(event: Event) {
    const input = event.target as HTMLInputElement;
    this.files.set(input.files ? Array.from(input.files) : []);
  }

  onCategoryFile(event: Event) {
    const input = event.target as HTMLInputElement;
    this.categoryFile.set(input.files?.[0] ?? null);
  }

  saveCar() {
    const form = this.car();
    if (!form) return;
    if (!form.idCategorie) {
      this.error.set('Créez ou sélectionnez une catégorie avant d’enregistrer le véhicule.');
      return;
    }

    const payload = {
      immatriculation: form.immatriculation.trim(),
      marque: form.marque.trim(),
      modele: form.modele.trim(),
      annee: form.annee,
      kilometrage: form.kilometrage,
      prixJournalier: form.prixJournalier && form.prixJournalier > 0 ? form.prixJournalier : null,
      statut: form.statut,
      idCategorie: Number(form.idCategorie),
      idAgence: form.idAgence ? Number(form.idAgence) : null,
      idPointRetrait: form.idPointRetrait ? Number(form.idPointRetrait) : null,
    };

    const request = form.idVehicule
      ? this.http.put<Car>('/api/vehicules/' + form.idVehicule, payload)
      : this.http.post<Car>('/api/vehicules', payload);

    const pendingFiles = this.files();
    this.run(
      request.pipe(
        switchMap((saved) => {
          if (!pendingFiles.length) return of(saved);
          const body = new FormData();
          pendingFiles.forEach((f) => body.append('files', f));
          return this.http.post<Car>('/api/vehicules/' + saved.idVehicule + '/images', body);
        }),
      ),
      () => {
        this.cancelEditors();
        this.load();
      },
      form.idVehicule ? 'Véhicule mis à jour.' : 'Véhicule créé.',
    );
  }

  removeCarImage(url: string) {
    const form = this.car();
    if (!form?.idVehicule) return;
    this.run(
      this.http.delete<Car>('/api/vehicules/' + form.idVehicule + '/images', {
        params: { url },
      }),
      (updated) => {
        this.car.set({ ...form, images: [...(updated.images ?? [])] });
        this.load();
      },
      'Photo retirée du véhicule.',
    );
  }

  changeCarStatus(c: Car, statut: string) {
    if (c.statut === statut) return;
    this.run(
      this.http.patch<Car>('/api/vehicules/' + c.idVehicule + '/statut', null, {
        params: { statut },
      }),
      () => this.load(),
      `Statut de ${c.marque} ${c.modele} passé à ${statut}.`,
    );
  }

  removeCar(c: Car) {
    if (!confirm(`Supprimer le véhicule ${c.marque} ${c.modele} (${c.immatriculation}) ?`)) {
      return;
    }
    this.run(
      this.http.delete('/api/vehicules/' + c.idVehicule),
      () => {
        if (this.car()?.idVehicule === c.idVehicule) {
          this.car.set(null);
        }
        this.load();
      },
      'Véhicule supprimé.',
    );
  }

  saveCategory() {
    const form = this.category();
    if (!form) return;

    const payload = {
      nom: form.nom.trim(),
      description: form.description.trim(),
      statut: form.statut,
    };

    const request = form.idCategorie
      ? this.http.put<Category>('/api/categories/' + form.idCategorie, payload)
      : this.http.post<Category>('/api/categories', payload);

    const pendingFile = this.categoryFile();
    this.run(
      request.pipe(
        switchMap((saved) => {
          if (!pendingFile) return of(saved);
          const body = new FormData();
          body.append('file', pendingFile);
          return this.http.post<Category>('/api/categories/' + saved.idCategorie + '/image', body);
        }),
      ),
      () => {
        this.cancelEditors();
        this.load();
      },
      form.idCategorie ? 'Catégorie mise à jour.' : 'Catégorie créée.',
    );
  }

  removeCategoryImage() {
    const form = this.category();
    if (!form?.idCategorie) return;
    this.run(
      this.http.delete<Category>('/api/categories/' + form.idCategorie + '/image'),
      (updated) => {
        this.category.set({ ...form, imageUrl: updated.imageUrl ?? null });
        this.load();
      },
      'Image de la catégorie supprimée.',
    );
  }

  removeCategory(c: Category) {
    if (!confirm(`Supprimer la catégorie « ${c.nom} » ?`)) {
      return;
    }
    this.run(
      this.http.delete('/api/categories/' + c.idCategorie),
      () => {
        if (this.category()?.idCategorie === c.idCategorie) {
          this.category.set(null);
        }
        this.load();
      },
      'Catégorie supprimée.',
    );
  }

  private compareCar(a: Car, b: Car, field: CarSortField): number {
    switch (field) {
      case 'immatriculation':
        return a.immatriculation.localeCompare(b.immatriculation, 'fr');
      case 'marque':
        return a.marque.localeCompare(b.marque, 'fr');
      case 'modele':
        return a.modele.localeCompare(b.modele, 'fr');
      case 'categorie':
        return (a.categorie?.nom ?? '').localeCompare(b.categorie?.nom ?? '', 'fr');
      case 'annee':
        return (a.annee ?? 0) - (b.annee ?? 0);
      case 'kilometrage':
        return (a.kilometrage ?? 0) - (b.kilometrage ?? 0);
      case 'prixJournalier':
        return (rateOf(a) ?? 0) - (rateOf(b) ?? 0);
      case 'statut':
        return a.statut.localeCompare(b.statut, 'fr');
      default:
        return a.idVehicule - b.idVehicule;
    }
  }

  private compareCategory(a: Category, b: Category, field: CategorySortField): number {
    switch (field) {
      case 'nom':
        return a.nom.localeCompare(b.nom, 'fr');
      case 'description':
        return (a.description ?? '').localeCompare(b.description ?? '', 'fr');
      case 'nombreVehicules':
        return (a.nombreVehicules ?? 0) - (b.nombreVehicules ?? 0);
      case 'statut':
        return Number(a.statut) - Number(b.statut);
      default:
        return a.idCategorie - b.idCategorie;
    }
  }
}
