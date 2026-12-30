import { HttpClient } from '@angular/common/http';
import { Component, ElementRef, computed, effect, inject, signal, viewChild } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { NavigationEnd, Router, RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { filter, firstValueFrom, map } from 'rxjs';
import { Auth } from './auth/auth';
import { Notifications } from './notifications/notifications';
import { services } from './services';
import { DriveForms } from './validation';

interface CaptchaChallenge {
  captchaId: string;
  question: string;
}

@Component({
  selector: 'app-root',
  imports: [DriveForms, Notifications, RouterLink, RouterLinkActive, RouterOutlet],
  templateUrl: './app.html',
  styleUrl: './app.css',
  host: {
    '[attr.data-bs-theme]': "nightMode ? 'dark' : 'light'",
    '[class.night-mode]': 'nightMode',
  },
})
export class App {
  private readonly http = inject(HttpClient, { optional: true });
  private readonly router = inject(Router);
  protected readonly auth = inject(Auth);
  private readonly currentUrl = toSignal(
    this.router.events.pipe(
      filter((event): event is NavigationEnd => event instanceof NavigationEnd),
      map(() => this.router.url),
    ),
    { initialValue: this.router.url },
  );
  protected readonly inBackoffice = computed(() => {
    const url = this.currentUrl();
    return url.startsWith('/backoffice') || url.startsWith('/maintenance');
  });
  protected readonly services = services;
  protected readonly loginDialog = viewChild<ElementRef<HTMLDialogElement>>('loginDialog');
  protected readonly captchaCanvas = viewChild<ElementRef<HTMLCanvasElement>>('captchaCanvas');
  protected readonly captchaChallenge = signal<CaptchaChallenge | null>(null);
  protected readonly captchaLoading = signal(false);
  protected readonly captchaChecking = signal(false);
  protected readonly captchaError = signal('');
  protected captchaAnswer = '';
  private wasModalOpen = false;

  protected menuOpen = false;
  protected nightMode = this.readTheme();
  protected loginUsername = '';
  protected loginPassword = '';
  protected showLoginPassword = false;
  protected signupForm = {
    nom: '',
    prenom: '',
    email: '',
    password: '',
    telephone: '',
    adresse: '',
  };

  constructor() {
    effect(() => {
      const dialog = this.loginDialog()?.nativeElement;
      const open = this.auth.modalOpen();
      if (!dialog) return;
      if (open) {
        this.menuOpen = false;
        if (!dialog.open) dialog.showModal();
        if (!this.wasModalOpen && this.http) {
          this.loadCaptcha();
        }
      } else if (dialog.open) {
        this.loginPassword = '';
        this.signupForm.password = '';
        this.showLoginPassword = false;
        this.captchaAnswer = '';
        this.captchaChallenge.set(null);
        this.captchaError.set('');
        dialog.close();
      }
      this.wasModalOpen = open;
    });

    effect(() => {
      const canvas = this.captchaCanvas()?.nativeElement;
      const question = this.captchaChallenge()?.question;
      if (canvas && question) {
        this.drawCaptcha(canvas, question);
      }
    });
  }

  protected loadCaptcha() {
    if (!this.http) return;
    this.captchaAnswer = '';
    this.captchaChallenge.set(null);
    this.captchaError.set('');
    this.captchaLoading.set(true);
    this.http.get<CaptchaChallenge>('/api/users/captcha/generate').subscribe({
      next: (challenge) => {
        this.captchaChallenge.set(challenge);
        this.captchaLoading.set(false);
      },
      error: () => {
        this.captchaError.set('Défi anti-bot indisponible pour le moment.');
        this.captchaLoading.set(false);
      },
    });
  }

  private async verifyCaptcha(): Promise<boolean> {
    if (!this.http || this.captchaError()) {
      return true;
    }
    const challenge = this.captchaChallenge();
    if (!challenge) {
      this.auth.loginError.set('Veuillez patienter pendant le chargement du défi anti-bot.');
      this.loadCaptcha();
      return false;
    }
    const answer = this.captchaAnswer.trim();
    if (!answer) {
      this.auth.loginError.set('Veuillez répondre à la vérification anti-bot.');
      return false;
    }
    this.captchaChecking.set(true);
    this.auth.loginError.set('');
    try {
      const result = await firstValueFrom(
        this.http.post<{ valid: boolean }>('/api/users/captcha/verify', {
          captchaId: challenge.captchaId,
          answer,
        }),
      );
      if (!result.valid) {
        this.auth.loginError.set('Réponse anti-bot incorrecte. Un nouveau défi a été généré.');
        this.loadCaptcha();
        return false;
      }
      return true;
    } catch {
      this.auth.loginError.set('Vérification anti-bot impossible. Un nouveau défi a été généré.');
      this.loadCaptcha();
      return false;
    } finally {
      this.captchaChecking.set(false);
    }
  }

  private drawCaptcha(canvas: HTMLCanvasElement, text: string) {
    const ctx = canvas.getContext('2d');
    if (!ctx || !text) return;

    const w = canvas.width;
    const h = canvas.height;
    ctx.clearRect(0, 0, w, h);
    ctx.fillStyle = '#141720';
    ctx.fillRect(0, 0, w, h);

    for (let i = 0; i < 7; i++) {
      ctx.strokeStyle = i % 2 === 0 ? 'rgba(225, 29, 72, 0.35)' : 'rgba(255, 255, 255, 0.14)';
      ctx.lineWidth = 1.2;
      ctx.beginPath();
      ctx.moveTo(Math.random() * w, Math.random() * h);
      ctx.bezierCurveTo(
        Math.random() * w,
        Math.random() * h,
        Math.random() * w,
        Math.random() * h,
        Math.random() * w,
        Math.random() * h,
      );
      ctx.stroke();
    }

    for (let i = 0; i < 45; i++) {
      ctx.fillStyle = 'rgba(255, 255, 255, 0.22)';
      ctx.fillRect(Math.random() * w, Math.random() * h, 2, 2);
    }

    const chars = [...text];
    const step = (w - 24) / Math.max(chars.length, 1);
    chars.forEach((ch, idx) => {
      const x = 14 + idx * step;
      const y = h / 2 + (Math.random() * 8 - 4);
      const angle = (Math.random() - 0.5) * 0.28;
      ctx.save();
      ctx.translate(x, y);
      ctx.rotate(angle);
      ctx.font = '700 20px ui-monospace, SFMono-Regular, Menlo, monospace';
      ctx.fillStyle = idx % 3 === 0 ? '#fda4af' : '#f8fafc';
      ctx.fillText(ch, 0, 6);
      ctx.restore();
    });
  }

  protected async loginWithGoogle() {
    await this.auth.signInWithGoogle();
  }

  protected async submitLogin() {
    if (!(await this.verifyCaptcha())) return;
    await this.auth.signIn(this.loginUsername, this.loginPassword);
    if (!this.auth.modalOpen()) {
      this.loginUsername = '';
      this.loginPassword = '';
      this.showLoginPassword = false;
    } else {
      this.loadCaptcha();
    }
  }

  protected async submitSignup() {
    if (!(await this.verifyCaptcha())) return;
    await this.auth.register(this.signupForm);
    if (!this.auth.modalOpen()) {
      this.signupForm = {
        nom: '',
        prenom: '',
        email: '',
        password: '',
        telephone: '',
        adresse: '',
      };
    } else {
      this.loadCaptcha();
    }
  }

  protected setTheme(night: boolean) {
    this.nightMode = night;
    try {
      localStorage.setItem('driveaway-theme', this.nightMode ? 'night' : 'day');
    } catch {
      // Keep the theme active for this visit if storage is unavailable.
    }
  }

  private readTheme() {
    try {
      return localStorage.getItem('driveaway-theme') !== 'day';
    } catch {
      return true;
    }
  }

  protected closeMenu(button: HTMLButtonElement) {
    this.menuOpen = false;
    button.focus();
  }
}
