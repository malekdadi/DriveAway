import { Component, DestroyRef, inject, input, linkedSignal, output, signal } from '@angular/core';
import { NgTemplateOutlet } from '@angular/common';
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

/**
 * État des lieux, dans l'ordre : 1. départ (photo, kilométrage) → 2. retour (photo, kilométrage)
 * → 3. l'IA compare et remplit les dommages → 4. l'agent valide. Client : résultat seulement.
 */
@Component({
  selector: 'app-car-condition',
  imports: [NgTemplateOutlet, Feedback, DriveForms, FieldRule, ReservationIcon, ReservationPicture],
  templateUrl: './car-condition.html',
  styleUrls: ['./reservation-ui.css', './smart-panel.css', './car-condition.css'],
})
export class CarCondition extends Workspace {
  readonly contract = input.required<Contract>();
  readonly admin = input(false);
  readonly carName = input('');
  /** Le départ ou le retour vient d'être enregistré : la liste des contrats doit être rechargée. */
  readonly changed = output<void>();
  /** Contrat à jour, sans attendre le rechargement de la liste. */
  readonly current = linkedSignal(() => this.contract());

  readonly max = 6;
  readonly money = money;
  readonly kinds = kinds;
  readonly levels = levels;
  readonly kindCodes = Object.keys(kinds);
  readonly levelCodes = Object.keys(levels);
  readonly moments: { code: Moment; name: string; photo: string; km: string; save: string }[] = [
    {
      code: 'DEPART',
      name: 'Départ',
      photo: 'Photo avant',
      km: 'Kilométrage au départ',
      save: 'Enregistrer le départ',
    },
    {
      code: 'RETOUR',
      name: 'Retour',
      photo: 'Photo après',
      km: 'Kilométrage au retour',
      save: 'Enregistrer le retour',
    },
  ];
  km: number | null = null;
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
  /** Le retour peut aussi être enregistré depuis la ligne du contrat. */
  ngOnChanges() {
    this.compareWhenReady();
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
    const c = this.current();
    if (c.statut === 'RESILIE') return false;
    return moment === 'DEPART' ? c.kilometrageDepart == null : c.kilometrageDepart != null;
  }
  get charged() {
    return !!this.report()?.dommages.some((d) => !d.ecarte);
  }
  /** Voiture partie sans photo : l'IA n'a rien à comparer, l'agent note les dommages. */
  get byHand() {
    return this.left && !this.of('DEPART').length;
  }
  /** La photo passe avant le kilométrage. Partie sans photo : celle du retour ne servirait à rien. */
  photoMissing(moment: Moment) {
    return !this.byHand && !this.of(moment).length;
  }
  get toCharge() {
    return (this.report()?.dommages ?? []).reduce((sum, d) => sum + (d.ecarte ? 0 : d.montant), 0);
  }
  get left() {
    return this.current().kilometrageDepart != null && this.current().statut !== 'RESILIE';
  }
  get returned() {
    return this.current().statut === 'TERMINE';
  }
  kmOf(moment: Moment) {
    const c = this.current();
    return moment === 'DEPART' ? c.kilometrageDepart : c.kilometrageRetour;
  }
  /** Les champs remplis par l'IA se corrigent jusqu'à la validation. */
  get editable() {
    return this.admin() && this.report()?.statut === 'A_VERIFIER_MANUELLEMENT';
  }
  /** Ce qui manque encore avant la comparaison, ou rien. */
  get missing() {
    if (!this.left) return 'D’abord le départ de la voiture (étape 1).';
    if (!this.of('DEPART').length)
      return 'Pas de photo au départ : l’IA ne peut pas comparer. Notez les dommages à la main.';
    if (!this.of('RETOUR').length) return 'Il manque la photo après (étape 2).';
    if (!this.returned) return 'Il manque le kilométrage au retour (étape 2).';
    return '';
  }

  // ---------- Départ et retour ----------
  saveKm(moment: Moment) {
    const body =
      moment === 'DEPART' ? { kilometrageDepart: this.km } : { kilometrageRetour: this.km };
    this.run(
      this.http.patch<Contract>(
        base +
          '/contrats/' +
          this.current().idContrat +
          (moment === 'DEPART' ? '/depart' : '/retour'),
        body,
      ),
      (c) => {
        this.km = null;
        this.current.set(c);
        this.changed.emit();
        this.compareWhenReady();
      },
    );
  }
  /** Les deux photos et les deux kilométrages sont là : l'IA compare, sans effacer des dommages déjà notés. */
  private compareWhenReady() {
    if (this.admin() && !this.busy() && !this.missing && !this.report()?.dommages?.length)
      this.analyse();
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
      this.compareWhenReady();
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
  /** Corrige un champ rempli par l'IA ; le serveur recalcule le prix. */
  correct(d: CarReport['dommages'][number], change: object) {
    const { type, gravite, emplacement } = d;
    this.update(
      this.http.patch<CarReport>(this.url + '/dommages/' + d.numero, {
        type,
        gravite,
        emplacement,
        ...change,
      }),
    );
  }
  dismiss(numero: number) {
    this.update(this.http.patch<CarReport>(this.url + '/dommages/' + numero + '/ecarter', {}));
  }
  validate() {
    this.update(this.http.patch<CarReport>(this.url + '/validation', {}));
  }
}
