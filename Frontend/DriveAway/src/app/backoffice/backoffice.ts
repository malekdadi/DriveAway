import { ActiveNavigation } from '../active-navigation';
import { Overview } from './overview';
import { toSignal } from '@angular/core/rxjs-interop';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { Component, inject, computed } from '@angular/core';
import { Auth } from '../auth/auth';
import { GatewayLive } from './gateway-live';
import { FacturationAdmin } from '../facturation/facturation-admin';
import { AgencesAdmin } from '../agences/agences-admin';
import { MaintenanceComponent } from '../maintenance/maintenance.component';
import { VehiculesAdmin } from '../vehicules/vehicules-admin';
import { UtilisateursAdmin } from '../utilisateurs/utilisateurs-admin';
import { ReservationsAdmin } from '../reservations/reservations-admin';

@Component({
  imports: [
    ActiveNavigation,
    RouterLink,
    Overview,
    GatewayLive,
    FacturationAdmin,
    AgencesAdmin,
    MaintenanceComponent,
    VehiculesAdmin,
    UtilisateursAdmin,
    ReservationsAdmin,
  ],
  templateUrl: './backoffice.html',
})
export class Backoffice {
  auth = inject(Auth);
  tabs = [
    ['calendar_month', 'Tableau de bord'],
    ['monitor_heart', 'État des services'],
    ['directions_car', 'Véhicules & catégories'],
    ['location_on', 'Agences & points'],
    ['badge', 'Utilisateurs & KYC'],
    ['calendar_month', 'Réservations & contrats'],
    ['receipt_long', 'Facturation & paiements'],
    ['build', 'Maintenance & immobilisations'],
  ];
  readonly paths = [
    'dashboard',
    'services',
    'vehicules',
    'agences',
    'utilisateurs',
    'reservations',
    'facturation',
    'maintenance',
  ];
  private readonly params = toSignal(inject(ActivatedRoute).queryParamMap);
  readonly active = computed(() => {
    const tab = this.params()?.get('tab') ?? '';
    // Preserve existing bookmarks while keeping new links in French.
    return Math.max(0, this.paths.indexOf(tab === 'gateway' ? 'services' : tab));
  });
}
