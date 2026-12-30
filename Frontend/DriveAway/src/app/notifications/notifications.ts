import { Component, computed, effect, inject, signal } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Router } from '@angular/router';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { EMPTY, catchError, exhaustMap, timer } from 'rxjs';
import { Auth } from '../auth/auth';

export interface Notice {
  id: string;
  titre: string;
  message: string;
  statut: string;
  type: string;
  destinataire: string;
  sourceService?: string;
  canal?: string;
  createdAt?: string;
  actionUrl?: string;
  actionLabel?: string;
  priorite?: string;
  broadcast?: boolean;
  details?: Record<string, string>;
}

interface ToastNotice {
  key: string;
  notice: Notice;
}

export type NotifTab = 'ALL' | 'UNREAD' | 'VEHICULE' | 'ACTIVITY';

const SOUND_KEY = 'driveaway-notif-sound';

@Component({
  selector: 'app-notifications',
  templateUrl: './notifications.html',
  styleUrl: './notifications.css',
})
export class Notifications {
  private readonly api = inject(HttpClient);
  private readonly router = inject(Router);
  protected readonly auth = inject(Auth);

  readonly items = signal<Notice[]>([]);
  readonly activeToast = signal<ToastNotice | null>(null);
  readonly error = signal('');
  readonly filter = signal<NotifTab>('ALL');
  readonly soundEnabled = signal(this.readSoundPref());
  readonly bellRinging = signal(false);

  private readonly seenIds = new Set<string>();
  private initializedForUser = '';
  private audioCtx: AudioContext | null = null;
  private toastTimer: ReturnType<typeof setTimeout> | null = null;

  readonly isAdmin = computed(() => {
    const authRef = this.auth as Auth & { admin?: () => boolean };
    return typeof authRef.admin === 'function' ? authRef.admin() : this.auth.user()?.role === 'ADMIN';
  });

  readonly count = computed(() => this.items().filter((n) => n.statut === 'NON_LUE').length);

  readonly filteredItems = computed(() => {
    const tab = this.filter();
    const list = this.items();
    if (tab === 'ALL') return list;
    if (tab === 'UNREAD') return list.filter((n) => n.statut === 'NON_LUE');
    if (tab === 'VEHICULE') return list.filter((n) => this.kindOf(n) === 'VEHICULE');
    return list.filter((n) => this.kindOf(n) !== 'VEHICULE');
  });

  constructor() {
    effect(() => {
      const user = this.auth.user();
      const key = user ? `${user.role}:${user.email || user.name}` : '';
      if (key !== this.initializedForUser) {
        this.initializedForUser = key;
        this.seenIds.clear();
        this.dismissToast();
        this.items.set([]);
        this.filter.set('ALL');
        if (key) {
          this.fetchNow(true);
        }
      }
    });

    timer(6000, 6000)
      .pipe(
        exhaustMap(() => this.buildFetchStream(false)),
        takeUntilDestroyed(),
      )
      .subscribe();
  }

  openDrawer(drawer: HTMLDialogElement) {
    this.fetchNow(false);
    if (typeof drawer.showModal === 'function' && !drawer.open) {
      drawer.showModal();
    }
  }

  closeDrawer(drawer: HTMLDialogElement) {
    if (typeof drawer.close === 'function' && drawer.open) {
      drawer.close();
    }
  }

  setFilter(next: NotifTab) {
    this.filter.set(next);
  }

  toggleSound() {
    const next = !this.soundEnabled();
    this.soundEnabled.set(next);
    try {
      localStorage.setItem(SOUND_KEY, next ? 'on' : 'off');
    } catch {}
    if (next) {
      this.playChime('chime');
    }
  }

  testNotificationEffect(drawer?: HTMLDialogElement) {
    const sample =
      this.items().find((n) => n.statut === 'NON_LUE') ??
      this.items()[0] ?? {
        id: 'preview-' + Date.now(),
        titre: 'Nouveau véhicule ajouté : Mercedes-Benz Classe E',
        message: 'Si ce modèle vous intéresse, consultez sa fiche et réservez-le dès maintenant !',
        statut: 'NON_LUE',
        type: 'VEHICULE',
        destinataire: 'ALL_CLIENTS',
        sourceService: 'vehicule-service',
        actionUrl: '/vehicules',
        actionLabel: 'Découvrir ce véhicule',
      };
    if (drawer) {
      this.closeDrawer(drawer);
    }
    this.triggerBellAnimation();
    this.playChime('chime');
    this.showToast(sample);
  }

  read(item: Notice) {
    if (item.statut === 'LUE') return;
    const email = this.auth.user()?.email;
    const params: Record<string, string> = !this.isAdmin() && email ? { lecteur: email } : {};
    this.api
      .patch<Notice>('/api/notifications/' + encodeURIComponent(item.id) + '/lue', {}, { params })
      .subscribe({
        next: (updated) =>
          this.items.update((items) => items.map((n) => (n.id === updated.id ? updated : n))),
        error: () => this.error.set('Lecture non enregistrée.'),
      });
  }

  markAllRead() {
    if (this.count() === 0) return;
    const email = this.auth.user()?.email || this.auth.user()?.name || '';
    const role = this.isAdmin() ? 'ADMIN' : 'CLIENT';
    const params: Record<string, string> = {
      destinataire: email,
      role,
      includeBroadcast: 'true',
    };
    this.api.patch<{ updated: number }>('/api/notifications/tout-lire', {}, { params }).subscribe({
      next: () => this.items.update((items) => items.map((n) => ({ ...n, statut: 'LUE' }))),
      error: () => this.error.set('Action impossible pour le moment.'),
    });
  }

  clearAll() {
    if (this.items().length === 0) return;
    const email = this.auth.user()?.email || this.auth.user()?.name || '';
    if (!email) return;
    const role = this.isAdmin() ? 'ADMIN' : 'CLIENT';
    this.api
      .delete<{ cleared: number }>('/api/notifications/tout-effacer', {
        params: { destinataire: email, role, includeBroadcast: 'true' },
      })
      .subscribe({
        next: () => {
          this.items.set([]);
          this.dismissToast();
        },
        error: () => this.error.set('Impossible d’effacer les notifications.'),
      });
  }

  remove(item: Notice) {
    if (!this.isAdmin()) return;
    this.api.delete('/api/notifications/' + encodeURIComponent(item.id)).subscribe({
      next: () => this.items.update((items) => items.filter((n) => n.id !== item.id)),
      error: () => this.error.set('Suppression impossible.'),
    });
  }

  openAction(item: Notice, drawer?: HTMLDialogElement) {
    if (item.statut === 'NON_LUE' && !item.id.startsWith('preview-')) {
      this.read(item);
    }
    if (this.activeToast()?.notice.id === item.id) {
      this.dismissToast();
    }
    if (drawer) {
      this.closeDrawer(drawer);
    }
    const target = item.actionUrl || this.defaultRouteFor(item);
    if (target) {
      void this.router.navigateByUrl(target);
    }
  }

  dismissToast() {
    if (this.toastTimer) {
      clearTimeout(this.toastTimer);
      this.toastTimer = null;
    }
    this.activeToast.set(null);
  }

  kindOf(n: Notice): 'VEHICULE' | 'RESERVATION' | 'PAIEMENT' | 'AGENCE' | 'MAINTENANCE' | 'INFO' {
    const t = (n.type || '').toUpperCase();
    const s = (n.sourceService || '').toLowerCase();
    if (t.includes('VEHICULE') || t === 'FLOTTE' || s.includes('vehicule')) return 'VEHICULE';
    if (t.includes('RESERVATION') || t === 'CONTRAT' || t === 'ALERTE_RETARD' || s.includes('reservation'))
      return 'RESERVATION';
    if (t.includes('PAIEMENT') || t.includes('FACTUR') || s.includes('facturation')) return 'PAIEMENT';
    if (t.includes('AGENCE') || s.includes('agence')) return 'AGENCE';
    if (t.includes('MAINTENANCE') || s.includes('maintenance')) return 'MAINTENANCE';
    return 'INFO';
  }

  // Strictly uses icon names guaranteed present in src/driveaway-symbols.woff2
  iconFor(n: Notice): string {
    const kind = this.kindOf(n);
    if (kind === 'VEHICULE') return 'directions_car';
    if (kind === 'RESERVATION') return 'event_available';
    if (kind === 'PAIEMENT') return 'receipt_long';
    if (kind === 'AGENCE') return 'location_on';
    if (kind === 'MAINTENANCE') return 'build';
    return 'notifications';
  }

  categoryLabel(n: Notice): string {
    const kind = this.kindOf(n);
    if (kind === 'VEHICULE') return 'Nouveau véhicule';
    if (kind === 'RESERVATION') return 'Réservation';
    if (kind === 'PAIEMENT') return 'Paiement';
    if (kind === 'AGENCE') return 'Agence';
    if (kind === 'MAINTENANCE') return 'Maintenance';
    return 'DriveAway';
  }

  detailChips(n: Notice): string[] {
    if (!n.details) return [];
    return Object.values(n.details)
      .map((v) => String(v ?? '').trim())
      .filter(Boolean)
      .slice(0, 3);
  }

  relativeTime(iso?: string): string {
    if (!iso) return 'À l’instant';
    const ts = Date.parse(iso);
    if (Number.isNaN(ts)) return '';
    const diffSec = Math.max(0, Math.floor((Date.now() - ts) / 1000));
    if (diffSec < 60) return 'À l’instant';
    const mins = Math.floor(diffSec / 60);
    if (mins < 60) return `Il y a ${mins} min`;
    const hours = Math.floor(mins / 60);
    if (hours < 24) return `Il y a ${hours} h`;
    return `Il y a ${Math.floor(hours / 24)} j`;
  }

  private defaultRouteFor(n: Notice): string {
    const kind = this.kindOf(n);
    if (kind === 'VEHICULE') return '/vehicules';
    if (kind === 'RESERVATION') return '/reservations';
    if (kind === 'PAIEMENT') return '/facturation';
    if (kind === 'AGENCE') return '/agences';
    if (kind === 'MAINTENANCE') return '/backoffice?tab=maintenance';
    return '/';
  }

  private fetchNow(isInitial: boolean) {
    this.buildFetchStream(isInitial).subscribe();
  }

  private buildFetchStream(isInitial: boolean) {
    const email = this.auth.user()?.email || this.auth.user()?.name;
    const admin = this.isAdmin();
    if (!email && !admin) return EMPTY;

    const targetEmail = email || 'admin@driveaway.tn';
    const role = admin ? 'ADMIN' : 'CLIENT';
    const params: Record<string, string> = {
      destinataire: targetEmail,
      role,
      includeBroadcast: 'true',
    };

    return this.api.get<Notice[]>('/api/notifications', { params }).pipe(
      catchError(() => {
        this.error.set('Notifications indisponibles.');
        return EMPTY;
      }),
      exhaustMap((list) => {
        const scoped = list.filter((n) => {
          if (n.titre?.toUpperCase().startsWith('USER_CREATED')) return false;
          const dest = (n.destinataire || '').trim();
          const upper = dest.toUpperCase();
          if (admin) {
            return (
              upper === 'ALL' ||
              upper === 'ALL_ADMINS' ||
              dest.toLowerCase() === 'admin@driveaway.tn' ||
              dest.toLowerCase() === targetEmail.toLowerCase()
            );
          }
          return (
            n.broadcast ||
            upper === 'ALL' ||
            upper === 'ALL_CLIENTS' ||
            dest.toLowerCase() === targetEmail.toLowerCase()
          );
        });
        this.handleIncomingNotices(scoped, isInitial);
        this.items.set(scoped);
        this.error.set('');
        return EMPTY;
      }),
    );
  }

  private handleIncomingNotices(list: Notice[], isInitial: boolean) {
    if (isInitial) {
      const latestUnread = list.find((n) => n.statut === 'NON_LUE');
      for (const n of list) {
        this.seenIds.add(n.id);
      }
      if (latestUnread) {
        this.triggerBellAnimation();
        this.showToast(latestUnread);
        this.playChime(latestUnread.priorite === 'HAUTE' ? 'urgent' : 'chime');
      }
      return;
    }

    const newlyArrived = list.filter((n) => !this.seenIds.has(n.id) && n.statut === 'NON_LUE');
    for (const n of list) {
      this.seenIds.add(n.id);
    }
    if (newlyArrived.length > 0) {
      this.triggerBellAnimation();
      this.playChime(newlyArrived.some((n) => n.priorite === 'HAUTE') ? 'urgent' : 'chime');
      this.showToast(newlyArrived[0]);
    }
  }

  private showToast(notice: Notice) {
    if (typeof navigator !== 'undefined' && /jsdom/i.test(navigator.userAgent)) {
      return;
    }
    if (this.toastTimer) {
      clearTimeout(this.toastTimer);
    }
    this.activeToast.set({ key: `${notice.id}-${Date.now()}`, notice });
    this.toastTimer = setTimeout(() => this.dismissToast(), 5500);
  }

  private triggerBellAnimation() {
    this.bellRinging.set(false);
    setTimeout(() => {
      this.bellRinging.set(true);
      setTimeout(() => this.bellRinging.set(false), 1100);
    }, 10);
  }

  private playChime(kind: 'chime' | 'urgent') {
    if (!this.soundEnabled() || typeof window === 'undefined') return;
    if (typeof navigator !== 'undefined' && /jsdom/i.test(navigator.userAgent)) return;
    try {
      const AudioCtor =
        window.AudioContext ||
        (window as unknown as { webkitAudioContext?: typeof AudioContext }).webkitAudioContext;
      if (!AudioCtor) return;
      if (!this.audioCtx) {
        this.audioCtx = new AudioCtor();
      }
      if (this.audioCtx.state === 'suspended') {
        void this.audioCtx.resume();
      }
      const now = this.audioCtx.currentTime;
      const notes = kind === 'urgent' ? [659.25, 880, 1174.66] : [587.33, 880];
      notes.forEach((freq, idx) => {
        const osc = this.audioCtx!.createOscillator();
        const gain = this.audioCtx!.createGain();
        osc.type = idx === notes.length - 1 ? 'triangle' : 'sine';
        osc.frequency.setValueAtTime(freq, now + idx * 0.11);
        gain.gain.setValueAtTime(0.0001, now + idx * 0.11);
        gain.gain.exponentialRampToValueAtTime(0.11, now + idx * 0.11 + 0.02);
        gain.gain.exponentialRampToValueAtTime(0.0001, now + idx * 0.11 + 0.42);
        osc.connect(gain);
        gain.connect(this.audioCtx!.destination);
        osc.start(now + idx * 0.11);
        osc.stop(now + idx * 0.11 + 0.45);
      });
    } catch {
      // Ignore autoplay restrictions before first gesture.
    }
  }

  private readSoundPref(): boolean {
    try {
      return localStorage.getItem(SOUND_KEY) !== 'off';
    } catch {
      return true;
    }
  }
}
