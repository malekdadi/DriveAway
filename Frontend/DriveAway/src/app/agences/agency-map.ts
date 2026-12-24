import { Component, input, signal, computed, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { catchError, of, exhaustMap, timer } from 'rxjs';
import { AgenceResponse } from './agence.models';
import { Workspace } from '../workspace';
import { Feedback } from '../feedback';
interface Position {
  latitude: number;
  longitude: number;
}
interface Tracked extends Position {
  idVehicule: number;
  trajet: string;
  routingMode: string;
  trail: number[][];
  marque: string;
  modele: string;
}
interface Fleet {
  modeDegrade: boolean;
  vehiculesDisponibles: { idVehicule: number; marque: string; modele: string }[];
}

@Component({
  selector: 'app-available-fleet',
  imports: [Feedback],
  template: ` <button class="mini" [disabled]="busy()" (click)="load()">Véhicules disponibles</button>
    <app-feedback [state]="this" />
    @if (fleet(); as f) {
      @if (f.modeDegrade) {
        <p>Données de secours</p>
      }
      @for (car of f.vehiculesDisponibles; track car.idVehicule) {
        <p>{{ car.marque }} {{ car.modele }}</p>
      } @empty {
        <p>Aucun véhicule disponible.</p>
      }
    }`,
})
export class AvailableFleet extends Workspace {
  id = input.required<number>();
  fleet = signal<Fleet | null>(null);
  load() {
    this.run(this.http.get<Fleet>('/api/agences/' + this.id() + '/vehicules-disponibles'), (f) =>
      this.fleet.set(f),
    );
  }
}

@Component({
  selector: 'app-agency-map',
  templateUrl: './agency-map.html',
  styles: [
    `
      :host {
        display: block;
        margin-bottom: 20px;
      }
      svg {
        width: 100%;
        max-height: 370px;
        background: var(--blue-tint);
        border-radius: 12px;
      }
      text {
        font: 700 13px Manrope;
        fill: var(--ink);
      }
      .way {
        stroke: #ce0023;
        fill: none;
        stroke-width: 3;
      }
    `,
  ],
})
export class AgencyMap {
  agencies = input.required<AgenceResponse[]>();
  live = signal(false);
  cars = signal<Tracked[]>([]);
  selected = signal<number | null>(null);
  focus = computed(() => this.cars().find((v) => v.idVehicule === this.selected()));
  points = computed(() =>
    this.agencies().filter(
      (a): a is AgenceResponse & Position => a.latitude != null && a.longitude != null,
    ),
  );
  // Local equirectangular projection. GPS trails from the service are [latitude, longitude].
  project = computed(() => {
    const v = this.focus();
    const points: Position[] = v
      ? [v, ...v.trail.map(([latitude, longitude]) => ({ latitude, longitude }))]
      : [...this.points(), ...this.cars()];
    const xs = points.map((p) => p.longitude),
      ys = points.map((p) => p.latitude);
    const west = Math.min(...xs),
      north = Math.max(...ys);
    const scale = Math.min(
      470 / Math.max(0.001, (Math.max(...xs) - west) * 0.82),
      270 / Math.max(0.001, north - Math.min(...ys)),
    );
    return (lat: number, lon: number) => [
      65 + (lon - west) * scale * 0.82,
      34 + (north - lat) * scale,
    ];
  });
  trail(car: Tracked) {
    return car.trail.map(([lat, lon]) => this.project()(lat, lon).join(',')).join(' ');
  }
  constructor() {
    const http = inject(HttpClient);
    timer(100, 10000)
      .pipe(
        exhaustMap(() =>
          http
            .get<{ vehicules: Tracked[]; modeDegrade: boolean }>('/api/agences/carte/tracking', {
              timeout: 8000,
            })
            .pipe(catchError(() => of(null))),
        ),
        takeUntilDestroyed(),
      )
      .subscribe((data) => {
        this.live.set(!!data && !data.modeDegrade);
        this.cars.set(data?.vehicules ?? []);
      });
  }
}
