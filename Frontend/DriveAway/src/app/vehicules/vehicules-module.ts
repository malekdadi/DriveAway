import { Component, inject, signal } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { RouterLink } from '@angular/router';
import { Car, photo } from './vehicule.models';

@Component({
  selector: 'app-vehicules-module',
  imports: [RouterLink],
  template: `
    @if (loading()) {
      <div class="skeleton">Recherche des véhicules disponibles…</div>
    }
    @if (cars().length) {
      <section class="stack">
        <h2>Disponibles en agence</h2>
        <div class="fleet-grid">
          @for (car of cars(); track car.idVehicule) {
            <article class="car">
              @if (photo(car)) {
                <div class="car-photo">
                  <img [src]="photo(car)" [alt]="car.modele" loading="lazy" />
                </div>
              }
              <div class="car-body stack">
                <div class="line">
                  <span class="badge good">Disponible</span><code>{{ car.immatriculation }}</code>
                </div>
                <h3>{{ car.marque }} {{ car.modele }}</h3>
                <div class="line">
                  {{ car.categorie.nom }} · {{ car.annee
                  }}<a
                    class="outline"
                    routerLink="/reservations"
                    [queryParams]="{ vehiculeId: car.idVehicule }"
                    >Réserver ↗</a
                  >
                </div>
              </div>
            </article>
          }
        </div>
      </section>
    } @else if (!loading()) {
      <p role="status">{{ message() }}</p>
    }
  `,
  styles: [':host{display:block;margin-bottom:32px}'],
})
export class VehiculesModule {
  cars = signal<Car[]>([]);
  photo = photo;
  loading = signal(false);
  message = signal('Aucun véhicule disponible en agence.');
  constructor() {
    const http = inject(HttpClient, { optional: true });
    if (http) {
      this.loading.set(true);
      http.get<Car[]>('/api/vehicules/disponibles').subscribe({
        next: (rows) => {
          this.loading.set(false);
          this.cars.set(rows);
        },
        error: () => {
          this.loading.set(false);
          this.message.set(
            'Disponibilités en direct indisponibles. Consultez la sélection ci-dessous.',
          );
        },
      });
    }
  }
}
