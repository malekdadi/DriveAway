import { Component, signal, computed } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { forkJoin } from 'rxjs';
import { Feedback } from '../feedback';
import { Workspace } from '../workspace';

interface Intervention {
  id?: number;
  vehiculeId: number | null;
  type: string;
  statut: string;
  kilometrage: number | null;
  garageNom: string;
  dateIntervention: string;
  coutTotal: number | null;
  pieces: { reference: string; designation: string; quantite: number; prixUnitaire: number }[];
}
interface Immobilisation {
  id: number;
  vehiculeId: number;
  motif: string;
  statut: string;
  dateFinPrevue: string;
}
@Component({
  selector: 'app-maintenance-admin',
  imports: [Feedback, FormsModule],
  templateUrl: './maintenance-admin.html',
})
export class MaintenanceAdmin extends Workspace {
  private readonly base = '/api/maintenance/';
  interventions = signal<Intervention[]>([]);
  holds = signal<Immobilisation[]>([]);
  active = computed(() => this.holds().filter((h) => h.statut === 'ACTIVE'));
  types = ['PREVENTIVE', 'CURATIVE', 'CORRECTIVE', 'VIDANGE', 'FREINS', 'PNEUS', 'MOTEUR'];
  statuses = ['PLANIFIEE', 'EN_COURS', 'TERMINEE', 'ANNULEE'];
  draft = this.blank();
  hold = { vehiculeId: null as number | null, motif: '', dateFinPrevue: '' };
  blank(): Intervention {
    return {
      vehiculeId: null,
      type: 'PREVENTIVE',
      statut: 'PLANIFIEE',
      dateIntervention: '',
      kilometrage: null,
      coutTotal: null,
      garageNom: '',
      pieces: [],
    };
  }
  constructor() {
    super();
    this.load();
  }
  load() {
    this.run(
      forkJoin({
        jobs: this.http.get<Intervention[]>(this.base + 'interventions'),
        holds: this.http.get<Immobilisation[]>(this.base + 'immobilisations'),
      }),
      (d) => {
        this.interventions.set(d.jobs);
        this.holds.set(d.holds);
      },
    );
  }
  edit(row: Intervention) {
    this.draft = structuredClone(row);
  }
  save() {
    const { id, pieces, ...fields } = this.draft;
    const url = this.base + 'interventions';
    const body = { ...fields, dateIntervention: fields.dateIntervention || undefined };
    this.run(
      id ? this.http.patch(url + '/' + id, body) : this.http.post(url, { ...body, pieces }),
      () => {
        this.draft = this.blank();
        this.load();
      },
      'Intervention enregistrée.',
    );
  }
  immobilise() {
    this.run(
      this.http.post(this.base + 'immobilisations', {
        ...this.hold,
        dateFinPrevue: this.hold.dateFinPrevue || undefined,
      }),
      () => {
        this.hold = { vehiculeId: null, motif: '', dateFinPrevue: '' };
        this.load();
      },
      'Immobilisation enregistrée.',
    );
  }
  release(row: Immobilisation) {
    if (confirm('Remettre en circulation le véhicule ' + row.vehiculeId + ' ?'))
      this.run(
        this.http.patch(this.base + 'immobilisations/' + row.id + '/lever', {}),
        () => this.load(),
        'Immobilisation levée.',
      );
  }
  remove(kind: string, id: number) {
    if (confirm('Supprimer définitivement la fiche n° ' + id + ' ?'))
      this.run(
        this.http.delete(this.base + kind + '/' + id),
        () => {
          if (kind === 'interventions' && id === this.draft.id) this.draft = this.blank();
          this.load();
        },
        'Fiche supprimée.',
      );
  }
}
