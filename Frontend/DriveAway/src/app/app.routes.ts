import { adminGuard } from './auth/auth';
import { Routes } from '@angular/router';
import { services } from './services';
const loadComponent = () => import('./drive-page').then((m) => m.DrivePage);

export const routes: Routes = [
  { path: '', loadComponent, data: { page: 'accueil' }, title: 'DriveAway — Location de voitures' },
  ...services.map((service) => ({
    path: service.path,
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
