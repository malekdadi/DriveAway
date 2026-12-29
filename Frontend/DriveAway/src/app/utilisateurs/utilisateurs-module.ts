import { RouterLink } from '@angular/router';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FacturationApiService } from '../facturation/facturation-api.service';
import { base, Reservation } from '../reservations/reservation.models';
import { Component, inject, signal, DestroyRef } from '@angular/core';
import { DriveForms } from '../validation';
import { switchMap, throwError } from 'rxjs';
import { Auth } from '../auth/auth';
import { Feedback } from '../feedback';
import { Workspace } from '../workspace';
import { UtilisateurApi, Profile, User } from './utilisateur-api.service';

@Component({
  selector: 'app-utilisateurs-module',
  imports: [RouterLink, Feedback, DriveForms],
  templateUrl: './utilisateurs-module.html',
})
export class UtilisateursModule extends Workspace {
  api = inject(UtilisateurApi);
  account = inject(Auth).user()!;
  user = signal<User | null>(null);
  ready = signal(false);
  contact = { nom: '', prenom: '', telephone: '', adresse: '' };
  profile: Profile = {
    numeroPermis: '',
    dateObtentionPermis: '',
    dateExpirationPermis: '',
    paysDelivrance: '',
  };
  challenge = signal<{ captchaId: string; question: string } | null>(null);
  answer = '';
  question = '';
  reply = signal('');
  currentCount = signal<number | null>(null);
  balance = signal<number | null>(null);
  private viewDestroy = inject(DestroyRef);
  constructor() {
    super();
    inject(FacturationApiService)
      .invoices('', true)
      .pipe(takeUntilDestroyed())
      .subscribe({
        next: (items) => this.balance.set(items.reduce((sum, item) => sum + item.solde, 0)),
        error: () => this.balance.set(null),
      });
    this.run(this.api.current(), (u) => {
      this.ready.set(true);
      if (u) {
        const { nom, prenom, telephone, adresse } = u;
        this.contact = { nom, prenom, telephone, adresse };
        this.user.set(u);
        this.http
          .get<Reservation[]>(base + '/client/' + u.idUser + '/en-cours')
          .pipe(takeUntilDestroyed(this.viewDestroy))
          .subscribe({
            next: (rows) => this.currentCount.set(rows.length),
            error: () => this.currentCount.set(null),
          });
        this.run(this.api.profile(u.idUser), (p) => {
          if (p) this.profile = p;
        });
      } else this.captcha();
    });
  }
  captcha() {
    this.answer = '';
    this.challenge.set(null);
    this.run(
      this.http.get<{ captchaId: string; question: string }>('/api/users/captcha/generate'),
      (c) => this.challenge.set(c),
    );
  }
  save() {
    const u = this.user();
    const body = { ...this.contact, email: this.account.email, keycloakId: this.account.id };
    if (u) {
      this.run(
        this.http.put<User>('/api/users/' + u.idUser, body),
        (r) => this.user.set(r),
        'Coordonnées enregistrées.',
      );
      return;
    }
    if (!this.challenge()) return;
    this.run(
      this.http
        .post<{ valid: boolean }>('/api/users/captcha/verify', {
          captchaId: this.challenge()!.captchaId,
          answer: this.answer,
        })
        .pipe(
          switchMap((result) =>
            result.valid
              ? this.http.post<User>('/api/users', body)
              : throwError(() => new Error('DriveAway · Réponse incorrecte. Renouvelez le défi.')),
          ),
        ),
      (r) => this.user.set(r),
      'Compte client créé.',
    );
  }
  saveProfile() {
    const { idProfil, numeroPermis, dateObtentionPermis, dateExpirationPermis, paysDelivrance } =
      this.profile;
    const body = {
      numeroPermis,
      dateObtentionPermis,
      dateExpirationPermis,
      paysDelivrance,
      user: { idUser: this.user()!.idUser },
    };
    this.run(
      idProfil
        ? this.http.put<Profile>('/api/profils/' + idProfil, body)
        : this.http.post<Profile>('/api/profils', body),
      (p) => (this.profile = p),
      'Permis enregistré.',
    );
  }
  verify() {
    this.run(this.api.kyc(this.profile.idProfil!), (p) => (this.profile = p), 'Contrôle effectué.');
  }
  ask() {
    this.run(
      this.http.post<{ reply: string }>('/api/users/chatbot/ask', {
        userId: this.user()!.idUser,
        message: this.question,
      }),
      (r) => {
        this.reply.set(r.reply);
        this.question = '';
      },
    );
  }
}
