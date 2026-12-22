import { Injectable, computed, inject, signal } from '@angular/core';
import { HttpInterceptorFn } from '@angular/common/http';
import { CanActivateFn, Router } from '@angular/router';
import Keycloak, { KeycloakTokenParsed } from 'keycloak-js';
import { from, switchMap } from 'rxjs';

export function identity(token: KeycloakTokenParsed) {
  const roles = [
    ...(token.realm_access?.roles ?? []),
    ...Object.values(token.resource_access ?? {}).flatMap((c) => c.roles),
  ].map((r) =>
    r
      .trim()
      .toUpperCase()
      .replace(/^ROLE_/, ''),
  );
  const role = roles.includes('ADMIN') ? 'ADMIN' : roles.includes('CLIENT') ? 'CLIENT' : null;
  if (!role || !token.sub) return null;
  const name = String(token['preferred_username'] || token['email'] || role);
  const parts = name.split(/[ ._@-]+/).filter(Boolean);
  const initials = (parts.length > 1 ? parts[0][0] + parts[1][0] : name.slice(0, 2)).toUpperCase();
  return {
    id: token.sub,
    name,
    initials,
    role,
    email: String(token['email'] || ''),
  };
}

@Injectable({ providedIn: 'root' })
export class Auth {
  private readonly client = new Keycloak({
    url: location.origin,
    realm: 'driveaway',
    clientId: 'driveaway-frontend',
  });
  private readonly account = signal<ReturnType<typeof identity>>(null);
  readonly user = this.account.asReadonly();
  readonly admin = computed(() => this.user()?.role === 'ADMIN');
  readonly error = signal('');

  async init() {
    this.client.onAuthLogout = () => this.clear();
    this.client.onTokenExpired = () => void this.token().catch(() => {});
    let restore = false;
    try {
      restore = sessionStorage.getItem('driveaway-sso') === '1';
    } catch {}
    try {
      const authenticated = await this.client.init({
        flow: 'standard',
        pkceMethod: 'S256',
        checkLoginIframe: false,
        scope: 'profile email',
        ...(restore ? { onLoad: 'check-sso' as const } : {}),
      });
      if (authenticated) this.sync();
      else this.clear();
    } catch {
      this.clear();
      this.error.set('Connexion indisponible. Le catalogue reste accessible.');
    }
  }
  private sync() {
    const next = identity(this.client.tokenParsed ?? {});
    if (!next) {
      this.clear();
      this.error.set('Votre compte ne possède aucun rôle DriveAway.');
      return;
    }
    this.account.set(next);
    try {
      sessionStorage.setItem('driveaway-sso', '1');
    } catch {}
  }
  private clear() {
    this.account.set(null);
    try {
      sessionStorage.removeItem('driveaway-sso');
    } catch {}
  }
  async login(query?: Record<string, string>) {
    try {
      await this.client.login({
        redirectUri:
          location.origin +
          location.pathname +
          (query ? '?' + new URLSearchParams(query).toString() : location.search),
      });
    } catch {
      this.error.set('Échec de la connexion. Réessayez.');
    }
  }
  async logout() {
    this.clear();
    try {
      await this.client.logout({ redirectUri: location.origin + '/' });
    } catch {
      location.replace('/');
    }
  }
  async token() {
    try {
      if (await this.client.updateToken(30)) this.sync();
      if (!this.user() || !this.client.token) throw new Error('Session expirée');
      return this.client.token;
    } catch (e) {
      this.clear();
      this.error.set('Session expirée. Reconnectez-vous.');
      throw e;
    }
  }
}

export const bearer: HttpInterceptorFn = (request, next) => {
  const auth = inject(Auth);
  if (!request.url.startsWith('/api/') || !auth.user()) return next(request);
  return from(auth.token()).pipe(
    switchMap((token) => next(request.clone({ setHeaders: { Authorization: 'Bearer ' + token } }))),
  );
};

export const adminGuard: CanActivateFn = () =>
  inject(Auth).admin() || inject(Router).createUrlTree(['/']);
