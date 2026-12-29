import { Component, DestroyRef, computed, inject, input, output, signal } from '@angular/core';
import { Feedback } from '../feedback';
import { Workspace } from '../workspace';
import { shrinkPhoto } from './photo-upload';
import { LicenceCheck as Check, base, frDate } from './reservation.models';
import { ReservationIcon } from './reservation-icon';
import { ReservationPicture } from './reservation-picture';

/** Permis du client et des conducteurs supplémentaires : le client envoie la photo, l’IA décide. L’agence voit le résultat. */
@Component({
  selector: 'app-licence-check',
  imports: [Feedback, ReservationIcon, ReservationPicture],
  templateUrl: './licence-check.html',
  styleUrls: ['./reservation-ui.css', './smart-panel.css'],
})
export class LicenceCheck extends Workspace {
  readonly reservationId = input.required<number>();
  readonly client = input('');
  readonly drivers = input<string[]>([]);
  readonly admin = input(false);
  /** Réservation en attente ou confirmée : une photo peut encore être envoyée. */
  readonly open = input(true);

  /** Le permis du client vient d'être contrôlé : le contrat ou la réservation peut changer. */
  readonly decided = output<void>();

  readonly frDate = frDate;
  readonly checks = signal<Check[]>([]);
  readonly preparing = signal(false);
  private gone = false;

  /** Une ligne par conducteur, avec sa dernière vérification. */
  readonly people = computed(() =>
    [null, ...this.drivers()].map((name) => ({
      name,
      label: name ?? (this.client() || 'Client'),
      check: this.checks().find(
        (c) => (c.conducteur ?? '').toLowerCase() === (name ?? '').toLowerCase(),
      ),
    })),
  );

  constructor() {
    super();
    inject(DestroyRef).onDestroy(() => (this.gone = true));
  }
  ngOnInit() {
    this.load();
  }
  load(message = '') {
    this.run(
      this.http.get<Check[]>(base + '/' + this.reservationId() + '/permis'),
      (checks) => this.checks.set(checks),
      message,
    );
  }
  async send(event: Event, driver: string | null) {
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
    if (this.gone) return;
    const body = new FormData();
    body.append('image', photo);
    if (driver) body.append('conducteur', driver);
    this.run(
      this.http.post<Check>(base + '/' + this.reservationId() + '/permis', body),
      (check) => {
        this.checks.update((all) => [check, ...all]);
        if (!driver) this.decided.emit();
      },
    );
  }
}
