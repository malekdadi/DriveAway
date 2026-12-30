import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting, HttpTestingController } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';
import { of } from 'rxjs';
import { UtilisateurApi } from '../utilisateurs/utilisateur-api.service';
import { ReservationsModule } from './reservations-module';

it('compares date windows for a profiled customer without posting a reservation', () => {
  TestBed.configureTestingModule({
    providers: [
      provideRouter([]),
      provideHttpClient(),
      provideHttpClientTesting(),
      { provide: UtilisateurApi, useValue: { current: () => of({ idUser: 17 }) } },
    ],
  });
  const http = TestBed.inject(HttpTestingController);
  const fixture = TestBed.createComponent(ReservationsModule);
  fixture.componentRef.setInput('today', '2027-01-01');
  fixture.componentRef.setInput('start', '2027-02-01');
  fixture.componentRef.setInput('end', '2027-02-07');
  fixture.componentRef.setInput('model', 'Renault Clio');
  fixture.componentRef.setInput('agency', 'Sousse');
  fixture.detectChanges();
  http.expectOne('/api/reservations/client/17/en-cours').flush([]);
  http.expectOne('/api/vehicules/disponibles').flush([{ idVehicule: 42 }]);
  http
    .expectOne('/api/factures/vehicules')
    .flush([{ id: 'vehicule-42', modele: 'Renault Clio', prix: 145 }]);
  http.expectOne('/api/agences').flush([{ id: 3, nom: 'Sousse', statut: 'ACTIVE' }]);
  const booking = fixture.componentInstance;
  expect(booking.estimate).toBe(964.25);
  booking.compare();
  const req = http.expectOne((r) => r.url === '/api/reservations/calendrier-prix');
  expect(req.request.method).toBe('GET');
  expect(req.request.params.get('vehiculeId')).toBe('42');
  expect(req.request.params.get('agenceRetrait')).toBe('3');
  expect(req.request.params.get('finFenetre')).toBe('2027-02-13');
  expect(req.request.params.get('duree')).toBe('7');
  req.flush({
    offres: [
      { dateDebut: '2027-02-01', dateFin: '2027-02-07', disponible: false },
      { dateDebut: '2027-02-02', dateFin: '2027-02-08', disponible: true, montantTotal: 964.25 },
    ],
  });
  fixture.detectChanges();
  const buttons = fixture.nativeElement.querySelectorAll('.offer-days button');
  expect(buttons[0].disabled).toBe(true);
  buttons[1].click();
  expect(booking.from).toBe('2027-02-02');
  expect(booking.until).toBe('2027-02-08');
  booking.dropoff = 2;
  expect(booking.offers).toEqual([]);
  http.verify();
});

it('keeps the demo signature code visible in the contract panel', () => {
  TestBed.configureTestingModule({
    providers: [
      provideRouter([]),
      provideHttpClient(),
      provideHttpClientTesting(),
      { provide: UtilisateurApi, useValue: { current: () => of({ idUser: 17 }) } },
    ],
  });
  const http = TestBed.inject(HttpTestingController);
  const fixture = TestBed.createComponent(ReservationsModule);
  fixture.detectChanges();
  http.expectOne('/api/reservations/client/17/en-cours').flush([]);
  http.expectOne('/api/vehicules/disponibles').flush([]);
  http.expectOne('/api/factures/vehicules').flush([]);
  http.expectOne('/api/agences').flush([]);

  const component = fixture.componentInstance;
  const contract = {
    idContrat: 31,
    numeroContrat: 'C-31',
    reservationId: 17,
    signe: false,
    statut: 'EN_ATTENTE',
  };
  component.contract.set(contract);
  component.otp(contract);
  http.expectOne('/api/reservations/contrats/31/signature/code').flush({
    message: 'Code généré.',
    codeDemo: '123456',
  });
  fixture.detectChanges();

  expect(fixture.nativeElement.querySelector('.demo-code')?.textContent).toContain('123456');
  http.verify();
});
