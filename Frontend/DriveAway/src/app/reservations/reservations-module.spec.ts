import { TestBed } from '@angular/core/testing';
import { FormControl } from '@angular/forms';
import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting, HttpTestingController } from '@angular/common/http/testing';
import { ActivatedRoute, convertToParamMap, provideRouter } from '@angular/router';
import { of } from 'rxjs';
import { UtilisateurApi } from '../utilisateurs/utilisateur-api.service';
import { FieldRule } from './field-rule';
import { ReservationsModule } from './reservations-module';

it('keeps the car, agencies and dates chosen on another page without booking', () => {
  const queryParamMap = convertToParamMap({
    vehiculeId: '42',
    agence: 'Sousse',
    agenceRetour: 'La Marsa',
  });
  TestBed.configureTestingModule({
    providers: [
      provideRouter([]),
      provideHttpClient(),
      provideHttpClientTesting(),
      { provide: ActivatedRoute, useValue: { snapshot: { queryParamMap } } },
      { provide: UtilisateurApi, useValue: { current: () => of({ idUser: 17 }) } },
    ],
  });
  const http = TestBed.inject(HttpTestingController);
  const fixture = TestBed.createComponent(ReservationsModule);
  fixture.componentRef.setInput('today', '2027-01-01');
  fixture.componentRef.setInput('start', '2027-02-01');
  fixture.componentRef.setInput('end', '2027-02-07');
  fixture.detectChanges();
  http.expectOne((r) => r.url === '/api/reservations').flush({ content: [] });
  http.expectOne((r) => r.url === '/api/reservations/attente').flush([]);
  http
    .expectOne('/api/vehicules')
    .flush([
      { idVehicule: 42, marque: 'Renault', modele: 'Clio', statut: 'DISPONIBLE', categorie: null },
    ]);
  http
    .expectOne('/api/factures/vehicules')
    .flush([{ id: 'vehicule-42', modele: 'Renault Clio', prix: 145, image: 'clio' }]);
  http.expectOne('/api/agences').flush([
    { id: 3, nom: 'Sousse', statut: 'ACTIVE' },
    { id: 2, nom: 'La Marsa', statut: 'ACTIVE' },
  ]);
  http.expectOne('/api/reservations/options/catalogue').flush([]);
  expect(fixture.componentInstance.cars()[0].image).toBe('media/fleet/clio.jpg');
  fixture.detectChanges();
  const req = http.expectOne((r) => r.url === '/api/reservations/calendrier-prix');
  expect(req.request.method).toBe('GET');
  expect(req.request.params.get('vehiculeId')).toBe('42');
  expect(req.request.params.get('agenceRetrait')).toBe('3');
  expect(req.request.params.get('agenceRetour')).toBe('2');
  expect(req.request.params.get('duree')).toBe('7');
  http.verify();
});

it('explains a date that is too late or a wrong format', () => {
  const rule = new FieldRule();
  rule.maxDate = '2026-12-29';
  expect(rule.validate(new FormControl('2026-12-29'))).toBeNull();
  expect(rule.validate(new FormControl('2026-12-30'))?.drive).toContain('29 déc. 2026');
  rule.maxDate = '';
  rule.match = '.*[0-9].*';
  rule.matchMessage = 'Au moins un chiffre';
  expect(rule.validate(new FormControl('PV'))?.drive).toBe('Au moins un chiffre');
  expect(rule.validate(new FormControl('PV 12'))).toBeNull();
});
