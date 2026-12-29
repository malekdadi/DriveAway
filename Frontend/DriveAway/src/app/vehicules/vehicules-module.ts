import { Component, input } from '@angular/core';

import { RouterLink } from '@angular/router';
import { Car, photo, modelKey } from './vehicule.models';

@Component({
  selector: 'app-vehicules-module',
  imports: [RouterLink],
  template: `
    <details class="surface">
      <summary>Parc disponible · {{ cars().length }} véhicules par immatriculation</summary>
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
                    [queryParams]="{
                      vehiculeId: car.idVehicule,
                      voiture: key(car),
                      agence: agency(),
                      agenceRetour: this.returnAgency(),
                      depart: start(),
                      retour: end(),
                    }"
                    >Réserver ↗</a
                  >
                </div>
              </div>
            </article>
          }
        </div>
      </section>
    </details>
  `,
  styles: [':host{display:block;margin-bottom:32px}'],
})
export class VehiculesModule {
  cars = input.required<Car[]>();
  start = input('');
  end = input('');
  agency = input('');
  returnAgency = input('');
  photo = photo;
  key = modelKey;
}
