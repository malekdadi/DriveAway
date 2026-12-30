import { Component, computed, inject, signal } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { EMPTY, catchError, exhaustMap, timer } from 'rxjs';
import { Auth } from '../auth/auth';

interface Notice {
  id: string;
  titre: string;
  message: string;
  statut: string;
  type: string;
  destinataire: string;
}

@Component({ selector: 'app-notifications', templateUrl: './notifications.html' })
export class Notifications {
  private api = inject(HttpClient);
  private auth = inject(Auth);
  items = signal<Notice[]>([]);
  count = computed(() => this.items().filter((n) => n.statut === 'NON_LUE').length);
  error = signal('');
  constructor() {
    timer(0, 30000)
      .pipe(
        exhaustMap(() => {
          const email = this.auth.user()?.email;
          if (!email && !this.auth.admin()) return EMPTY;
          const params: Record<string, string> = this.auth.admin() ? {} : { destinataire: email! };
          return this.api.get<Notice[]>('/api/notifications', { params }).pipe(
            catchError(() => {
              this.error.set('Notifications indisponibles.');
              return EMPTY;
            }),
          );
        }),
        takeUntilDestroyed(),
      )
      .subscribe((list) => {
        this.items.set(
          list.filter((n) => this.auth.admin() || n.destinataire === this.auth.user()?.email),
        );
        this.error.set('');
      });
  }
  read(item: Notice) {
    this.api
      .patch<Notice>('/api/notifications/' + encodeURIComponent(item.id) + '/lue', {})
      .subscribe({
        next: (updated) =>
          this.items.update((items) => items.map((n) => (n.id === updated.id ? updated : n))),
        error: () => this.error.set('Lecture non enregistrée.'),
      });
  }
}
