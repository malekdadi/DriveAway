import { provideHttpClient, HttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { signal } from '@angular/core';
import { routes } from '../app.routes';
import { Auth, bearer, identity } from './auth';

describe('Keycloak and the backoffice', () => {
  const admin = signal(false);
  beforeEach(() => {
    admin.set(false);
    TestBed.configureTestingModule({
      providers: [
        provideRouter(routes),
        provideHttpClient(withInterceptors([bearer])),
        provideHttpClientTesting(),
        {
          provide: Auth,
          useValue: {
            user: () => ({ role: admin() ? 'ADMIN' : 'CLIENT' }),
            admin,
            token: async () => 'test-only',
          },
        },
      ],
    });
  });
  it('recognises the same realm and resource roles as the Gateway', () => {
    expect(identity({ sub: '1', realm_access: { roles: ['CLIENT'] } })?.role).toBe('CLIENT');
    expect(
      identity({ sub: '2', resource_access: { driveaway: { roles: ['ROLE_ADMIN'] } } })?.role,
    ).toBe('ADMIN');
    expect(identity({ sub: '3', realm_access: { roles: ['viewer'] } })).toBeNull();
  });
  it('redirects a client and allows ADMIN to mount all seven tabs', async () => {
    const harness = await RouterTestingHarness.create('/backoffice');
    expect(TestBed.inject(Router).url).toBe('/');
    expect(harness.routeNativeElement?.querySelector('.workspace')).toBeNull();
    admin.set(true);
    await harness.navigateByUrl('/backoffice');
    expect(harness.routeNativeElement?.querySelectorAll('.workspace nav button')).toHaveLength(7);
    admin.set(false);
    harness.detectChanges();
    expect(harness.routeNativeElement?.querySelector('.workspace')).toBeNull();
  });
  it('sends a bearer token only to relative API requests', async () => {
    const http = TestBed.inject(HttpClient);
    const requests = TestBed.inject(HttpTestingController);
    for (const path of [
      '/api/factures',
      '/uploads/image.jpg',
      'https://example.test/api/factures',
    ]) {
      http.get(path).subscribe();
      await Promise.resolve();
      const req = requests.expectOne(path);
      expect(req.request.headers.get('Authorization')).toBe(
        path.startsWith('/api/') ? 'Bearer test-only' : null,
      );
      req.flush([]);
    }
    requests.verify();
  });
});
