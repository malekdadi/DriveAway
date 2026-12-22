import { Component, signal, inject } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Feedback } from '../feedback';
import { Workspace } from '../workspace';
import { UtilisateurApi, User } from './utilisateur-api.service';

@Component({
  selector: 'app-utilisateurs-admin',
  imports: [Feedback, FormsModule],
  templateUrl: './utilisateurs-admin.html',
})
export class UtilisateursAdmin extends Workspace {
  api = inject(UtilisateurApi);
  users = signal<User[]>([]);
  query = '';
  constructor() {
    super();
    this.load();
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
