import { inject } from '@angular/core';
import { adminGuard, Auth } from './auth/auth';
import { Routes, Router, CanActivateFn } from '@angular/router';
import { services } from './services';
const loadComponent = () => import('./drive-page').then((m) => m.DrivePage);

const customerArea: CanActivateFn = (route) => {
  if (inject(Auth).user()?.role !== 'ADMIN') return true;
  const page = route.data['page'];
  return inject(Router).createUrlTree(['/backoffice'], {
    queryParams: {
      ...(page === 'accueil' ? {} : { tab: page }),
      ...(page === 'facturation' && route.queryParams['stripe']
        ? { stripe: route.queryParams['stripe'] }
        : {}),
    },
  });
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
    canActivate: [customerArea],
    loadComponent,
    data: { page: service.path },
    title: service.title + ' | DriveAway',
  })),
  {
    path: 'backoffice',
    canActivate: [adminGuard],
    loadComponent: () => import('./backoffice/backoffice').then((m) => m.Backoffice),
    title: 'Backoffice | DriveAway',
  },
  { path: '**', redirectTo: '' },
];
