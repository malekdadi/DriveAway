import { Component, DestroyRef, inject, input, output, signal } from '@angular/core';
import { DriveForms } from '../validation';
import { Observable, catchError, forkJoin, map, of, switchMap, throwError } from 'rxjs';
import { Feedback } from '../feedback';
import { Workspace } from '../workspace';
import { shrinkPhoto } from './photo-upload';
import { CarPhoto, CarReport, Contract, base, money } from './reservation.models';
import { FieldRule } from './field-rule';
import { ReservationIcon } from './reservation-icon';
import { ReservationPicture } from './reservation-picture';

type Moment = CarPhoto['moment'];
const kinds: Record<string, string> = {
  RAYURE: 'Rayure',
  BOSSE: 'Bosse',
  PNEU: 'Pneu',
  JANTE: 'Jante',
  VITRE: 'Vitre',
  PHARE: 'Phare',
  RETROVISEUR: 'Rétroviseur',
  INTERIEUR: 'Intérieur',
  AUTRE: 'Autre',
};
const levels: Record<string, string> = { LEGERE: 'Légère', MOYENNE: 'Moyenne', GRAVE: 'Grave' };

/** État des lieux : photos au départ et au retour, dommages et caution. Client : résultat seulement. */
@Component({
  selector: 'app-car-condition',
  imports: [Feedback, DriveForms, FieldRule, ReservationIcon, ReservationPicture],
  templateUrl: './car-condition.html',
  styleUrls: ['./reservation-ui.css', './smart-panel.css'],
})
export class CarCondition extends Workspace {
  readonly contract = input.required<Contract>();
  readonly admin = input(false);
  readonly carName = input('');
  /** L'agent enregistre la suite depuis ce bloc, sans chercher le bouton de la ligne. */
  readonly departure = output<void>();
  readonly comeBack = output<void>();

  readonly max = 6;
  readonly money = money;
  readonly kinds = kinds;
  readonly levels = levels;
  readonly kindCodes = Object.keys(kinds);
  readonly levelCodes = Object.keys(levels);
  readonly moments: [Moment, string][] = [
    ['DEPART', 'Au départ'],
    ['RETOUR', 'Au retour'],
  ];
  readonly photos = signal<(CarPhoto & { src: string })[]>([]);
  readonly report = signal<CarReport | null>(null);
  readonly preparing = signal(false);
  readonly comparing = signal(false);
  draft = { type: 'RAYURE', gravite: 'LEGERE', emplacement: '' };
  private gone = false;

  constructor() {
    super();
    inject(DestroyRef).onDestroy(() => {
      this.gone = true;
      this.release();
    });
  }
  ngOnInit() {
    this.load();
  }
  private get url() {
    return base + '/contrats/' + this.contract().idContrat + '/etat-des-lieux';
  }
  load() {
    this.run(
      forkJoin({
        report: this.http
          .get<CarReport>(this.url)
          .pipe(catchError((e) => (e.status === 404 ? of(null) : throwError(() => e)))),
        photos: this.admin()
          ? this.pictures(this.http.get<CarPhoto[]>(this.url + '/photos'))
          : of([]),
      }),
      (d) => {
        this.report.set(d.report);
        this.showPhotos(d.photos);
      },
    );
  }
  /** Les photos sont protégées : elles passent par HttpClient, qui ajoute le jeton de connexion. */
  private pictures(list: Observable<CarPhoto[]>) {
    return list.pipe(
      switchMap((photos) =>
        photos.length
          ? forkJoin(
              photos.map((p) =>
                this.http.get(p.url, { responseType: 'blob' }).pipe(
                  map((blob) => ({ ...p, blob })),
                  catchError(() => of({ ...p, blob: null })),
                ),
              ),
            )
          : of([]),
      ),
    );
  }
  private showPhotos(photos: (CarPhoto & { blob: Blob | null })[]) {
    this.release();
    if (this.gone) return;
    this.photos.set(
      photos.map(({ blob, ...p }) => ({ ...p, src: blob ? URL.createObjectURL(blob) : '' })),
    );
  }
  private release() {
    for (const p of this.photos()) if (p.src) URL.revokeObjectURL(p.src);
  }
  of(moment: Moment) {
    return this.photos().filter((p) => p.moment === moment);
  }
  /** Départ : avant que la voiture parte. Retour : une fois partie, jusqu'au rapport. */
  open(moment: Moment) {
    const c = this.contract();
    if (c.statut === 'RESILIE') return false;
    return moment === 'DEPART' ? c.kilometrageDepart == null : c.kilometrageDepart != null;
  }
  get charged() {
    return !!this.report()?.dommages.some((d) => !d.ecarte);
  }
  get left() {
    return this.contract().kilometrageDepart != null && this.contract().statut !== 'RESILIE';
  }

  // ---------- Photos ----------
  async add(event: Event, moment: Moment) {
    const field = event.target as HTMLInputElement;
    const files = [...(field.files ?? [])];
    field.value = '';
    if (!files.length || this.busy() || this.preparing()) return;
    const room = this.max - this.of(moment).length;
    if (files.length > room) {
      this.error.set('Encore ' + room + ' photo(s) possible(s) : ' + this.max + ' au maximum.');
      return;
    }
    const body = new FormData();
    body.append('moment', moment);
    this.preparing.set(true);
    try {
      for (const file of files) body.append('photos', await shrinkPhoto(file));
    } catch (e) {
      this.error.set((e as Error).message);
      return;
    } finally {
      this.preparing.set(false);
    }
    if (this.gone) return;
    this.run(this.pictures(this.http.post<CarPhoto[]>(this.url + '/photos', body)), (photos) => {
      this.showPhotos(photos);
      // Photo du retour : comparaison immédiate, sauf si elle effaçait des dommages déjà notés.
      if (moment === 'RETOUR' && this.of('DEPART').length && !this.report()?.dommages.length)
        this.analyse();
    });
  }
  removePhoto(p: CarPhoto) {
    if (!confirm('Retirer cette photo ?')) return;
    this.run(
      this.http
        .delete(p.url)
        .pipe(switchMap(() => this.pictures(this.http.get<CarPhoto[]>(this.url + '/photos')))),
      (photos) => this.showPhotos(photos),
    );
  }

  // ---------- Rapport ----------
  private update(request: Observable<CarReport>) {
    this.run(request, (report) => {
      this.report.set(report);
      this.comparing.set(false);
    });
  }
  /** L'IA compare les photos : les dommages trouvés s'affichent, déjà remplis et chiffrés. */
  analyse() {
    this.comparing.set(true);
    this.update(
      this.http.post<CarReport>(this.url + '/analyse', {}).pipe(
        catchError((e) => {
          this.comparing.set(false);
          return throwError(() => e);
        }),
      ),
    );
  }
  addDamage() {
    this.update(this.http.post<CarReport>(this.url + '/dommages', this.draft));
    this.draft = { ...this.draft, emplacement: '' };
  }
  dismiss(numero: number) {
    this.update(this.http.patch<CarReport>(this.url + '/dommages/' + numero + '/ecarter', {}));
  }
  validate() {
    this.update(this.http.patch<CarReport>(this.url + '/validation', {}));
  }
}
