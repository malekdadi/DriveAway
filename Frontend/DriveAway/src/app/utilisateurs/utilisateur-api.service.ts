import { inject, Injectable } from '@angular/core';
import { HttpClient, HttpErrorResponse } from '@angular/common/http';
import { catchError, map, of, throwError } from 'rxjs';
import { Auth } from '../auth/auth';

export interface User {
  idUser: number;
  nom: string;
  prenom: string;
  email: string;
  telephone: string;
  adresse: string;
  statut: string;
  role: string;
  keycloakId: string | null;
}
export interface Profile {
  idProfil?: number;
  numeroPermis: string;
  dateObtentionPermis: string;
  dateExpirationPermis: string;
  paysDelivrance: string;
  statutVerification?: string;
  motifRejet?: string;
}
export function missing(e: HttpErrorResponse) {
  return e.status === 404 ? of(null) : throwError(() => e);
}
@Injectable({ providedIn: 'root' })
export class UtilisateurApi {
  private http = inject(HttpClient);
  private auth = inject(Auth);
  current() {
    const user = this.auth.user()!;
    return this.http.get<User>('/api/users/keycloak/' + encodeURIComponent(user.id)).pipe(
      catchError((e) => {
        if (e.status !== 404 || !user.email) return missing(e);
        return this.http
          .get<User[]>('/api/users/search', { params: { email: user.email } })
          .pipe(
            map(
              (list) =>
                list.find(
                  (u) =>
                    u.email.toLowerCase() === user.email.toLowerCase() &&
                    (!u.keycloakId || u.keycloakId === user.id),
                ) ?? null,
            ),
          );
      }),
    );
  }
  profile(id: number) {
    return this.http.get<Profile>('/api/profils/user/' + id).pipe(catchError(missing));
  }
  kyc(id: number) {
    return this.http.post<Profile>('/api/profils/' + id + '/verifier-kyc', {});
  }
}
