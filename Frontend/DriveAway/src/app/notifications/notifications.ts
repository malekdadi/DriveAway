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

type CategoryFilter =
  | 'ALL'
  | 'UNREAD'
  | 'VEHICULE'
  | 'RESERVATION'
  | 'PAIEMENT'
  | 'AGENCE'
  | 'MAINTENANCE';

const SOUND_KEY = 'driveaway-notif-sound';

const DETAIL_LABELS: Record<string, string> = {
  vehicule: 'Véhicule',
  categorie: 'Catégorie',
  immatriculation: 'Plaque',
  annee: 'Année',
  statut: 'Statut',
  disponibilite: 'Dispo',
  agence: 'Agence',
  retourInterVilles: 'Inter-villes',
  montant: 'Montant',
  reference: 'Réf.',
  periode: 'Période',
  reservation: 'Réservation',
  contrat: 'Contrat',
  codeOTP: 'Code OTP',
  agencesActives: 'Agences',
  pointsRetrait: 'Points',
  service: 'Service',
  seuil: 'Seuil',
  action: 'Action',
};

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
  readonly toasts = signal<ToastNotice[]>([]);
  readonly error = signal('');
  readonly loading = signal(false);
  readonly filter = signal<CategoryFilter>('ALL');
  readonly soundEnabled = signal(this.readSoundPref());
  readonly bellRinging = signal(false);

  private readonly seenIds = new Set<string>();
  private initializedForUser = '';
  private audioCtx: AudioContext | null = null;

  readonly isAdmin = computed(() => {
    const authRef = this.auth as Auth & { admin?: () => boolean };
    return typeof authRef.admin === 'function' ? authRef.admin() : this.auth.user()?.role === 'ADMIN';
  });

  readonly count = computed(() => this.items().filter((n) => n.statut === 'NON_LUE').length);

  readonly filteredItems = computed(() => {
    const active = this.filter();
    const list = this.items();
    if (active === 'ALL') return list;
    if (active === 'UNREAD') return list.filter((n) => n.statut === 'NON_LUE');
    return list.filter((n) => this.categoryOf(n) === active);
  });

  constructor() {
    effect(() => {
      const user = this.auth.user();
      const key = user ? `${user.role}:${user.email || user.name}` : '';
      if (key !== this.initializedForUser) {
        this.initializedForUser = key;
        this.seenIds.clear();
        this.toasts.set([]);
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

  refresh() {
    this.fetchNow(false);
  }

  openDrawer(drawer: HTMLDialogElement) {
    this.refresh();
    if (typeof drawer.showModal === 'function' && !drawer.open) {
      drawer.showModal();
    }
  }

  closeDrawer(drawer: HTMLDialogElement) {
    if (typeof drawer.close === 'function' && drawer.open) {
      drawer.close();
    }
  }

  setFilter(next: CategoryFilter) {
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

  testNotificationEffect() {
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
    this.triggerBellAnimation();
    this.playChime('chime');
    this.pushToast(sample);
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
    const email = this.auth.user()?.email;
    const params: Record<string, string> = this.isAdmin()
      ? {}
      : { destinataire: email || '', includeBroadcast: 'true' };
    this.api.patch<{ updated: number }>('/api/notifications/tout-lire', {}, { params }).subscribe({
      next: () =>
        this.items.update((items) => items.map((n) => ({ ...n, statut: 'LUE' }))),
      error: () => this.error.set('Impossible de marquer toutes les notifications comme lues.'),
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
    this.dismissToastByNoticeId(item.id);
    if (drawer) {
      this.closeDrawer(drawer);
    }
    const target = item.actionUrl || this.defaultRouteFor(item);
    if (target) {
      void this.router.navigateByUrl(target);
    }
  }

  dismissToast(key: string) {
    this.toasts.update((list) => list.filter((t) => t.key !== key));
  }

  categoryOf(n: Notice): CategoryFilter {
    const t = (n.type || '').toUpperCase();
    const s = (n.sourceService || '').toLowerCase();
    if (t.includes('VEHICULE') || t === 'FLOTTE' || s.includes('vehicule')) return 'VEHICULE';
    if (t.includes('RESERVATION') || t === 'CONTRAT' || t === 'ALERTE_RETARD' || s.includes('reservation'))
      return 'RESERVATION';
    if (t.includes('PAIEMENT') || t.includes('FACTUR') || s.includes('facturation')) return 'PAIEMENT';
    if (t.includes('AGENCE') || s.includes('agence')) return 'AGENCE';
    if (t.includes('MAINTENANCE') || s.includes('maintenance')) return 'MAINTENANCE';
    return 'ALL';
  }

  themeClass(n: Notice): string {
    const cat = this.categoryOf(n);
    if (cat === 'VEHICULE') return 'cat-vehicule';
    if (cat === 'RESERVATION') return 'cat-reservation';
    if (cat === 'PAIEMENT') return 'cat-paiement';
    if (cat === 'AGENCE') return 'cat-agence';
    if (cat === 'MAINTENANCE') return 'cat-maintenance';
    return 'cat-info';
  }

  iconFor(n: Notice): string {
    const cat = this.categoryOf(n);
    if (cat === 'VEHICULE') return 'directions_car';
    if (cat === 'RESERVATION') return 'event_available';
    if (cat === 'PAIEMENT') return 'payments';
    if (cat === 'AGENCE') return 'location_on';
    if (cat === 'MAINTENANCE') return 'build';
    return 'notifications_active';
  }

  categoryLabel(n: Notice): string {
    const cat = this.categoryOf(n);
    if (cat === 'VEHICULE') return 'Nouveau véhicule';
    if (cat === 'RESERVATION') return 'Réservation';
    if (cat === 'PAIEMENT') return 'Paiement';
    if (cat === 'AGENCE') return 'Agence';
    if (cat === 'MAINTENANCE') return 'Maintenance';
    return n.type || 'Info';
  }

  detailEntries(n: Notice): { label: string; value: string }[] {
    if (!n.details) return [];
    return Object.entries(n.details)
      .filter(([, v]) => v !== null && v !== undefined && String(v).trim() !== '')
      .slice(0, 4)
      .map(([k, v]) => ({ label: DETAIL_LABELS[k] ?? k, value: String(v) }));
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
    const days = Math.floor(hours / 24);
    return `Il y a ${days} j`;
  }

  private defaultRouteFor(n: Notice): string {
    const cat = this.categoryOf(n);
    if (cat === 'VEHICULE') return '/vehicules';
    if (cat === 'RESERVATION') return '/reservations';
    if (cat === 'PAIEMENT') return '/facturation';
    if (cat === 'AGENCE') return '/agences';
    if (cat === 'MAINTENANCE') return '/backoffice?tab=maintenance';
    return '/';
  }

  private fetchNow(isInitial: boolean) {
    this.buildFetchStream(isInitial).subscribe();
  }

  private buildFetchStream(isInitial: boolean) {
    const email = this.auth.user()?.email;
    const admin = this.isAdmin();
    if (!email && !admin) return EMPTY;

    const params: Record<string, string> = admin
      ? {}
      : { destinataire: email!, includeBroadcast: 'true' };

    if (isInitial) {
      this.loading.set(true);
    }

    return this.api.get<Notice[]>('/api/notifications', { params }).pipe(
      catchError(() => {
        this.loading.set(false);
        this.error.set('Notifications indisponibles.');
        return EMPTY;
      }),
      exhaustMap((list) => {
        this.loading.set(false);
        const scoped = list.filter(
          (n) =>
            admin ||
            n.broadcast ||
            n.destinataire?.toUpperCase() === 'ALL' ||
            n.destinataire?.toUpperCase() === 'ALL_CLIENTS' ||
            n.destinataire?.toLowerCase() === email?.toLowerCase(),
        );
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
        this.pushToast(latestUnread);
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
      for (const n of newlyArrived.slice(0, 2)) {
        this.pushToast(n);
      }
    }
  }

  private pushToast(notice: Notice) {
    if (typeof navigator !== 'undefined' && /jsdom/i.test(navigator.userAgent)) {
      return;
    }
    const key = `${notice.id}-${Date.now()}`;
    this.toasts.update((prev) => [{ key, notice }, ...prev].slice(0, 3));
    setTimeout(() => this.dismissToast(key), 7000);
  }

  private dismissToastByNoticeId(id: string) {
    this.toasts.update((list) => list.filter((t) => t.notice.id !== id));
  }

  private triggerBellAnimation() {
    this.bellRinging.set(false);
    setTimeout(() => {
      this.bellRinging.set(true);
      setTimeout(() => this.bellRinging.set(false), 1200);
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
      // Ignore Web Audio autoplay restrictions until first user interaction.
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
