import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting, HttpTestingController } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { MaintenanceAdmin } from './maintenance-admin';

it('refreshes the intervention list and dashboard after creating an intervention', () => {
  TestBed.configureTestingModule({
    imports: [MaintenanceAdmin],
    providers: [provideHttpClient(), provideHttpClientTesting()],
  });
  const http = TestBed.inject(HttpTestingController);
  const fixture = TestBed.createComponent(MaintenanceAdmin);
  fixture.detectChanges();

  http.expectOne('/api/maintenance/interventions/dashboard').flush({
    totalInterventions: 0,
    interventionsPlanifiees: 0,
    interventionsEnCours: 0,
    interventionsTerminees: 0,
    vehiculesImmobilises: 0,
    coutTotalGlobal: 0,
  });
  http.expectOne('/api/maintenance/interventions').flush([]);
  http.expectOne('/api/maintenance/immobilisations').flush([]);
  http.expectOne('/api/maintenance/interventions/garages-proches').flush([]);
  http.expectOne('/api/maintenance/plans').flush([]);
  http.expectOne('/api/maintenance/alerts').flush([]);

  const component = fixture.componentInstance;
  component.draft = {
    vehiculeId: 2,
    type: 'PREVENTIVE',
    statut: 'TERMINEE',
    dateIntervention: '2026-12-29T10:00',
    kilometrage: 8000,
    coutTotal: 125,
    garageNom: 'Garage de démonstration',
    pieces: [],
  };
  component.save();

  const saved = {
    id: 8,
    ...component.draft,
  };
  http.expectOne({ method: 'POST', url: '/api/maintenance/interventions' }).flush(saved);

  http.expectOne('/api/maintenance/interventions/dashboard').flush({
    totalInterventions: 1,
    interventionsPlanifiees: 0,
    interventionsEnCours: 0,
    interventionsTerminees: 1,
    vehiculesImmobilises: 0,
    coutTotalGlobal: 125,
  });
  http.expectOne('/api/maintenance/interventions').flush([saved]);
  http.expectOne('/api/maintenance/immobilisations').flush([]);
  http.expectOne('/api/maintenance/interventions/garages-proches').flush([]);
  http.expectOne('/api/maintenance/plans').flush([]);
  http.expectOne('/api/maintenance/alerts').flush([]);

  expect(component.interventions()).toEqual([saved]);
  expect(component.dashboard()?.totalInterventions).toBe(1);
  expect(component.dashboard()?.interventionsTerminees).toBe(1);
  expect(component.dashboard()?.coutTotalGlobal).toBe(125);

  component.reportFormat.set('csv');
  component.openReports();
  fixture.detectChanges();
  expect(fixture.nativeElement.querySelector('.report-download')?.getAttribute('href')).toBe(
    '/api/maintenance/interventions/8/repair-order.csv',
  );
  const reportLink = fixture.nativeElement.querySelector('.report-download') as HTMLAnchorElement;
  expect(reportLink.getAttribute('download')).toBe('ordre-reparation-8.csv');
  http.verify();
});
