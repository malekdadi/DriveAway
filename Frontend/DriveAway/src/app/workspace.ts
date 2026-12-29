import {userMessage} from './user-message';
import { DestroyRef, inject, signal } from '@angular/core';
import { HttpClient, HttpErrorResponse } from '@angular/common/http';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { Observable, first } from 'rxjs';

// Each mounted form owns its pending state. Never resubmit a mutation automatically.
export class Workspace {
  protected readonly http = inject(HttpClient);
  private readonly destroy = inject(DestroyRef);
  readonly busy = signal(false);
  readonly success = signal('');
  readonly error = signal('');
  protected run<T>(request: Observable<T>, next: (data: T) => void, message = '') {
    if (this.busy()) return;
    this.busy.set(true);
    this.error.set('');
    this.success.set('');
    request.pipe(first(), takeUntilDestroyed(this.destroy)).subscribe({
      next: (data) => {
        this.busy.set(false);
        next(data);
        if (message) this.success.set(message);
      },
      error: (e: HttpErrorResponse) => {
        this.busy.set(false);
        this.error.set(
          userMessage(e.error?.detail || e.error?.message,'') ||
            (e.message?.startsWith('DriveAway') && e.message) ||
            'Service indisponible ou demande refusée. Vérifiez les données et réessayez.',
        );
      },
    });
  }
}
