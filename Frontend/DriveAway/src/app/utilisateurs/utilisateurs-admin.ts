<<<<<<< Updated upstream
import { Component, signal, inject } from '@angular/core';
import { FormsModule } from '@angular/forms';
=======
import { Component, signal, computed, inject } from '@angular/core';
import { DriveForms } from '../validation';
>>>>>>> Stashed changes
import { Feedback } from '../feedback';
import { Workspace } from '../workspace';
import { UtilisateurApi, User } from './utilisateur-api.service';

type SortField = 'id' | 'compte' | 'email' | 'statut';
type SortDir = 'asc' | 'desc';
type StatusFilter = 'ALL' | 'ACTIVE' | 'BLOCKED';

@Component({
  selector: 'app-utilisateurs-admin',
  imports: [Feedback, FormsModule],
  templateUrl: './utilisateurs-admin.html',
})
export class UtilisateursAdmin extends Workspace {
  api = inject(UtilisateurApi);
  users = signal<User[]>([]);
  query = '';

  statusFilter = signal<StatusFilter>('ALL');
  sortField = signal<SortField>('id');
  sortDir = signal<SortDir>('asc');

  stats = computed(() => {
    const list = this.users();
    const total = list.length;
    const active = list.filter((u) => (u.statut ?? '').toUpperCase() === 'ACTIVE').length;
    const blocked = list.filter((u) => (u.statut ?? '').toUpperCase() === 'BLOCKED').length;
    const clients = list.filter((u) => (u.role ?? '').toUpperCase().includes('CLIENT')).length;
    const activeRate = total > 0 ? Math.round((active / total) * 100) : 0;
    return { total, active, blocked, clients, activeRate };
  });

  filteredUsers = computed(() => {
    const filter = this.statusFilter();
    const field = this.sortField();
    const dir = this.sortDir() === 'asc' ? 1 : -1;

    return [...this.users()]
      .filter((u) => {
        if (filter === 'ALL') return true;
        return (u.statut ?? '').toUpperCase() === filter;
      })
      .sort((a, b) => {
        if (field === 'id') {
          return ((a.idUser ?? 0) - (b.idUser ?? 0)) * dir;
        }
        if (field === 'email') {
          return (a.email ?? '').localeCompare(b.email ?? '', 'fr', { sensitivity: 'base' }) * dir;
        }
        if (field === 'statut') {
          return (a.statut ?? '').localeCompare(b.statut ?? '', 'fr', { sensitivity: 'base' }) * dir;
        }
        const nameA = `${a.prenom ?? ''} ${a.nom ?? ''}`.trim();
        const nameB = `${b.prenom ?? ''} ${b.nom ?? ''}`.trim();
        return nameA.localeCompare(nameB, 'fr', { sensitivity: 'base' }) * dir;
      });
  });

  constructor() {
    super();
    this.load();
  }

  toggleSort(field: SortField) {
    if (this.sortField() === field) {
      this.sortDir.update((d) => (d === 'asc' ? 'desc' : 'asc'));
    } else {
      this.sortField.set(field);
      this.sortDir.set('asc');
    }
  }

  sortIndicator(field: SortField): string {
    if (this.sortField() !== field) return '↕';
    return this.sortDir() === 'asc' ? '↑' : '↓';
  }

  load() {
    const term = this.query.trim();
    const params: Record<string, string> = term.includes('@') ? { email: term } : { nom: term };
    this.run(
      this.http.get<User[]>(term ? '/api/users/search' : '/api/users', term ? { params } : {}),
      (rows) => this.users.set(rows),
    );
  }

  update(u: User, action: 'bloquer' | 'activer' | 'supprimer') {
    if (!confirm('Confirmer « ' + action + ' » pour ' + u.email + ' ?')) return;
    const base = '/api/users/' + u.idUser;
    this.run(
      action === 'supprimer' ? this.http.delete(base) : this.http.put(base + '/' + action, {}),
      () => this.load(),
      'Compte mis à jour.',
    );
  }

  check(u: User) {
    this.run(this.api.profile(u.idUser), (p) => {
      if (!p?.idProfil) {
        this.error.set('Aucun permis pour ' + u.email);
        return;
      }
      this.run(this.api.kyc(p.idProfil), (r) =>
        this.success.set(u.email + ' · ' + r.statutVerification + ' ' + (r.motifRejet || '')),
      );
    });
  }

  expiry() {
    if (!confirm('Contrôler les permis à 30 jours et suspendre les comptes expirés ?')) return;
    this.run(
      this.http.post<{
        totalProfilsAnalyses: number;
        totalPermisExpiresSuspendus: number;
        totalPermisExpirationProche: number;
      }>('/api/profils/controler-expirations?joursAlerte=30', {}),
      (r) => {
        this.load();
        this.success.set(
          r.totalProfilsAnalyses +
            ' contrôlés · ' +
            r.totalPermisExpiresSuspendus +
            ' suspendus · ' +
            r.totalPermisExpirationProche +
            ' à renouveler',
        );
      },
    );
  }
}
