import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting, HttpTestingController } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { Overview } from './overview';

it('keeps available dashboard sections visible when other requests fail', () => {
  TestBed.configureTestingModule({
    imports: [Overview],
    providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
  });
  const http = TestBed.inject(HttpTestingController);
  const fixture = TestBed.createComponent(Overview);
  fixture.detectChanges();

  const component = fixture.componentInstance;
  http
    .expectOne(
      (request) =>
        request.url === '/api/reservations/statistiques/chiffre-affaires-mensuel' &&
        request.params.get('annee') === String(component.year),
    )
    .flush({}, { status: 401, statusText: 'Unauthorized' });
  http
    .expectOne(
      (request) =>
        request.url === '/api/reservations' &&
        request.params.get('statut') === 'EN_ATTENTE' &&
        request.params.get('page') === '0',
    )
    .flush({}, { status: 503, statusText: 'Service Unavailable' });
  http.expectOne('/api/vehicules').flush([{ idVehicule: 3, statut: 'DISPONIBLE' }]);
  http.expectOne('/api/categories').flush([]);
  http.expectOne('/api/reservations?page=0&size=100').flush({ content: [], totalElements: 0 });
  http.expectOne('/api/agences/statistiques').flush({
    totalAgences: 12,
    agencesActives: 10,
    totalPointsRetrait: 18,
    pointsRetraitActifs: 17,
    capaciteTotaleParc: 320,
  });
  http.expectOne('/api/factures/stats').flush({ factures: 2, reglees: 1, total: 500, cautions: 200, solde: 250 });
  http.expectOne('/api/maintenance/interventions/dashboard').flush({
    totalInterventions: 4,
    interventionsPlanifiees: 1,
    interventionsEnCours: 1,
    interventionsTerminees: 2,
    vehiculesImmobilises: 1,
    coutTotalGlobal: 420,
  });
  http.expectOne('/api/users').flush([{ idUser: 1, statut: 'ACTIVE', role: 'CLIENT' }]);
  http.expectOne('/api/notifications/stats').flush({ total: 5, nonLues: 2, storageBackend: 'mongodb' });
  fixture.detectChanges();

  const root = fixture.nativeElement as HTMLElement;
  expect(root.querySelector('.metrics')?.textContent).toContain('Parc total1');
  expect(root.querySelectorAll('.ms-circle-card').length).toBe(7);
  expect(root.textContent).toContain('Recettes annuelles indisponibles : HTTP 401');
  expect(root.textContent).toContain('Réservations indisponibles : HTTP 503');
  expect(root.textContent).toContain('DISPONIBLE');
  http.verify();
});
