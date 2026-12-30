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

  describe('Concurrent Keycloak token refresh', () => {
    it('shares one refresh request between simultaneous API calls', async () => {
      const oldToken = `header.${btoa(
        JSON.stringify({
          sub: 'admin-1',
          preferred_username: 'admin',
          realm_access: { roles: ['ADMIN'] },
        }),
      )}.signature`;
      const newToken = `header.${btoa(
        JSON.stringify({
          sub: 'admin-1',
          preferred_username: 'admin-refresh',
          realm_access: { roles: ['ADMIN'] },
        }),
      )}.signature`;
      const fetchMock = vi.fn(async () =>
        ({
          ok: true,
          json: async () => ({
            access_token: newToken,
            refresh_token: 'rotated-refresh-token',
            expires_in: 3600,
          }),
        }) as Response,
      );
      sessionStorage.setItem(
        'driveaway-token-session',
        JSON.stringify({
          accessToken: oldToken,
          refreshToken: 'refresh-token',
          expiresAt: Date.now() + 20_000,
        }),
      );
      vi.stubGlobal('fetch', fetchMock);
      TestBed.configureTestingModule({ providers: [provideRouter([])] });

      try {
        const auth = TestBed.inject(Auth);
        await auth.init();
        const tokens = await Promise.all([auth.token(), auth.token(), auth.token()]);

        expect(fetchMock).toHaveBeenCalledTimes(1);
        expect(tokens).toEqual([newToken, newToken, newToken]);
      } finally {
        sessionStorage.removeItem('driveaway-token-session');
        vi.unstubAllGlobals();
      }
    });
  });
  it('recognises the same realm and resource roles as the Gateway', () => {
    expect(identity({ sub: '1', realm_access: { roles: ['CLIENT'] } })?.role).toBe('CLIENT');
    expect(
      identity({ sub: '2', resource_access: { driveaway: { roles: ['ROLE_ADMIN'] } } })?.role,
    ).toBe('ADMIN');
    expect(identity({ sub: '3', realm_access: { roles: ['viewer'] } })).toBeNull();
  });
  it('redirects a client and allows ADMIN to mount the dashboard and advanced maintenance', async () => {
    const harness = await RouterTestingHarness.create('/backoffice');
    expect(TestBed.inject(Router).url).toBe('/');
    expect(harness.routeNativeElement?.querySelector('.workspace')).toBeNull();
    admin.set(true);
    await harness.navigateByUrl('/backoffice');
    expect(harness.routeNativeElement?.querySelectorAll('.workspace nav button')).toHaveLength(8);
    expect(harness.routeNativeElement?.querySelector('app-overview')).not.toBeNull();
    await harness.navigateByUrl('/facturation');
    expect(TestBed.inject(Router).url).toBe('/backoffice?tab=facturation');
    expect(harness.routeNativeElement?.querySelector('app-facturation-admin')).not.toBeNull();
    await harness.navigateByUrl('/backoffice?tab=maintenance');
    expect(harness.routeNativeElement?.querySelector('.m-shell')).not.toBeNull();
    expect(harness.routeNativeElement?.querySelector('app-maintenance-admin')).toBeNull();
    admin.set(false);
    harness.detectChanges();
    expect(harness.routeNativeElement?.querySelector('.workspace')).toBeNull();
  });
  it('restricts the maintenance workspace to ADMIN', async () => {
    const harness = await RouterTestingHarness.create('/maintenance');
    expect(TestBed.inject(Router).url).toBe('/');

    admin.set(true);
    await harness.navigateByUrl('/maintenance');
    expect(TestBed.inject(Router).url).toBe('/maintenance');
  });
  it('keeps existing status bookmarks and uses a plain label in new links', async () => {
    admin.set(true);
    const harness = await RouterTestingHarness.create('/backoffice?tab=gateway');
    expect(harness.routeNativeElement?.querySelector('h1')?.textContent).toBe('État des services');
    await harness.navigateByUrl('/backoffice?tab=services');
    expect(harness.routeNativeElement?.querySelector('h1')?.textContent).toBe('État des services');
  });
  it('preserves the payment result on an administrator return', async () => {
    admin.set(true);
    await RouterTestingHarness.create('/facturation?stripe=success');
    expect(TestBed.inject(Router).url).toBe('/backoffice?tab=facturation&stripe=success');
  });
  it.each([
    ['/test-facturation.html?stripe=cancel', '/facturation?stripe=cancel'],
    ['/facturation-service/test-facturation.html', '/facturation'],
  ])('opens %s in the customer interface', async (link, target) => {
    await RouterTestingHarness.create(link);
    expect(TestBed.inject(Router).url).toBe(target);
  });
  it('keeps old maintenance bookmarks behind the admin guard', async () => {
    await RouterTestingHarness.create('/maintenance-service/test-metiers/index.html');
    expect(TestBed.inject(Router).url).toBe('/');
  });
  it.each([
    ['/agence-backoffice/points', 'agences'],
    ['/agence-service/agence-backoffice', 'agences'],
    ['/backoffice/vehicules/new', 'vehicules'],
    ['/backoffice/categories', 'vehicules'],
    ['/vehicule-service/backoffice', 'vehicules'],
  ])('keeps %s behind the admin guard and selects its tab', async (link, tab) => {
    const harness = await RouterTestingHarness.create(link);
    expect(TestBed.inject(Router).url).toBe('/');
    admin.set(true);
    await harness.navigateByUrl(link);
    expect(TestBed.inject(Router).url).toBe('/backoffice?tab=' + tab);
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
