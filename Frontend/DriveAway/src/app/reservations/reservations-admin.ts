import { Component, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { forkJoin } from 'rxjs';
import { Feedback } from '../feedback';
import { Workspace } from '../workspace';
import { base, Late, Page, Reservation, Transfer } from './reservation.models';

@Component({
  selector: 'app-reservations-admin',
  imports: [FormsModule, Feedback],
  templateUrl: './reservations-admin.html',
})
export class ReservationsAdmin extends Workspace {
  today = new Intl.DateTimeFormat('fr-CA', { timeZone: 'Africa/Tunis' }).format(new Date());
  debut = this.today.slice(0, 4) + '-01-01';
  fin = this.today;
  pending = signal<Page<Reservation> | null>(null);
  late = signal<Late[]>([]);
  transfers = signal<Transfer[]>([]);
  revenue = signal<number | null>(null);
  reservationId: number | null = null;
  caution: number | null = null;
  page = 0;
  constructor() {
    super();
    this.load();
  }
  load(page = 0) {
    this.run(
      forkJoin({
        pending: this.http.get<Page<Reservation>>(base, { params: { statut: 'EN_ATTENTE', page } }),
        late: this.http.get<Late[]>(base + '/contrats/en-retard'),
        revenue: this.http.get<{ chiffreAffaires: number }>(base + '/contrats/chiffre-affaires', {
          params: { debut: this.debut, fin: this.fin },
        }),
        transfers: this.http.get<Transfer[]>(base + '/flotte/transferts'),
      }),
      (r) => {
        this.page = page;
        this.pending.set(r.pending);
        this.late.set(r.late);
        this.revenue.set(r.revenue.chiffreAffaires);
        this.transfers.set(r.transfers);
      },
    );
  }
  confirm(r: Reservation) {
    this.run(
      this.http.patch(base + '/' + r.idReservation + '/confirmation', {}),
      () => {
        this.reservationId = r.idReservation;
        this.load();
      },
      'Réservation confirmée. Vous pouvez établir le contrat.',
    );
  }
  contract() {
    this.run(
      this.http.post(base + '/contrats', {
        reservationId: this.reservationId,
        caution: this.caution,
      }),
      () => {
        this.reservationId = null;
        this.caution = null;
        this.load();
      },
      'Contrat établi.',
    );
  }
}
