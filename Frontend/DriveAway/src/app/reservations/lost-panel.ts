import { Component, input, signal } from '@angular/core';
import { DriveForms } from '../validation';
import { Observable, forkJoin, map } from 'rxjs';
import { Feedback } from '../feedback';
import { Car } from '../vehicules/vehicule.models';
import { Workspace } from '../workspace';
import { FoundItem, LostItem, base, frDate } from './reservation.models';
import { FieldRule } from './field-rule';
import { ReservationIcon } from './reservation-icon';
import { ReservationPicture } from './reservation-picture';

const types = {
  LUNETTES: 'Lunettes',
  TELEPHONE: 'Téléphone',
  CLES: 'Clés',
  PORTEFEUILLE: 'Portefeuille',
  SAC: 'Sac ou valise',
  VETEMENT: 'Vêtement',
  BIJOU: 'Bijou ou montre',
  DOCUMENT: 'Document ou livre',
  ELECTRONIQUE: 'Appareil électronique',
  ENFANT: 'Affaire d’enfant',
  AUTRE: 'Autre',
} as Record<string, string>;
const colours = {
  NOIR: 'Noir',
  BLANC: 'Blanc',
  GRIS: 'Gris ou argenté',
  ROUGE: 'Rouge',
  BLEU: 'Bleu',
  VERT: 'Vert',
  JAUNE: 'Jaune ou doré',
  MARRON: 'Marron ou beige',
  ROSE: 'Rose ou violet',
  ORANGE: 'Orange',
} as Record<string, string>;
const today = () => new Date().toLocaleDateString('sv-SE');

/**
 * Objets oubliés. Client (avec une réservation) : il décrit son objet et suit la recherche.
 * Agence (sans réservation) : elle note les objets trouvés, puis les remet au bon client.
 */
@Component({
  selector: 'app-lost-panel',
  imports: [Feedback, DriveForms, FieldRule, ReservationIcon, ReservationPicture],
  templateUrl: './lost-panel.html',
  styleUrls: ['./reservation-ui.css', './smart-panel.css', './accident-panel.css'],
})
export class LostPanel extends Workspace {
  readonly reservationId = input<number | null>(null);
  /** Contrat vu par l'agence : lecture seule. */
  readonly readOnly = input(false);
  readonly cars = input<Car[]>([]);
  readonly clientName = input<(id: number) => string>();

  readonly frDate = frDate;
  readonly types = Object.entries(types);
  readonly colours = Object.entries(colours);
  readonly lost = signal<LostItem[]>([]);
  readonly found = signal<FoundItem[]>([]);
  /** Étape en cours : rien, la description, puis la fiche à vérifier. */
  readonly step = signal<'' | 'text' | 'form'>('');
  readonly note = signal('');
  readonly deleting = signal<number | null>(null);
  form = this.blank();
  today = today();
  /** Une année mal tapée (0026) est refusée. */
  readonly oldest = Number(this.today.slice(0, 4)) - 5 + '-01-01';

  ngOnInit() {
    this.load();
  }
  load(message = '') {
    const id = this.reservationId();
    const lists: Observable<{ lost: LostItem[]; found: FoundItem[] }> =
      id == null
        ? forkJoin({
            lost: this.http.get<LostItem[]>(base + '/objets-perdus'),
            found: this.http.get<FoundItem[]>(base + '/objets-trouves'),
          })
        : this.http
            .get<LostItem[]>(base + '/' + id + '/objets-perdus')
            .pipe(map((lost) => ({ lost, found: [] })));
    this.run(
      lists,
      (d) => {
        this.lost.set(d.lost);
        this.found.set(d.found);
      },
      message,
    );
  }
  private blank() {
    return {
      vehiculeId: null as number | null,
      dateTrouve: today(),
      description: '',
      categorie: null as string | null,
      couleur: null as string | null,
    };
  }
  start() {
    this.today = today();
    this.form = this.blank();
    this.success.set('');
    this.step.set('text');
  }
  analyse() {
    this.run(
      this.http.post<{ categorie: string | null; couleur: string | null }>(
        base + '/objets/analyse',
        { description: this.form.description },
      ),
      (d) => {
        this.form.categorie = d.categorie;
        this.form.couleur = d.couleur;
        this.note.set(d.categorie ? '' : 'L’IA ne répond pas : choisissez le type vous-même.');
        this.step.set('form');
      },
    );
  }
  save() {
    const id = this.reservationId();
    const { description, categorie, couleur } = this.form;
    if (id != null) {
      this.run(
        this.http.post<LostItem>(base + '/' + id + '/objets-perdus', {
          description,
          categorie,
          couleur,
        }),
        (item) => {
          this.step.set('');
          this.lost.update((all) => [item, ...all]);
          this.success.set(
            item.statut === 'PROPOSE'
              ? 'Bonne nouvelle : un objet ressemblant est déjà à l’agence.'
              : 'Déclaration envoyée. Vous serez prévenu si l’objet est trouvé.',
          );
        },
      );
      return;
    }
    this.run(this.http.post<FoundItem>(base + '/objets-trouves', this.form), (item) => {
      this.step.set('');
      const n = item.correspondances.length;
      this.load(
        n
          ? 'Correspondance trouvée : ' +
              (n > 1 ? n + ' clients sont prévenus.' : 'le client est prévenu.')
          : 'Objet noté. Aucun client ne le cherche pour le moment.',
      );
    });
  }
  private update(item: FoundItem, lost: LostItem, action: string, message: string) {
    this.run(
      this.http.patch(
        base + '/objets-trouves/' + item.idObjetTrouve + '/' + action,
        {},
        { params: { objetPerduId: lost.idObjetPerdu } },
      ),
      () => this.load(message),
    );
  }
  give(item: FoundItem, lost: LostItem) {
    this.update(item, lost, 'remise', 'Objet rendu à ' + this.client(lost.clientId) + '.');
  }
  reject(item: FoundItem, lost: LostItem) {
    this.update(item, lost, 'refus', 'Proposition retirée : l’objet reste à l’agence.');
  }
  remove(item: FoundItem) {
    if (this.deleting() !== item.idObjetTrouve) {
      this.deleting.set(item.idObjetTrouve);
      return;
    }
    this.run(this.http.delete(base + '/objets-trouves/' + item.idObjetTrouve), () => {
      this.deleting.set(null);
      this.load('Objet supprimé.');
    });
  }
  kind(item: { categorie: string; couleur: string | null }) {
    return types[item.categorie] + (item.couleur ? ' · ' + colours[item.couleur] : '');
  }
  car(id: number) {
    const c = this.cars().find((x) => x.idVehicule === id);
    return c ? c.marque + ' ' + c.modele + ' · ' + c.immatriculation : 'Véhicule n° ' + id;
  }
  client(id: number) {
    return this.clientName()?.(id) ?? 'Client n° ' + id;
  }
}
