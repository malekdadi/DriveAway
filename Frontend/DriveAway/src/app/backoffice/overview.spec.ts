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
  fixture.detectChanges();

  const root = fixture.nativeElement as HTMLElement;
  expect(root.querySelector('.metrics')?.textContent).toContain('Parc total1');
  expect(root.textContent).toContain('Recettes annuelles indisponibles : HTTP 401');
  expect(root.textContent).toContain('Réservations indisponibles : HTTP 503');
  expect(root.textContent).toContain('DISPONIBLE');
  http.verify();
});
