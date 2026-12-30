import { userMessage } from '../user-message';
import { Injectable, computed, inject, signal } from '@angular/core';
import { HttpClient, HttpInterceptorFn } from '@angular/common/http';
import { CanActivateFn, Router } from '@angular/router';
import { firstValueFrom, from, switchMap } from 'rxjs';

export interface ParsedToken {
  sub?: string;
  exp?: number;
  preferred_username?: string;
  email?: string;
  realm_access?: { roles?: string[] };
  resource_access?: Record<string, { roles?: string[] }>;
}

interface StoredSession {
  accessToken: string;
  refreshToken?: string;
  expiresAt: number;
}

declare global {
  interface Window {
    google?: {
      accounts?: {
        oauth2?: {
          initTokenClient: (config: {
            client_id: string;
            scope: string;
            callback: (resp: { access_token?: string; error?: string }) => void;
          }) => { requestAccessToken: (opts?: { prompt?: string }) => void };
        };
      };
    };
  }
}

const SESSION_KEY = 'driveaway-token-session';
const TOKEN_URL = '/realms/driveaway/protocol/openid-connect/token';
const LOGOUT_URL = '/realms/driveaway/protocol/openid-connect/logout';
const CLIENT_ID = 'driveaway-frontend';
const GOOGLE_CLIENT_ID = '768073284119-hsi4fnfh17lgs1atgs49ml2sp6giftho.apps.googleusercontent.com';

function decodeJwt(token: string): ParsedToken | null {
  try {
    const part = token.split('.')[1];
    if (!part) return null;
    const base64 = part.replace(/-/g, '+').replace(/_/g, '/');
    const padded = base64 + '='.repeat((4 - (base64.length % 4)) % 4);
    const bytes = Uint8Array.from(atob(padded), (c) => c.charCodeAt(0));
    return JSON.parse(new TextDecoder().decode(bytes)) as ParsedToken;
  } catch {
    return null;
  }
}

export function identity(token: ParsedToken) {
  const roles = [
    ...(token.realm_access?.roles ?? []),
    ...Object.values(token.resource_access ?? {}).flatMap((c) => c.roles ?? []),
  ].map((r) =>
    r
      .trim()
      .toUpperCase()
      .replace(/^ROLE_/, ''),
  );
  const role = roles.includes('ADMIN') ? 'ADMIN' : roles.includes('CLIENT') ? 'CLIENT' : null;
  if (!role || !token.sub) return null;
  const name = String(token.preferred_username || token.email || role);
  const parts = name.split(/[ ._@-]+/).filter(Boolean);
  const initials = (parts.length > 1 ? parts[0][0] + parts[1][0] : name.slice(0, 2)).toUpperCase();
  return {
    id: token.sub,
    name,
    initials,
    role,
    email: String(token.email || ''),
  };
}

@Injectable({ providedIn: 'root' })
export class Auth {
  private readonly router = inject(Router);
  private readonly http = inject(HttpClient, { optional: true });
  private readonly account = signal<ReturnType<typeof identity>>(null);
  private session: StoredSession | null = null;
  private refreshInFlight: Promise<void> | null = null;
  private pendingQuery?: Record<string, string>;
  private pendingAdminTab?: string;

  readonly user = this.account.asReadonly();
  readonly admin = computed(() => this.user()?.role === 'ADMIN');
  readonly sessionExpiresAt = signal<number | null>(null);
  readonly nowTick = signal<number>(Date.now());
  readonly sessionCountdown = computed(() => {
    const exp = this.sessionExpiresAt();
    if (!exp || !this.user()) return '';
    const secs = Math.max(0, Math.floor((exp - this.nowTick()) / 1000));
    const hrs = Math.floor(secs / 3600);
    const mins = Math.floor((secs % 3600) / 60);
    const rem = secs % 60;
    const pad = (n: number) => String(n).padStart(2, '0');
    return hrs > 0 ? `${hrs}:${pad(mins)}:${pad(rem)}` : `${pad(mins)}:${pad(rem)}`;
  });
  readonly error = signal('');
  readonly modalOpen = signal(false);
  readonly authMode = signal<'signin' | 'signup'>('signin');
  readonly busy = signal(false);
  readonly loginError = signal('');

  constructor() {
    if (typeof window !== 'undefined') {
      const id = window.setInterval(() => {
        if (this.sessionExpiresAt()) this.nowTick.set(Date.now());
      }, 1000);
      // Avoid keeping Node/Vitest timers alive in unit test environment
      if (typeof (id as unknown as { unref?: () => void }).unref === 'function') {
        (id as unknown as { unref: () => void }).unref();
      }
    }
  }

  async init() {
    const saved = this.readSession();
    if (!saved) {
      this.clear();
      return;
    }
    this.session = saved;
    if (Date.now() < saved.expiresAt - 15_000) {
      this.applyToken(saved.accessToken);
      return;
    }
    if (saved.refreshToken) {
      try {
        await this.refreshSession(saved.refreshToken);
        return;
      } catch {
        this.clear();
        return;
      }
    }
    this.clear();
  }

  login(query?: Record<string, string>, adminTab?: string) {
    this.pendingQuery = query;
    this.pendingAdminTab = adminTab;
    this.authMode.set('signin');
    this.loginError.set('');
    this.modalOpen.set(true);
  }

  openSignup(query?: Record<string, string>) {
    this.pendingQuery = query;
    this.pendingAdminTab = undefined;
    this.authMode.set('signup');
    this.loginError.set('');
    this.modalOpen.set(true);
  }

  setMode(mode: 'signin' | 'signup') {
    if (this.busy()) return;
    this.loginError.set('');
    this.authMode.set(mode);
  }

  closeLogin() {
    if (this.busy()) return;
    this.loginError.set('');
    this.pendingQuery = undefined;
    this.pendingAdminTab = undefined;
    this.modalOpen.set(false);
  }

  async register(payload: {
    nom: string;
    prenom: string;
    email: string;
    password: string;
    telephone: string;
    adresse: string;
  }) {
    const nom = payload.nom.trim();
    const prenom = payload.prenom.trim();
    const email = payload.email.trim().toLowerCase();
    const password = payload.password;
    if (!nom || !prenom || !email || !password) {
      this.loginError.set('Nom, prénom, e-mail et mot de passe sont obligatoires.');
      return;
    }
    if (password.length < 6) {
      this.loginError.set('Le mot de passe doit contenir au moins 6 caractères.');
      return;
    }
    this.busy.set(true);
    this.loginError.set('');
    this.error.set('');
    try {
      const res = await fetch('/api/auth/register', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({
          nom,
          prenom,
          email,
          password,
          telephone: payload.telephone.trim(),
          adresse: payload.adresse.trim(),
        }),
      });
      if (!res.ok) {
        const err = (await res.json().catch(() => ({}))) as { message?: string };
        this.loginError.set(
          userMessage(err.message, 'Inscription impossible. Vérifiez vos informations.'),
        );
        return;
      }
      this.busy.set(false);
      await this.signIn(email, password);
    } catch {
      this.loginError.set('Inscription indisponible. Réessayez dans un instant.');
      this.busy.set(false);
    }
  }

  async signIn(username: string, password: string) {
    const cleanUser = username.trim();
    if (!cleanUser || !password) {
      this.loginError.set('Veuillez saisir votre identifiant et votre mot de passe.');
      return;
    }
    this.busy.set(true);
    this.loginError.set('');
    this.error.set('');
    try {
      const body = new URLSearchParams({
        grant_type: 'password',
        client_id: CLIENT_ID,
        username: cleanUser,
        password,
        scope: 'openid profile email',
      });
      const res = await fetch(TOKEN_URL, {
        method: 'POST',
        headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
        body: body.toString(),
      });
      if (!res.ok) {
        this.loginError.set(
          res.status === 401 || res.status === 400
            ? 'Identifiant ou mot de passe incorrect.'
            : 'Service d’authentification indisponible. Réessayez.',
        );
        return;
      }
      const data = (await res.json()) as {
        access_token?: string;
        refresh_token?: string;
        expires_in?: number;
      };
      this.completeSignIn(data);
    } catch {
      this.loginError.set('Connexion indisponible. Réessayez dans un instant.');
    } finally {
      this.busy.set(false);
    }
  }

  async signInWithGoogle() {
    this.busy.set(true);
    this.loginError.set('');
    this.error.set('');
    try {
      if (!this.http) {
        throw new Error('Client HTTP indisponible.');
      }
      const accessToken = await this.requestGoogleAccessToken();
      const res = await firstValueFrom(
        this.http.post<{
          access_token?: string;
          refresh_token?: string;
          expires_in?: number;
          message?: string;
        }>('/api/auth/google', { accessToken }),
      );
      this.completeSignIn(res);
    } catch (err: unknown) {
      const e = err as { error?: { message?: string }; message?: string };
      this.loginError.set(
        userMessage(e?.error?.message ?? e?.message, 'Échec de la connexion avec Google.'),
      );
    } finally {
      this.busy.set(false);
    }
  }

  private requestGoogleAccessToken(): Promise<string> {
    return new Promise((resolve, reject) => {
      const oauth2 = window.google?.accounts?.oauth2;
      if (!oauth2) {
        reject(new Error('Google Identity Services non chargé.'));
        return;
      }
      if (!GOOGLE_CLIENT_ID || GOOGLE_CLIENT_ID.startsWith('YOUR_GOOGLE_CLIENT_ID')) {
        reject(new Error('Configurez GOOGLE_CLIENT_ID dans auth.ts.'));
        return;
      }
      const client = oauth2.initTokenClient({
        client_id: GOOGLE_CLIENT_ID,
        scope: 'openid email profile',
        callback: (resp) => {
          if (resp.error || !resp.access_token) {
            reject(new Error(resp.error ?? 'Connexion Google annulée.'));
            return;
          }
          resolve(resp.access_token);
        },
      });
      client.requestAccessToken({ prompt: 'select_account' });
    });
  }

  private completeSignIn(data: {
    access_token?: string;
    refresh_token?: string;
    expires_in?: number;
  }) {
    if (!data.access_token || !this.applyToken(data.access_token)) {
      this.loginError.set('Votre compte ne possède aucun rôle DriveAway.');
      return;
    }
    this.storeSession({
      accessToken: data.access_token,
      refreshToken: data.refresh_token,
      expiresAt: Date.now() + (data.expires_in ?? 300) * 1000,
    });
    const query = this.pendingQuery;
    const tab = this.pendingAdminTab;
    this.pendingAdminTab = undefined;
    this.pendingQuery = undefined;
    this.modalOpen.set(false);
    if (this.admin()) {
      void this.router.navigate(['/backoffice'], { queryParams: tab ? { tab } : {} });
    } else if (query) {
      void this.router.navigate([], { queryParams: query, queryParamsHandling: 'merge' });
    }
  }

  async logout() {
    const refresh = this.session?.refreshToken;
    this.clear();
    if (refresh) {
      try {
        await fetch(LOGOUT_URL, {
          method: 'POST',
          headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
          body: new URLSearchParams({
            client_id: CLIENT_ID,
            refresh_token: refresh,
          }).toString(),
        });
      } catch {
        // Ignore network errors during logout cleanup.
      }
    }
    void this.router.navigateByUrl('/');
  }

  async token(): Promise<string> {
    if (!this.session || !this.user()) {
      this.clear();
      throw new Error('Session expirée');
    }
    if (Date.now() >= this.session.expiresAt - 30_000) {
      if (!this.session.refreshToken) {
        this.clear();
        this.error.set('Session expirée. Reconnectez-vous.');
        throw new Error('Session expirée');
      }
      try {
        await this.refreshSessionOnce(this.session.refreshToken);
      } catch (e) {
        this.clear();
        this.error.set('Session expirée. Reconnectez-vous.');
        throw e;
      }
    }
    return this.session.accessToken;
  }

  private refreshSessionOnce(refreshToken: string): Promise<void> {
    if (!this.refreshInFlight) {
      this.refreshInFlight = this.refreshSession(refreshToken).finally(() => {
        this.refreshInFlight = null;
      });
    }
    return this.refreshInFlight;
  }

  private async refreshSession(refreshToken: string) {
    const body = new URLSearchParams({
      grant_type: 'refresh_token',
      client_id: CLIENT_ID,
      refresh_token: refreshToken,
    });
    const res = await fetch(TOKEN_URL, {
      method: 'POST',
      headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
      body: body.toString(),
    });
    if (!res.ok) throw new Error('Refresh failed');
    const data = (await res.json()) as {
      access_token?: string;
      refresh_token?: string;
      expires_in?: number;
    };
    if (!data.access_token || !this.applyToken(data.access_token)) {
      throw new Error('Invalid refreshed token');
    }
    this.storeSession({
      accessToken: data.access_token,
      refreshToken: data.refresh_token ?? refreshToken,
      expiresAt: Date.now() + (data.expires_in ?? 300) * 1000,
    });
  }

  private applyToken(accessToken: string): boolean {
    const parsed = decodeJwt(accessToken);
    const next = parsed ? identity(parsed) : null;
    if (!next) {
      this.clear();
      return false;
    }
    this.account.set(next);
    return true;
  }

  private storeSession(next: StoredSession) {
    this.session = next;
    this.sessionExpiresAt.set(next.expiresAt);
    this.nowTick.set(Date.now());
    try {
      sessionStorage.setItem(SESSION_KEY, JSON.stringify(next));
    } catch {}
  }

  private readSession(): StoredSession | null {
    try {
      const raw = sessionStorage.getItem(SESSION_KEY);
      return raw ? (JSON.parse(raw) as StoredSession) : null;
    } catch {
      return null;
    }
  }

  private clear() {
    this.session = null;
    this.sessionExpiresAt.set(null);
    this.account.set(null);
    try {
      sessionStorage.removeItem(SESSION_KEY);
    } catch {}
  }
}

export const bearer: HttpInterceptorFn = (request, next) => {
  const auth = inject(Auth);
  if (!request.url.startsWith('/api/') || !auth.user()) return next(request);
  return from(auth.token()).pipe(
    switchMap((token) => next(request.clone({ setHeaders: { Authorization: 'Bearer ' + token } }))),
  );
};

export const adminGuard: CanActivateFn = (route) => {
  const auth = inject(Auth);
  if (auth.admin()) return true;
  if (!auth.user()) auth.login(undefined, route.queryParams['tab']);
  return inject(Router).createUrlTree(['/']);
};
