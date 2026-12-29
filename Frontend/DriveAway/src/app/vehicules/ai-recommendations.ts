import { HttpClient } from '@angular/common/http';
import { Component, OnChanges, OnInit, inject, input, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { catchError, of, switchMap } from 'rxjs';
import { Auth } from '../auth/auth';
import { UtilisateurApi } from '../utilisateurs/utilisateur-api.service';
import { Car, modelKey, photo } from './vehicule.models';

export interface UserChoicePrefs {
  categoriesPreferees: string[];
  marquesPreferees: string[];
  recherches: string[];
  vehiculesConsultes: number[];
  budgetMax?: number | null;
}

export interface RecommandationItem {
  idVehicule: number;
  immatriculation?: string;
  marque: string;
  modele: string;
  categorie?: string;
  annee?: number | null;
  kilometrage?: number | null;
  prixJournalier?: number | null;
  statut?: string;
  images?: string[];
  score: number;
  raison: string;
}

export interface RecommandationTopResponse {
  modeleIa: string;
  utiliseIa: boolean;
  totalReservationsAnalysees: number;
  resumeProfil: string;
  top3: RecommandationItem[];
}

const PREFS_PREFIX = 'driveaway-rec-prefs:';

export function readUserPrefs(userId: string): UserChoicePrefs {
  try {
    const raw = localStorage.getItem(PREFS_PREFIX + userId);
    if (!raw) {
      return {
        categoriesPreferees: [],
        marquesPreferees: [],
        recherches: [],
        vehiculesConsultes: [],
        budgetMax: null,
      };
    }
    const parsed = JSON.parse(raw) as Partial<UserChoicePrefs>;
    return {
      categoriesPreferees: parsed.categoriesPreferees ?? [],
      marquesPreferees: parsed.marquesPreferees ?? [],
      recherches: parsed.recherches ?? [],
      vehiculesConsultes: parsed.vehiculesConsultes ?? [],
      budgetMax: parsed.budgetMax ?? null,
    };
  } catch {
    return {
      categoriesPreferees: [],
      marquesPreferees: [],
      recherches: [],
      vehiculesConsultes: [],
      budgetMax: null,
    };
  }
}

export function recordUserChoice(userId: string, update: Partial<UserChoicePrefs>) {
  if (!userId) return;
  const current = readUserPrefs(userId);
  const pushUnique = <T>(list: T[], items?: T[], limit = 6) => {
    if (!items?.length) return list;
    const next = [...items, ...list];
    return Array.from(new Set(next)).slice(0, limit);
  };
  const next: UserChoicePrefs = {
    categoriesPreferees: pushUnique(current.categoriesPreferees, update.categoriesPreferees),
    marquesPreferees: pushUnique(current.marquesPreferees, update.marquesPreferees),
    recherches: pushUnique(current.recherches, update.recherches),
    vehiculesConsultes: pushUnique(current.vehiculesConsultes, update.vehiculesConsultes, 8),
    budgetMax: update.budgetMax !== undefined ? update.budgetMax : current.budgetMax,
  };
  try {
    localStorage.setItem(PREFS_PREFIX + userId, JSON.stringify(next));
  } catch {
    // Ignore storage quota issues.
  }
}

@Component({
  selector: 'app-ai-recommendations',
  imports: [RouterLink],
  templateUrl: './ai-recommendations.html',
  styleUrl: './ai-recommendations.css',
})
export class AiRecommendations implements OnInit, OnChanges {
  protected readonly auth = inject(Auth);
  private readonly http = inject(HttpClient, { optional: true });
  private readonly users = inject(UtilisateurApi, { optional: true });

  agency = input('');
  returnAgency = input('');
  start = input('');
  end = input('');
  refreshTrigger = input(0);

  protected readonly loading = signal(false);
  protected readonly result = signal<RecommandationTopResponse | null>(null);
  private resolvedClientId: number | null | undefined = undefined;

  ngOnInit() {
    this.refresh();
  }

  ngOnChanges() {
    if (this.refreshTrigger() > 0) {
      this.refresh();
    }
  }

  refresh() {
    const user = this.auth.user();
    if (!user || !this.http) {
      this.result.set(null);
      return;
    }
    this.loading.set(true);
    const prefs = readUserPrefs(user.id);
    const resolveClient$ =
      this.resolvedClientId !== undefined
        ? of(this.resolvedClientId)
        : this.users
          ? this.users.current().pipe(
              catchError(() => of(null)),
              switchMap((u) => {
                this.resolvedClientId = u?.idUser ?? null;
                return of(this.resolvedClientId);
              }),
            )
          : of(null);

    resolveClient$
      .pipe(
        switchMap((clientId) =>
          this.http!.post<RecommandationTopResponse>('/api/reservations/recommandations', {
            clientId,
            ...prefs,
          }),
        ),
        catchError(() => of(null)),
      )
      .subscribe((res) => {
        this.loading.set(false);
        if (res) this.result.set(res);
      });
  }

  protected photoFor(item: RecommandationItem): string {
    return photo(item as unknown as Car);
  }

  protected bookingParams(item: RecommandationItem) {
    const key = modelKey(item as unknown as Car);
    return {
      voiture: key || null,
      vehiculeId: item.idVehicule,
      agence: this.agency() || null,
      agenceRetour: this.returnAgency() || null,
      depart: this.start() || null,
      retour: this.end() || null,
    };
  }
}
