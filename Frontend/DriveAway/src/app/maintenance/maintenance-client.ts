import { DatePipe } from '@angular/common';
import { HttpClient } from '@angular/common/http';
import { Component, computed, inject, OnInit, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { catchError, finalize, of } from 'rxjs';
import { AgenceResponse, PointRetraitResponse } from '../agences/agence.models';
import { Auth } from '../auth/auth';
import { DriveForms } from '../validation';
import { Car } from '../vehicules/vehicule.models';
import { ClientMaintenanceRequest, MaintenanceService } from './maintenance.service';

@Component({
  selector: 'app-maintenance-client',
  standalone: true,
  imports: [DatePipe, FormsModule, RouterLink, DriveForms],
  templateUrl: './maintenance-client.html',
  styleUrl: './maintenance-client.css',
})
export class MaintenanceClientComponent implements OnInit {
  protected readonly auth = inject(Auth);
  private readonly maintenance = inject(MaintenanceService);
  private readonly http = inject(HttpClient);
  protected readonly services = [
    { icon: 'build', title: 'Entretien périodique', text: 'Vidange, filtres et contrôles recommandés.' },
    { icon: 'tire_repair', title: 'Freins & pneumatiques', text: 'Inspection et remplacement des pièces d’usure.' },
    { icon: 'support_agent', title: 'Diagnostic & assistance', text: 'Signalez un bruit, un voyant ou une panne.' },
  ];

  protected readonly agences = signal<AgenceResponse[]>([]);
  protected readonly vehicles = signal<Car[]>([]);
  protected readonly loadingCascade = signal(false);

  protected readonly selectedAgenceId = signal<number | null>(null);
  protected readonly selectedPointId = signal<number | null>(null);
  protected readonly selectedVehiculeId = signal<number | null>(null);
  protected readonly selectedService = signal('Entretien périodique');
  protected preferredDate = '';
  protected details = '';

  protected readonly minDateTime = new Date(Date.now() - new Date().getTimezoneOffset() * 60000)
    .toISOString()
    .slice(0, 16);

  protected readonly selectedAgence = computed(
    () => this.agences().find((a) => a.id === this.selectedAgenceId()) ?? null,
  );

  protected readonly pointsForAgence = computed<PointRetraitResponse[]>(() => {
    const ag = this.selectedAgence();
    if (!ag) return [];
    return (ag.pointsRetrait ?? []).filter((p) => p.actif);
  });

  protected readonly vehiclesForPoint = computed<Car[]>(() => {
    const agId = this.selectedAgenceId();
    const ptId = this.selectedPointId();
    const all = this.vehicles();
    if (!agId) return all;
    const atAgency = all.filter((v) => v.idAgence == null || v.idAgence === agId);
    if (!ptId) return atAgency;
    const atPoint = atAgency.filter((v) => v.idPointRetrait === ptId);
    return atPoint.length > 0 ? atPoint : atAgency;
  });

  protected readonly requests = signal<ClientMaintenanceRequest[]>([]);
  protected readonly notice = signal('');
  protected readonly noticeError = signal(false);
  protected readonly requestFormOpen = signal(false);
  protected readonly submitting = signal(false);

  ngOnInit(): void {
    this.loadCascadeData();
    const clientId = this.auth.user()?.id;
    if (!clientId || this.auth.user()?.role !== 'CLIENT') return;

    this.maintenance.listerDemandesClient().subscribe({
      next: (list) => this.requests.set(list),
      error: () => {
        this.noticeError.set(true);
        this.notice.set('Impossible de charger vos demandes. Réessayez plus tard.');
      },
    });
  }

  private loadCascadeData(): void {
    this.loadingCascade.set(true);
    this.http
      .get<AgenceResponse[]>('/api/agences', { params: { statut: 'ACTIVE' } })
      .pipe(catchError(() => of([] as AgenceResponse[])))
      .subscribe((list) => {
        this.agences.set(list);
        if (list.length > 0) {
          this.onAgenceChange(list[0].id);
        }
        this.loadingCascade.set(false);
      });

    this.http
      .get<Car[]>('/api/vehicules')
      .pipe(catchError(() => of([] as Car[])))
      .subscribe((cars) => {
        this.vehicles.set(cars);
        this.syncDefaultVehicle();
      });
  }

  protected onAgenceChange(agenceId: number | null): void {
    const id = agenceId != null ? Number(agenceId) : null;
    this.selectedAgenceId.set(id);
    const pts = this.pointsForAgence();
    this.selectedPointId.set(pts[0]?.id ?? null);
    this.syncDefaultVehicle();
  }

  protected onPointChange(pointId: number | null): void {
    this.selectedPointId.set(pointId != null ? Number(pointId) : null);
    this.syncDefaultVehicle();
  }

  private syncDefaultVehicle(): void {
    const matching = this.vehiclesForPoint();
    const current = this.selectedVehiculeId();
    if (!matching.some((v) => v.idVehicule === current)) {
      this.selectedVehiculeId.set(matching[0]?.idVehicule ?? null);
    }
  }

  protected selectService(service: string): void {
    this.selectedService.set(service);
  }

  protected toggleRequestForm(): void {
    const next = !this.requestFormOpen();
    this.requestFormOpen.set(next);
    if (next && typeof document !== 'undefined') {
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
      this.noticeError.set(true);
      this.notice.set('Votre session client est invalide. Reconnectez-vous avant de réessayer.');
      return;
    }

    const ag = this.selectedAgence();
    const pt = this.pointsForAgence().find((p) => p.id === this.selectedPointId()) ?? null;
    const car = this.vehiclesForPoint().find((v) => v.idVehicule === Number(this.selectedVehiculeId())) ?? null;

    if (!ag || !car) {
      this.noticeError.set(true);
      this.notice.set('Sélectionnez une agence active, un point de retrait et un véhicule.');
      return;
    }

    this.submitting.set(true);
    this.notice.set('');
    this.noticeError.set(false);

    this.maintenance
      .creerDemandeClient({
        vehicle: `${car.marque} ${car.modele} · ${car.immatriculation}`,
        service: this.selectedService(),
        agency: ag.nom,
        preferredDate: this.preferredDate,
        details: this.details.trim(),
        agenceId: ag.id,
        pointRetraitId: pt?.id ?? null,
        pointRetrait: pt?.nom ?? null,
        vehiculeId: car.idVehicule,
      })
      .pipe(finalize(() => this.submitting.set(false)))
      .subscribe({
        next: (savedRequest) => {
          this.requests.update((prev) => [savedRequest, ...prev]);
          this.noticeError.set(false);
          this.notice.set('Votre demande a été enregistrée.');
          this.preferredDate = '';
          this.details = '';
        },
        error: (err) => {
          this.noticeError.set(true);
          this.notice.set(
            err?.error?.message ||
              'L’enregistrement a échoué. Vérifiez les champs saisis puis réessayez.',
          );
        },
      });
  }
}
