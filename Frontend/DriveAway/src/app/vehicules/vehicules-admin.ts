import { NgbDropdownModule, NgbPagination } from '@ng-bootstrap/ng-bootstrap';
import { Component, ElementRef, signal, viewChild } from '@angular/core';
import { DriveForms } from '../validation';
import { forkJoin, switchMap, map } from 'rxjs';
import { Workspace } from '../workspace';
import { Feedback } from '../feedback';
import { Car, Category, photo } from './vehicule.models';

@Component({
  selector: 'app-vehicules-admin',
  imports: [NgbDropdownModule, NgbPagination, DriveForms, Feedback],
  templateUrl: './vehicules-admin.html',
})
export class VehiculesAdmin extends Workspace {
  cars = signal<Car[]>([]);
  photo = photo;
  query = '';
  status = '';
  page = 1;
  get statuses() {
    return [...new Set(this.cars().map((c) => c.statut))];
  }
  get results() {
    return this.cars().filter(
      (c) =>
        (!this.status || this.status === c.statut) &&
        [c.marque, c.modele, c.immatriculation, c.categorie.nom]
          .join(' ')
          .toLowerCase()
          .includes(this.query.trim().toLowerCase()),
    );
  }
  categories = signal<Category[]>([]);
  dialog = viewChild.required<ElementRef<HTMLDialogElement>>('dialog');
  kind: 'vehicules' | 'categories' = 'vehicules';
  car = this.blankCar();
  category = { nom: '', description: '', statut: true };
  id?: number;
  files: File[] = [];
  toFiles(files: FileList) {
    return Array.from(files);
  }
  existing: string[] = [];
  get available() {
    return this.cars().filter((c) => c.statut === 'DISPONIBLE').length;
  }
  blankCar() {
    return {
      marque: '',
      modele: '',
      immatriculation: '',
      annee: null as number | null,
      kilometrage: null as number | null,
      statut: 'DISPONIBLE',
      idCategorie: null as number | null,
    };
  }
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
      (data) => {
        this.page = 1;
        this.cars.set(data.cars);
        this.categories.set(data.categories);
      },
    );
  }
  editCar(c?: Car) {
    this.kind = 'vehicules';
    this.id = c?.idVehicule;
    this.car = c
      ? {
          marque: c.marque,
          modele: c.modele,
          immatriculation: c.immatriculation,
          annee: c.annee,
          kilometrage: c.kilometrage,
          statut: c.statut,
          idCategorie: c.categorie.idCategorie,
        }
      : this.blankCar();
    this.open(c?.images ?? []);
  }
  editCategory(c?: Category) {
    this.kind = 'categories';
    this.id = c?.idCategorie;
    this.category = c
      ? { nom: c.nom, description: c.description, statut: c.statut }
      : { nom: '', description: '', statut: true };
    this.open(c?.imageUrl ? [c.imageUrl] : []);
  }
  open(images: string[]) {
    this.error.set('');
    this.success.set('');
    this.existing = images;
    this.files = [];
    const modal = this.dialog().nativeElement;
    const input = modal.querySelector<HTMLInputElement>('input[type=file]');
    if (input) input.value = '';
    modal.showModal();
  }
  save() {
    if (
      this.files.some(
        (f) =>
          !['image/jpeg', 'image/png'].includes(f.type) || !f.size || f.size > 10 * 1024 * 1024,
      ) ||
      this.files.reduce((total, f) => total + f.size, 0) > 25 * 1024 * 1024
    ) {
      this.error.set('Photos JPEG ou PNG uniquement, 10 Mo par fichier et 25 Mo au total.');
      return;
    }
    const vehicle = this.kind === 'vehicules';
    const base = '/api/' + this.kind;
    const body = vehicle ? this.car : this.category;
    const done = () => {
      this.dialog().nativeElement.close();
      this.load();
    };
    if (!this.files.length) {
      this.run(
        this.id ? this.http.put(base + '/' + this.id, body) : this.http.post(base, body),
        done,
        'Enregistrement effectué.',
      );
      return;
    }
    // JSON DTOs exclude images. Use the existing multipart controller and
    // verify persistence because both flash errors and success redirect.
    const form = new FormData();
    for (const [key, value] of Object.entries(body))
      if (value != null) form.append(key, String(value));
    if (this.id) form.append(vehicle ? 'idVehicule' : 'idCategorie', String(this.id));
    if (vehicle) form.append('images', this.existing.join(', '));
    for (const file of this.files) form.append(vehicle ? 'imageFiles' : 'imageFile', file);
    const prior = new Set(
      vehicle
        ? this.cars().flatMap((c) => c.images ?? [])
        : this.categories().map((c) => c.imageUrl),
    );
    const check = this.http
      .post('/api/media-forms/' + this.kind + '/save', form, { responseType: 'text' })
      .pipe(
        switchMap(() =>
          vehicle
            ? this.http
                .get<Car[]>(base)
                .pipe(
                  map(
                    (rows) =>
                      rows.find((c) => c.immatriculation === this.car.immatriculation)?.images ??
                      [],
                  ),
                )
            : this.http
                .get<Category[]>(base)
                .pipe(map((rows) => [rows.find((c) => c.nom === this.category.nom)?.imageUrl])),
        ),
      );
    this.run(check, (images) => {
      if (!images.some((url) => url && !prior.has(url))) {
        this.error.set('Import non confirmé. Actualisez la liste avant de réessayer.');
        return;
      }
      done();
      this.success.set('Images enregistrées.');
    });
  }
  remove(kind: string, id: number, name: string) {
    if (confirm('Supprimer ' + name + ' ?'))
      this.run(
        this.http.delete('/api/' + kind + '/' + id),
        () => this.load(),
        'Suppression effectuée.',
      );
  }
}
