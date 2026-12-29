<<<<<<< Updated upstream
import { Component, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { switchMap, throwError } from 'rxjs';
=======
import { RouterLink } from '@angular/router';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FacturationApiService } from '../facturation/facturation-api.service';
import { base, Reservation } from '../reservations/reservation.models';
import { Component, inject, signal, DestroyRef } from '@angular/core';
import { DriveForms } from '../validation';
>>>>>>> Stashed changes
import { Auth } from '../auth/auth';
import { Feedback } from '../feedback';
import { Workspace } from '../workspace';
import { UtilisateurApi, Profile, User } from './utilisateur-api.service';

@Component({
  selector: 'app-utilisateurs-module',
  imports: [Feedback, FormsModule],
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
  question = '';
  reply = signal('');
<<<<<<< Updated upstream
  constructor() {
    super();
=======
  messages = signal<ChatMessage[]>([
    {
      sender: 'bot',
      text: "Bonjour ! Je suis l'assistant DriveAway. Posez-moi une question sur votre compte, votre permis ou votre éligibilité à la location.",
    },
  ]);
  suggestions = [
    'Statut de mon compte',
    'Validité de mon permis',
    'Suis-je éligible à la location ?',
  ];
  sending = signal(false);
    erreurPermis = signal('');

  chatOpen = signal(false);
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
>>>>>>> Stashed changes
    this.run(this.api.current(), (u) => {
      this.ready.set(true);
      if (u) {
        const { nom, prenom, telephone, adresse } = u;
        this.contact = { nom, prenom, telephone, adresse };
        this.user.set(u);
        this.run(this.api.profile(u.idUser), (p) => {
          if (p) this.profile = p;
        });
      }
    });
  }
<<<<<<< Updated upstream
  captcha() {
    this.answer = '';
    this.challenge.set(null);
    this.run(
      this.http.get<{ captchaId: string; question: string }>('/api/users/captcha/generate'),
      (c) => this.challenge.set(c),
    );
  }
=======

  toggleChat() {
    this.chatOpen.update((v) => !v);
  }

>>>>>>> Stashed changes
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
<<<<<<< Updated upstream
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
=======

   saveProfile() {
     const { idProfil, numeroPermis, dateObtentionPermis, dateExpirationPermis, paysDelivrance } =
       this.profile;

     const cleanNum = (numeroPermis || '').trim().toUpperCase();
     const cleanPays = (paysDelivrance || '').trim().toUpperCase();

     // Block empty, too short, or obvious dummy sequences like 1234567 / 0000000
     if (cleanNum.length < 6 || /^(\d)\1+$/.test(cleanNum) || cleanNum === '1234567') {
       this.erreurPermis.set('Numéro de permis invalide (évitez 1234567 ou les chiffres répétés).');
       return;
     }

     // Basic format check (letters, numbers, spaces, hyphens)
     if (!/^[A-Z0-9 -]{6,20}$/.test(cleanNum)) {
       this.erreurPermis.set('Format de permis invalide.');
       return;
     }

     // Stricter check when Tunisia / Tunis is selected
     if (cleanPays.includes('TUNIS') && !/^\d{7,12}$/.test(cleanNum)) {
       this.erreurPermis.set('Pour la Tunisie, saisissez entre 7 et 12 chiffres.');
       return;
     }

     // Date check (only if both dates are filled)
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


>>>>>>> Stashed changes
  verify() {
    this.run(this.api.kyc(this.profile.idProfil!), (p) => (this.profile = p), 'Contrôle effectué.');
  }
  ask() {
    this.run(
      this.http.post<{ reply: string }>('/api/users/chatbot/ask', {
        userId: this.user()!.idUser,
<<<<<<< Updated upstream
        message: this.question,
      }),
      (r) => {
        this.reply.set(r.reply);
        this.question = '';
      },
    );
=======
        message: text,
      })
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
>>>>>>> Stashed changes
  }
}
