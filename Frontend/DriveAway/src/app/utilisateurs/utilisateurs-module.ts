import { Component, DestroyRef, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { RouterLink } from '@angular/router';
import { Auth } from '../auth/auth';
import { FacturationApiService } from '../facturation/facturation-api.service';
import { Feedback } from '../feedback';
import { base, Reservation } from '../reservations/reservation.models';
import { DriveForms } from '../validation';
import { Workspace } from '../workspace';
import { Profile, User, UtilisateurApi } from './utilisateur-api.service';

export interface ChatMessage {
  sender: 'user' | 'bot';
  text: string;
}

@Component({
  selector: 'app-utilisateurs-module',
  imports: [RouterLink, Feedback, DriveForms],
  templateUrl: './utilisateurs-module.html',
  styles: [
    `
      .chat-messages {
        display: flex;
        flex-direction: column;
        gap: 8px;
        max-height: 240px;
        overflow-y: auto;
        padding: 10px;
        border: 1px solid var(--line);
        border-radius: 10px;
        background: var(--paper);
      }
      .chat-bubble {
        padding: 9px 12px;
        border-radius: 10px;
        font-size: 0.85rem;
        line-height: 1.45;
        white-space: pre-line;
        max-width: 90%;
      }
      .chat-bubble.user {
        align-self: flex-end;
        background: var(--action-red);
        color: #fff;
      }
      .chat-bubble.bot {
        align-self: flex-start;
        background: var(--blue-tint);
        color: var(--ink);
      }
      .chat-suggestions,
      .chat-input-row {
        display: flex;
        flex-wrap: wrap;
        gap: 8px;
      }
      .chat-input-row input {
        flex: 1;
        min-width: 180px;
      }
    `,
  ],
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
  question = '';
  reply = signal('');
  messages = signal<ChatMessage[]>([
    {
      sender: 'bot',
      text: "Bonjour ! Je suis l'assistant DriveAway. Posez-moi une question sur votre compte, votre permis ou votre éligibilité à la location.",
    },
  ]);
  readonly suggestions = [
    'Statut de mon compte',
    'Validité de mon permis',
    'Suis-je éligible à la location ?',
  ];
  sending = signal(false);
  erreurPermis = signal('');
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
      }
    });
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
    this.run(
      this.http.post<User>('/api/users', body),
      (r) => this.user.set(r),
      'Compte client créé.',
    );
  }

  saveProfile() {
    const { idProfil, numeroPermis, dateObtentionPermis, dateExpirationPermis, paysDelivrance } =
      this.profile;

    const cleanNum = (numeroPermis || '').trim().toUpperCase();
    const cleanPays = (paysDelivrance || '').trim().toUpperCase();

    if (cleanNum.length < 6 || /^(\d)\1+$/.test(cleanNum) || cleanNum === '1234567') {
      this.erreurPermis.set('Numéro de permis invalide (évitez 1234567 ou les chiffres répétés).');
      return;
    }
    if (!/^[A-Z0-9 -]{6,20}$/.test(cleanNum)) {
      this.erreurPermis.set('Format de permis invalide.');
      return;
    }
    if (cleanPays.includes('TUNIS') && !/^\d{7,12}$/.test(cleanNum)) {
      this.erreurPermis.set('Pour la Tunisie, saisissez entre 7 et 12 chiffres.');
      return;
    }
    if (dateObtentionPermis && dateExpirationPermis && dateExpirationPermis <= dateObtentionPermis) {
      this.erreurPermis.set("La date d'expiration doit être après la date d'obtention.");
      return;
    }

    this.erreurPermis.set('');
    const body = {
      numeroPermis: cleanNum,
      dateObtentionPermis,
      dateExpirationPermis,
      paysDelivrance: cleanPays,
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

  quickAsk(text: string) {
    this.question = text;
    this.ask();
  }

  ask() {
    const text = this.question.trim();
    const u = this.user();
    if (!text || !u || this.sending()) return;

    this.question = '';
    this.messages.update((list) => [...list, { sender: 'user', text }]);

    const local = this.tryLocalAnswer(text.toLowerCase());
    if (local) {
      this.reply.set(local);
      this.messages.update((list) => [...list, { sender: 'bot', text: local }]);
      return;
    }

    this.sending.set(true);
    this.http
      .post<{ reply: string }>('/api/users/chatbot/ask', {
        userId: u.idUser,
        message: text,
      })
      .pipe(takeUntilDestroyed(this.viewDestroy))
      .subscribe({
        next: (r) => {
          this.reply.set(r.reply);
          this.messages.update((list) => [...list, { sender: 'bot', text: r.reply }]);
          this.sending.set(false);
        },
        error: () => {
          this.messages.update((list) => [
            ...list,
            { sender: 'bot', text: 'Désolé, le service est temporairement indisponible.' },
          ]);
          this.sending.set(false);
        },
      });
  }

  private tryLocalAnswer(q: string): string | null {
    const u = this.user();
    const p = this.profile;

    if (/^(bonjour|salut|hi|hello|coucou|bonsoir|aide|help|\?)/.test(q)) {
      return (
        'Bonjour ! Je peux répondre à vos questions sur :\n' +
        '• Votre compte et vos coordonnées\n' +
        "• Votre permis de conduire et sa date d'expiration\n" +
        '• La vérification KYC et les motifs de rejet\n' +
        '• Votre éligibilité à la location'
      );
    }

    if (/eligib|louer|location|reserver|puis-je/.test(q)) {
      if (!p.idProfil) {
        return "Pas encore : vous devez d'abord enregistrer votre permis dans « Mon permis » puis lancer « Vérifier mon identité ».";
      }
      if (p.statutVerification === 'VERIFIE' || p.statutVerification === 'VALIDE') {
        return 'Oui ! Votre profil conducteur et votre permis sont vérifiés. Vous êtes éligible à la location.';
      }
      return `Votre statut actuel est « ${p.statutVerification || 'En attente'} ». ${
        p.motifRejet
          ? 'Motif : ' + p.motifRejet
          : 'Cliquez sur « Vérifier mon identité » pour finaliser le contrôle KYC.'
      }`;
    }

    if (/permis|expir|validit|obtention|pays|numero/.test(q)) {
      if (!p.idProfil) {
        return "Vous n'avez pas encore enregistré de permis. Remplissez la carte « Mon permis » à gauche et cliquez sur « Enregistrer le permis ».";
      }
      return `Votre permis (${p.numeroPermis}, délivré en ${p.paysDelivrance}) est enregistré. Date d'expiration : ${p.dateExpirationPermis || 'non renseignée'}. Statut : ${p.statutVerification || 'À vérifier'}.`;
    }

    if (/kyc|verifi|identit|rejet|statut|etat|controle/.test(q)) {
      if (!p.idProfil) {
        return 'Pour lancer la vérification KYC, enregistrez d’abord votre permis, puis cliquez sur le bouton « Vérifier mon identité ».';
      }
      return `Statut KYC actuel : « ${p.statutVerification || 'En attente'} ».${
        p.motifRejet ? ' Motif de rejet : ' + p.motifRejet : ' Aucun motif de rejet.'
      }`;
    }

    if (/compte|coordonn|profil|email|mail|telephon|adresse|nom|prenom|modifier/.test(q)) {
      return `Votre compte est actif (${u?.prenom ?? ''} ${u?.nom ?? ''} · ${this.account.email}). Vous pouvez modifier votre téléphone, adresse ou nom dans la carte « Mes coordonnées » puis cliquer sur « Enregistrer ».`;
    }

    return null;
  }
}
