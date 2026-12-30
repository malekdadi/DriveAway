import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { Auth } from '../auth/auth';
import { MaintenanceService } from './maintenance.service';
import { MaintenanceClientComponent } from './maintenance-client';

it('lets a client choose a service and reflects the selection in the request form', () => {
  TestBed.configureTestingModule({
    imports: [MaintenanceClientComponent],
    providers: [
      provideRouter([]),
      provideHttpClient(),
      provideHttpClientTesting(),
      { provide: Auth, useValue: { user: () => ({ role: 'CLIENT' }), login: vi.fn(), openSignup: vi.fn() } },
    ],
  });

  const fixture = TestBed.createComponent(MaintenanceClientComponent);
  fixture.detectChanges();
  const root = fixture.nativeElement as HTMLElement;

  expect(root.querySelector('.cm-form')).toBeNull();
  const serviceButton = Array.from(root.querySelectorAll<HTMLButtonElement>('.cm-card')).find(
    (button) => button.textContent?.includes('Freins & pneumatiques'),
  )!;
  serviceButton.click();
  root.querySelector<HTMLButtonElement>('.cm-intro .cm-button')!.click();
  fixture.detectChanges();

  expect(serviceButton.getAttribute('aria-pressed')).toBe('true');
  expect(root.querySelector('.cm-form')).not.toBeNull();
  expect(root.querySelector('.cm-selected-service')?.textContent).toContain('Freins & pneumatiques');
  expect(root.textContent).toContain('Mes demandes');
});

it('asks unauthenticated visitors to sign in before requesting maintenance', () => {
  const login = vi.fn();
  TestBed.configureTestingModule({
    imports: [MaintenanceClientComponent],
    providers: [
      provideRouter([]),
      provideHttpClient(),
      provideHttpClientTesting(),
      { provide: Auth, useValue: { user: () => null, login, openSignup: vi.fn() } },
    ],
  });

  const fixture = TestBed.createComponent(MaintenanceClientComponent);
  fixture.detectChanges();
  const root = fixture.nativeElement as HTMLElement;

  expect(root.querySelector('.cm-form')).toBeNull();
  root.querySelector<HTMLButtonElement>('.cm-intro .cm-button')!.click();
  fixture.detectChanges();
  root.querySelector<HTMLButtonElement>('.cm-signin .cm-button')!.click();
  expect(login).toHaveBeenCalledOnce();
});

it('offers additional Tunisian agencies in the client maintenance form', () => {
  TestBed.configureTestingModule({
    imports: [MaintenanceClientComponent],
    providers: [
      provideRouter([]),
      provideHttpClient(),
      provideHttpClientTesting(),
      { provide: Auth, useValue: { user: () => ({ role: 'CLIENT' }), login: vi.fn(), openSignup: vi.fn() } },
    ],
  });

  const fixture = TestBed.createComponent(MaintenanceClientComponent);
  fixture.detectChanges();
  const root = fixture.nativeElement as HTMLElement;
  root.querySelector<HTMLButtonElement>('.cm-intro .cm-button')!.click();
  fixture.detectChanges();

  const agencyOptions = Array.from(root.querySelectorAll<HTMLOptionElement>('select[name="agency"] option'));
  expect(agencyOptions.map((option) => option.value)).toEqual([
    'Tunis-Carthage',
    'La Marsa',
    'Sousse',
    'Ariana',
    'Bizerte',
    'Nabeul',
    'Monastir',
    'Sfax',
    'Kairouan',
    'Gabès',
  ]);
});
