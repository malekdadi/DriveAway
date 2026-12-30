import { inject } from '@angular/core';
import { adminGuard, Auth } from './auth/auth';
import { Routes, Router, CanActivateFn, RedirectFunction } from '@angular/router';
import { services } from './services';
const loadComponent = () => import('./drive-page').then((m) => m.DrivePage);

const openBilling: RedirectFunction = ({ queryParams }) =>
  inject(Router).createUrlTree(['/facturation'], { queryParams });

const customerArea: CanActivateFn = (route) => {
  if (inject(Auth).user()?.role !== 'ADMIN') return true;
  if (route.data['page'] === 'facturation' && route.queryParams['stripe']) {
    return inject(Router).createUrlTree(['/backoffice'], {
      queryParams: { tab: 'facturation', stripe: route.queryParams['stripe'] },
    });
  }
  return true;
};
export const routes: Routes = [
  {
    path: '',
    canActivate: [customerArea],
    loadComponent,
    data: { page: 'accueil' },
    title: 'DriveAway — Location de voitures',
  },
  ...services.map((service) => ({
    path: service.path,
    canActivate: ['adminOnly' in service && service.adminOnly ? adminGuard : customerArea],
    loadComponent,
    data: { page: service.path },
    title: service.title + ' | DriveAway',
  })),
  // Old bookmarks must reach the same guarded pages as links in the app.
  { path: 'test-facturation.html', pathMatch: 'full', redirectTo: openBilling },
  { path: 'facturation-service/test-facturation.html', pathMatch: 'full', redirectTo: openBilling },
  { path: 'test-metiers', redirectTo: '/maintenance' },
  { path: 'maintenance-service/test-metiers', redirectTo: '/maintenance' },
  {
    path: 'maintenance/vehicle/:id',
    loadComponent: () =>
      import('./maintenance/vehicle-maintenance-history').then((m) => m.VehicleMaintenanceHistory),
    canActivate: [adminGuard],
    title: 'Historique maintenance | DriveAway',
  },
  { path: 'agence-backoffice', redirectTo: '/backoffice?tab=agences' },
  { path: 'agence-service/agence-backoffice', redirectTo: '/backoffice?tab=agences' },
  { path: 'backoffice/vehicules', redirectTo: '/backoffice?tab=vehicules' },
  { path: 'backoffice/categories', redirectTo: '/backoffice?tab=vehicules' },
  { path: 'vehicule-service/backoffice', redirectTo: '/backoffice?tab=vehicules' },
  {
    path: 'backoffice',
    canActivate: [adminGuard],
    loadComponent: () => import('./backoffice/backoffice').then((m) => m.Backoffice),
    title: 'Backoffice | DriveAway',
  },
  { path: '**', redirectTo: '' },
];
