import { toSignal } from '@angular/core/rxjs-interop';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { Component, inject, computed } from '@angular/core';
import { Auth } from '../auth/auth';
import { GatewayLive } from './gateway-live';
import { FacturationAdmin } from '../facturation/facturation-admin';
import { AgencesAdmin } from '../agences/agences-admin';
import { MaintenanceAdmin } from '../maintenance/maintenance-admin';
import { VehiculesAdmin } from '../vehicules/vehicules-admin';
import { UtilisateursAdmin } from '../utilisateurs/utilisateurs-admin';
import { ReservationsAdmin } from '../reservations/reservations-admin';

@Component({
  imports: [
    RouterLink,
    GatewayLive,
    FacturationAdmin,
    AgencesAdmin,
    MaintenanceAdmin,
    VehiculesAdmin,
    UtilisateursAdmin,
    ReservationsAdmin,
  ],
  templateUrl: './backoffice.html',
})
export class Backoffice {
  auth = inject(Auth);
  tabs = [
    ['monitor_heart', 'Gateway & Eureka Live'],
    ['directions_car', 'Véhicules & catégories'],
    ['location_on', 'Agences & points'],
    ['badge', 'Utilisateurs & KYC'],
    ['calendar_month', 'Réservations & contrats'],
    ['receipt_long', 'Facturation & paiements'],
    ['build', 'Maintenance & immobilisations'],
  ];
  readonly paths = [
    'gateway',
    'vehicules',
    'agences',
    'utilisateurs',
    'reservations',
    'facturation',
    'maintenance',
  ];
  private readonly params = toSignal(inject(ActivatedRoute).queryParamMap);
  readonly active = computed(() =>
    Math.max(0, this.paths.indexOf(this.params()?.get('tab') ?? '')),
  );
}
