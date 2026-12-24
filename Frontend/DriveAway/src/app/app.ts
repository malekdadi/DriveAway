import { Component, ElementRef, effect, inject, viewChild } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { Auth } from './auth/auth';
import { Notifications } from './notifications/notifications';
import { services } from './services';

@Component({
  selector: 'app-root',
  imports: [FormsModule, Notifications, RouterLink, RouterLinkActive, RouterOutlet],
  templateUrl: './app.html',
  host: { '[class.night-mode]': 'nightMode' },
})
export class App {
  protected readonly auth = inject(Auth);
  protected readonly services = services;
  protected readonly loginDialog = viewChild<ElementRef<HTMLDialogElement>>('loginDialog');
  protected menuOpen = false;
  protected nightMode = this.readTheme();
  protected loginUsername = '';
  protected loginPassword = '';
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
      if (!dialog) return;
      if (this.auth.modalOpen()) {
        if (!dialog.open) dialog.showModal();
      } else if (dialog.open) {
        this.loginPassword = '';
        this.signupForm.password = '';
        dialog.close();
      }
    });
  }

  protected async submitLogin() {
    await this.auth.signIn(this.loginUsername, this.loginPassword);
    if (!this.auth.modalOpen()) {
      this.loginUsername = '';
      this.loginPassword = '';
    }
  }

  protected async submitSignup() {
    await this.auth.register(this.signupForm);
    if (!this.auth.modalOpen()) {
      this.signupForm = { nom: '', prenom: '', email: '', password: '', telephone: '', adresse: '' };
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
      return localStorage.getItem('driveaway-theme') === 'night';
    } catch {
      return false;
    }
  }

  protected closeMenu(button: HTMLButtonElement) {
    this.menuOpen = false;
    button.focus();
  }
}
