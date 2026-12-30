import { Component, inject, OnInit } from '@angular/core';
import { DatePipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { Auth } from '../auth/auth';
import { ClientMaintenanceRequest, MaintenanceService } from './maintenance.service';

@Component({
  selector: 'app-maintenance-client',
  standalone: true,
  imports: [DatePipe, FormsModule, RouterLink],
  templateUrl: './maintenance-client.html',
  styleUrl: './maintenance-client.css',
})
export class MaintenanceClientComponent implements OnInit {
  protected readonly auth = inject(Auth);
  private readonly maintenance = inject(MaintenanceService);
  protected readonly services = [
    { icon: 'build', title: 'Entretien périodique', text: 'Vidange, filtres et contrôles recommandés.' },
    { icon: 'tire_repair', title: 'Freins & pneumatiques', text: 'Inspection et remplacement des pièces d’usure.' },
    { icon: 'support_agent', title: 'Diagnostic & assistance', text: 'Signalez un bruit, un voyant ou une panne.' },
  ];
  protected readonly agencies = [
    'Tunis-Carthage',
    'La Marsa',
    'Sousse',
    'Ariana',
    'Bizerte',
    'Nabeul',
    'Monastir',
    'Sfax',
    'Kairouan',
    'Gabès',
  ];
  protected request = {
    vehicle: '',
    service: 'Entretien périodique',
    agency: 'Tunis-Carthage',
    preferredDate: '',
    details: '',
  };
  protected requests: ClientMaintenanceRequest[] = [];
  protected notice = '';
  protected requestFormOpen = false;
  protected submitting = false;

  ngOnInit(): void {
    const clientId = this.auth.user()?.id;
    if (!clientId || this.auth.user()?.role !== 'CLIENT') return;

    this.maintenance.listerDemandesClient().subscribe({
      next: (requests) => {
        this.requests = requests;
      },
      error: () => {
        this.notice = 'Impossible de charger vos demandes. Réessayez plus tard.';
      },
    });
  }

  protected selectService(service: string): void {
    this.request = { ...this.request, service };
  }

  protected toggleRequestForm(): void {
    this.requestFormOpen = !this.requestFormOpen;
    if (this.requestFormOpen && typeof document !== 'undefined') {
      document.getElementById('cm-request')?.scrollIntoView?.({ behavior: 'smooth', block: 'start' });
    }
  }

  protected submitRequest(): void {
    if (this.auth.user()?.role !== 'CLIENT') {
      this.auth.login();
      return;
    }

    const clientId = this.auth.user()?.id;
    if (!clientId) {
      this.notice = 'Votre session client est invalide. Reconnectez-vous avant de réessayer.';
      return;
    }

    this.submitting = true;
    this.maintenance.creerDemandeClient({
      vehicle: this.request.vehicle.trim(),
      service: this.request.service,
      agency: this.request.agency,
      preferredDate: this.request.preferredDate,
      details: this.request.details.trim(),
    }).subscribe({
      next: (savedRequest) => {
        this.requests = [savedRequest, ...this.requests];
        this.notice = 'Votre demande a été enregistrée.';
        this.request = {
          vehicle: '',
          service: 'Entretien périodique',
          agency: 'Tunis-Carthage',
          preferredDate: '',
          details: '',
        };
        this.submitting = false;
      },
      error: () => {
        this.notice = 'L’enregistrement a échoué ou a expiré. Vérifiez la connexion puis réessayez.';
        this.submitting = false;
      },
    });
  }
}
