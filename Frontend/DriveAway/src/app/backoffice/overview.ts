import { Component, signal } from '@angular/core';
import { DriveForms } from '../validation';
import { RouterLink } from '@angular/router';
import { forkJoin } from 'rxjs';
import { Workspace } from '../workspace';
import { Feedback } from '../feedback';
import { Car } from '../vehicules/vehicule.models';
import { base, Page, Reservation } from '../reservations/reservation.models';

interface Annual {
  annee: number;
  chiffreAffairesTotal: number;
  nombreContrats: number;
  mois: { mois: number; libelle: string; chiffreAffaires: number; nombreContrats: number }[];
}
@Component({
  selector: 'app-overview',
  imports: [DriveForms, RouterLink, Feedback],
  templateUrl: './overview.html',
})
export class Overview extends Workspace {
  year = new Date().getFullYear();
  report = signal<Annual | null>(null);
  pending = signal<Page<Reservation> | null>(null);
  fleet = signal<Car[]>([]);
  peak = 1;
  breakdown: { label: string; count: number }[] = [];
  constructor() {
    super();
    this.load();
  }
  load() {
    this.run(
      forkJoin({
        annual: this.http.get<Annual>(base + '/statistiques/chiffre-affaires-mensuel', {
          params: { annee: this.year },
        }),
        fleet: this.http.get<Car[]>('/api/vehicules'),
        pending: this.http.get<Page<Reservation>>(base, {
          params: { statut: 'EN_ATTENTE', page: 0 },
        }),
      }),
      ({ annual, fleet, pending }) => {
        this.report.set(annual);
        this.fleet.set(fleet);
        this.pending.set(pending);
        this.peak = Math.max(1, ...annual.mois.map((m) => m.chiffreAffaires));
        this.breakdown = [...new Set(fleet.map((c) => c.statut))].map((label) => ({
          label,
          count: fleet.filter((c) => c.statut === label).length,
        }));
      },
    );
  }
}
