import { Component, DestroyRef, inject, input, signal } from '@angular/core';
import { DriveForms } from '../validation';
import { Feedback } from '../feedback';
import { Workspace } from '../workspace';
import { shrinkPhoto } from './photo-upload';
import { Fine, FineDraft, FineSearch, base, frDate, money } from './reservation.models';
import { FieldRule } from './field-rule';
import { ReservationIcon } from './reservation-icon';
import { ReservationPicture } from './reservation-picture';

const url = base + '/amendes';
const today = () => new Date().toLocaleDateString('sv-SE');

/**
 * Amendes. Agence : photo du PV, l’IA gratuite remplit la fiche, l’agent la vérifie, le serveur trouve le client.
 * Avec une réservation : ses amendes seulement, en lecture.
 */
@Component({
  selector: 'app-fine-panel',
  imports: [Feedback, DriveForms, FieldRule, ReservationIcon, ReservationPicture],
  templateUrl: './fine-panel.html',
  styleUrls: ['./reservation-ui.css', './smart-panel.css', './accident-panel.css'],
})
export class FinePanel extends Workspace {
  readonly reservationId = input<number | null>(null);
  readonly carName = input<(id: number) => string>();
  readonly clientName = input<(id: number) => string>();

  readonly money = money;
  readonly frDate = frDate;
  readonly fines = signal<Fine[]>([]);
  readonly editing = signal(false);
  /** Problème de lecture de la photo. */
  readonly note = signal('');
  readonly found = signal<FineSearch | null>(null);
  readonly preparing = signal(false);
  /** Amende dont la suppression attend une confirmation. */
  readonly deleting = signal<number | null>(null);
  form = this.blank();
  today = today();
  /** Une année mal tapée (0026) est refusée. */
  readonly oldest = Number(this.today.slice(0, 4)) - 5 + '-01-01';
  private gone = false;

  constructor() {
    super();
    inject(DestroyRef).onDestroy(() => (this.gone = true));
  }
  ngOnInit() {
    this.load();
  }
  load(message = '') {
    const id = this.reservationId();
    this.run(
      this.http.get<Fine[]>(id == null ? url : base + '/' + id + '/amendes'),
      (fines) => this.fines.set(fines),
      message,
    );
  }
  private blank() {
    return {
      numeroPv: '',
      immatriculation: '',
      dateInfraction: '',
      montant: null as number | null,
      motif: '',
      contratId: null as number | null,
    };
  }
  start(note = '') {
    this.form = this.blank();
    this.found.set(null);
    this.success.set('');
    this.note.set(note);
    this.today = today();
    this.editing.set(true);
  }
  async read(event: Event) {
    const field = event.target as HTMLInputElement;
    const file = field.files?.[0];
    field.value = '';
    if (!file || this.busy() || this.preparing()) return;
    this.preparing.set(true);
    let photo: File;
    try {
      photo = await shrinkPhoto(file);
    } catch (e) {
      this.error.set((e as Error).message);
      return;
    } finally {
      this.preparing.set(false);
    }
    if (!this.gone) this.analyse(photo);
  }
  analyse(photo: File) {
    const body = new FormData();
    body.append('image', photo);
    this.run(this.http.post<FineDraft>(url + '/lecture', body), (d) => {
      this.start(d.message ?? '');
      this.form = {
        numeroPv: d.numeroPv ?? '',
        immatriculation: d.immatriculation ?? '',
        dateInfraction: d.dateInfraction ?? '',
        montant: d.montant,
        motif: d.motif ?? '',
        contratId: null,
      };
    });
  }
  /** Plaque ou date corrigée : le client trouvé avant n'est plus valable. */
  reset() {
    this.found.set(null);
    this.form.contratId = null;
  }
  search() {
    this.reset();
    const { immatriculation, dateInfraction } = this.form;
    this.run(
      this.http.get<FineSearch>(url + '/responsable', {
        params: { immatriculation, date: dateInfraction },
      }),
      (r) => {
        this.found.set(r);
        if (r.locations.length === 1) this.form.contratId = r.locations[0].contratId;
      },
    );
  }
  save() {
    if (!this.found()) {
      this.search();
      return;
    }
    this.run(this.http.post<Fine>(url, this.form), (f) => {
      this.editing.set(false);
      this.fines.update((all) => [f, ...all]);
      this.success.set(
        f.clientId == null
          ? 'Amende enregistrée : elle est à la charge de l’agence.'
          : 'Amende enregistrée : ' + this.client(f.clientId) + ' doit ' + money(f.total) + '.',
      );
    });
  }
  pay(f: Fine) {
    this.run(this.http.patch<Fine>(url + '/' + f.idAmende + '/paiement', {}), () =>
      this.load('Amende ' + f.numeroPv + ' payée.'),
    );
  }
  remove(f: Fine) {
    if (this.deleting() !== f.idAmende) {
      this.deleting.set(f.idAmende);
      return;
    }
    this.run(this.http.delete(url + '/' + f.idAmende), () => {
      this.deleting.set(null);
      this.load('Amende ' + f.numeroPv + ' supprimée.');
    });
  }
  client(id: number) {
    return this.clientName()?.(id) ?? 'Client n° ' + id;
  }
}
