import { Component, computed, input, signal } from '@angular/core';
import { DriveForms } from '../validation';
import { Feedback } from '../feedback';
import { Workspace } from '../workspace';
import { Accident, AccidentDraft, Contract, base, frDate } from './reservation.models';
import { FieldRule } from './field-rule';
import { ReservationIcon } from './reservation-icon';
import { ReservationPicture } from './reservation-picture';

const today = () => new Date().toLocaleDateString('sv-SE');

/**
 * Accidents. Client : il raconte, l’IA gratuite remplit la fiche, il la vérifie et l’envoie.
 * Agence : dossiers d’un contrat, ou tous les dossiers ouverts si aucun contrat n’est donné.
 */
@Component({
  selector: 'app-accident-panel',
  imports: [Feedback, DriveForms, FieldRule, ReservationIcon, ReservationPicture],
  templateUrl: './accident-panel.html',
  styleUrls: ['./reservation-ui.css', './smart-panel.css', './accident-panel.css'],
})
export class AccidentPanel extends Workspace {
  readonly contract = input<Contract | null>(null);
  readonly admin = input(false);
  readonly carName = input<(id: number) => string>();

  readonly frDate = frDate;
  readonly files = signal<Accident[]>([]);
  /** Étape en cours : rien, le récit, puis la fiche à vérifier. */
  readonly step = signal<'' | 'story' | 'form'>('');
  readonly draft = signal<AccidentDraft | null>(null);
  readonly canDeclare = computed(() => {
    const c = this.contract();
    return !this.admin() && c?.statut === 'EN_COURS' && c.kilometrageDepart != null;
  });
  story = '';
  form = this.blank();
  today = today();

  ngOnInit() {
    this.load();
  }
  private get url() {
    return base + '/' + this.contract()!.reservationId + '/accidents';
  }
  load(message = '') {
    this.run(
      this.http.get<Accident[]>(this.contract() ? this.url : base + '/accidents'),
      (files) => this.files.set(files),
      message,
    );
  }
  private blank() {
    return {
      dateAccident: '',
      lieu: '',
      degats: '',
      blesses: null as boolean | null,
      roulable: null as boolean | null,
    };
  }
  start() {
    this.story = '';
    this.form = this.blank();
    this.draft.set(null);
    this.success.set('');
    this.today = today();
    this.step.set('story');
  }
  analyse() {
    this.run(this.http.post<AccidentDraft>(this.url + '/analyse', { recit: this.story }), (d) => {
      this.draft.set(d);
      this.form = {
        dateAccident: d.dateAccident ?? '',
        lieu: d.lieu ?? '',
        degats: d.degats.join('\n'),
        blesses: d.blesses,
        roulable: d.roulable,
      };
      this.step.set('form');
    });
  }
  send() {
    const degats = this.form.degats
      .split('\n')
      .map((d) => d.trim())
      .filter(Boolean);
    this.run(
      this.http.post<Accident>(this.url, { ...this.form, degats, recit: this.story }),
      (a) => {
        this.files.update((all) => [a, ...all]);
        this.step.set('');
      },
      'Déclaration envoyée : l’agence est prévenue.',
    );
  }
  close(a: Accident) {
    this.run(this.http.patch<Accident>(base + '/accidents/' + a.idDossier + '/cloture', {}), () =>
      this.load('Dossier ' + a.numero + ' clos : la voiture peut être relouée.'),
    );
  }
}
