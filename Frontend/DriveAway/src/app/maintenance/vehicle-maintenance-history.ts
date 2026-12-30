import { CommonModule } from '@angular/common';
import { HttpClient } from '@angular/common/http';
import { Component, inject, signal } from '@angular/core';
import { ActivatedRoute } from '@angular/router';

@Component({
  standalone: true,
  imports: [CommonModule],
  template: `
    <section class="shell section">
      <article class="surface stack">
        <p class="eyebrow"><span></span> CARNET DE SANTÉ NUMÉRIQUE</p>
        <h1>Véhicule #{{ vehicleId() }}</h1>
        @if (data(); as h) {
          <div class="metrics">
            <div>Score santé<strong>{{ h.score }}/100</strong></div>
            <div>État<strong>{{ h.status }}</strong></div>
            <div>TCO<strong>{{ h.tco }} DT</strong></div>
            <div>Alertes<strong>{{ h.alerts?.length || 0 }}</strong></div>
          </div>
          <h2>Dernière intervention</h2>
          <p>{{ h.lastIntervention?.type || 'Aucune' }} · {{ h.lastIntervention?.dateIntervention || '—' }}</p>
          <h2>Historique</h2>
          @for (i of h.interventions; track i.id) {
            <p>{{ i.dateIntervention }} · {{ i.type }} · {{ i.statut }} · {{ i.coutTotal || 0 }} DT</p>
          }
          <h2>Immobilisations</h2>
          @for (im of h.immobilisations; track im.id) {
            <p>{{ im.dateDebut }} · {{ im.statut }} · {{ im.motif }}</p>
          }
          <h2>Alertes</h2>
          @for (a of h.alerts; track a.id) {
            <p>{{ a.priorite }} · {{ a.message }}</p>
          }
        } @else if (error()) {
          <p class="feedback" role="alert">{{ error() }}</p>
        } @else {
          <p>Chargement du carnet de santé…</p>
        }
      </article>
    </section>
  `,
})
export class VehicleMaintenanceHistory {
  private readonly route = inject(ActivatedRoute);
  private readonly http = inject(HttpClient);
  readonly vehicleId = signal(0);
  readonly data = signal<any>(null);
  readonly error = signal('');

  constructor() {
    const id = Number(this.route.snapshot.paramMap.get('id'));
    this.vehicleId.set(id);
    this.http.get<any>('/api/maintenance/vehicles/' + id + '/health-history').subscribe({
      next: (v) => this.data.set(v),
      error: () => this.error.set('Historique indisponible. Vérifiez le service maintenance.'),
    });
  }
}
