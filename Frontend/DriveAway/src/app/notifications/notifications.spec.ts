import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { signal } from '@angular/core';
import { Auth } from '../auth/auth';
import { Notifications } from './notifications';

describe('Notifications UI', () => {
  it('loads user-specific and broadcast vehicle notifications, filters them, and marks all read', () => {
    const userSig = signal({
      id: 'u-1',
      name: 'Mahmoud',
      initials: 'MA',
      role: 'CLIENT' as const,
      email: 'mahmoud@driveaway.tn',
    });

    TestBed.configureTestingModule({
      imports: [Notifications],
      providers: [
        provideRouter([]),
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: Auth, useValue: { user: userSig, admin: signal(false), sessionCountdown: signal('12:00') } },
      ],
    });

    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(Notifications);
    fixture.detectChanges();

    const req = http.expectOne(
      (r) =>
        r.url === '/api/notifications' &&
        r.params.get('destinataire') === 'mahmoud@driveaway.tn' &&
        r.params.get('role') === 'CLIENT' &&
        r.params.get('includeBroadcast') === 'true',
    );
    req.flush([
      {
        id: 'n1',
        titre: 'Nouveau véhicule ajouté : Mercedes-Benz Classe E',
        message: 'Si ce modèle vous intéresse, réservez-le dès maintenant !',
        statut: 'NON_LUE',
        type: 'VEHICULE',
        destinataire: 'ALL_CLIENTS',
        broadcast: true,
        sourceService: 'vehicule-service',
        actionUrl: '/vehicules',
        actionLabel: 'Découvrir ce véhicule',
        priorite: 'HAUTE',
        details: { vehicule: 'Mercedes-Benz Classe E', categorie: 'Berline Premium' },
      },
      {
        id: 'n2',
        titre: 'Paiement confirmé',
        message: 'Facture #1 payée',
        statut: 'LUE',
        type: 'PAIEMENT',
        destinataire: 'mahmoud@driveaway.tn',
        sourceService: 'facturation-service',
      },
    ]);

    fixture.detectChanges();
    const comp = fixture.componentInstance;
    expect(comp.count()).toBe(1);
    expect(comp.items().length).toBe(2);

    comp.setFilter('VEHICULE');
    expect(comp.filteredItems().length).toBe(1);
    expect(comp.filteredItems()[0].titre).toContain('Mercedes-Benz');

    comp.setFilter('ACTIVITY');
    expect(comp.filteredItems().length).toBe(1);
    expect(comp.filteredItems()[0].type).toBe('PAIEMENT');

    comp.markAllRead();
    const markAllReq = http.expectOne(
      (r) =>
        r.url === '/api/notifications/tout-lire' &&
        r.params.get('destinataire') === 'mahmoud@driveaway.tn',
    );
    expect(markAllReq.request.method).toBe('PATCH');
    markAllReq.flush({ updated: 1 });

    expect(comp.count()).toBe(0);

    comp.clearAll();
    const clearReq = http.expectOne(
      (r) =>
        r.url === '/api/notifications/tout-effacer' &&
        r.params.get('destinataire') === 'mahmoud@driveaway.tn',
    );
    expect(clearReq.request.method).toBe('DELETE');
    clearReq.flush({ cleared: 2 });
    expect(comp.items().length).toBe(0);
    http.verify();
  });
});
