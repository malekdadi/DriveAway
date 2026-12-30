import { Component, signal } from '@angular/core';
import { DriveForms } from '../validation';
import { RouterLink } from '@angular/router';
import { HttpErrorResponse } from '@angular/common/http';
import { catchError, forkJoin, map, Observable, of } from 'rxjs';
import { Workspace } from '../workspace';
import { Feedback } from '../feedback';
import { Car } from '../vehicules/vehicule.models';
import { base, Page, Reservation } from '../reservations/reservation.models';

interface LoadResult<T> {
  data: T | null;
  error: string;
}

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
  reportError = signal('');
  fleetError = signal('');
  pendingError = signal('');
  peak = 1;
  breakdown: { label: string; count: number }[] = [];
  constructor() {
    super();
    this.load();
  }
  load() {
    this.run(
      forkJoin({
        annual: this.capture(
          this.http.get<Annual>(base + '/statistiques/chiffre-affaires-mensuel', {
            params: { annee: this.year },
          }),
        ),
        fleet: this.capture(this.http.get<Car[]>('/api/vehicules')),
        pending: this.capture(
          this.http.get<Page<Reservation>>(base, {
            params: { statut: 'EN_ATTENTE', page: 0 },
          }),
        ),
      }),
      (results) => {
        this.report.set(results.annual.data);
        this.fleet.set(results.fleet.data ?? []);
        this.pending.set(results.pending.data);
        this.reportError.set(results.annual.error);
        this.fleetError.set(results.fleet.error);
        this.pendingError.set(results.pending.error);
        this.peak = Math.max(1, ...(results.annual.data?.mois.map((m) => m.chiffreAffaires) ?? []));
        const cars = results.fleet.data ?? [];
        this.breakdown = [...new Set(cars.map((c) => c.statut))].map((label) => ({
          label,
          count: cars.filter((c) => c.statut === label).length,
        }));
      },
    );
  }

  private capture<T>(request: Observable<T>): Observable<LoadResult<T>> {
    return request.pipe(
      map((data): LoadResult<T> => ({ data, error: '' })),
      catchError((error: unknown) =>
        of<LoadResult<T>>({
          data: null,
          error:
            error instanceof HttpErrorResponse
              ? error.status === 0
                ? 'Connexion réseau impossible. Vérifiez le proxy et le service API.'
                : `HTTP ${error.status}${error.statusText ? ` · ${error.statusText}` : ''}`
              : error instanceof Error
                ? error.message
                : 'Erreur inconnue.',
        }),
      ),
    );
  }
}
