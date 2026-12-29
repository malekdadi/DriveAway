import { Component, inject, signal } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { DatePipe } from '@angular/common';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { timer, exhaustMap, catchError, forkJoin, of } from 'rxjs';

interface Gateway {
  servicesCount: number;
  services: string[];
  totalLogs: number;
  timestamp: number;
}
interface Log {
  timestamp: string;
  method: string;
  path: string;
  targetService: string;
  status: number;
  durationMs: number;
}
@Component({
  selector: 'app-gateway-live',
  imports: [DatePipe],
  templateUrl: './gateway-live.html',
})
export class GatewayLive {
  status = signal<Gateway | null | undefined>(undefined);
  logs = signal<Log[] | null>([]);
  action(method: string) {
    const labels: Record<string, string> = {
      GET: 'Consultation',
      POST: 'Envoi',
      PUT: 'Modification',
      PATCH: 'Mise à jour',
      DELETE: 'Suppression',
    };
    return labels[method] ?? 'Autre';
  }
  service(target: string) {
    const labels: Record<string, string> = {
      vehicule: 'Véhicules',
      agence: 'Agences',
      maintenance: 'Entretien',
      facturation: 'Facturation',
      utilisateur: 'Comptes',
      reservation: 'Réservations',
      notification: 'Notifications',
    };
    return (
      Object.entries(labels).find(([key]) => target?.toLowerCase().includes(key))?.[1] ??
      'Plateforme'
    );
  }
  constructor() {
    const api = inject(HttpClient);
    timer(0, 10000)
      .pipe(
        exhaustMap(() =>
          forkJoin({
            status: api
              .get<Gateway>('/api/gateway/status', { timeout: 8000 })
              .pipe(catchError(() => of(null))),
            logs: api
              .get<Log[]>('/api/gateway/logs', { timeout: 8000 })
              .pipe(catchError(() => of(null))),
          }),
        ),
        takeUntilDestroyed(),
      )
      .subscribe((data) => {
        this.status.set(data.status);
        this.logs.set(data.logs);
      });
  }
}
