import { Component, inject, signal, input, DestroyRef } from '@angular/core';
import { DriveForms } from '../validation';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { DomSanitizer, SafeResourceUrl } from '@angular/platform-browser';
import { forkJoin, switchMap, throwError, catchError, of } from 'rxjs';
import { FacturationApiService } from '../facturation/facturation-api.service';
import { Vehicle } from '../facturation/facturation.models';
import { UtilisateurApi } from '../utilisateurs/utilisateur-api.service';
import { AgenceApiService } from '../agences/agence-api.service';
import { AgenceResponse } from '../agences/agence.models';
import { Car } from '../vehicules/vehicule.models';
import { Workspace } from '../workspace';
import { Feedback } from '../feedback';
import { base, Reservation, Contract, rentalEstimate } from './reservation.models';

interface Offer {
  dateDebut: string;
  dateFin: string;
  disponible: boolean;
  montantTotal?: number;
  motifIndisponibilite?: string;
}
@Component({
  selector: 'app-reservations-module',
  imports: [Feedback, DriveForms, RouterLink],
  templateUrl: './reservations-module.html',
})
export class ReservationsModule extends Workspace {
  private userApi = inject(UtilisateurApi);
  private billing = inject(FacturationApiService);
  private agenciesApi = inject(AgenceApiService);
  private sanitizer = inject(DomSanitizer);
  private route = inject(ActivatedRoute);
  start = input('');
  end = input('');
  today = input('');
  agency = input('');
  model = input('');
  clientId = signal<number | null | undefined>(undefined);
  vehicles = signal<Vehicle[]>([]);
  agencies = signal<AgenceResponse[]>([]);
  rows = signal<Reservation[]>([]);
  contract = signal<Contract | null>(null);
  carId = '';
  pickup: number | null = null;
  dropoff: number | null = null;
  from = '';
  until = '';
  code = '';
  demoCode = signal('');
  pdf = signal<SafeResourceUrl | null>(null);
  url = '';
  get car() {
    return this.vehicles().find((v) => v.id === this.carId);
  }
  calendar = signal<{ key: string; offers: Offer[] } | null>(null);
  get calendarKey() {
    return [this.carId, this.pickup, this.dropoff, this.from, this.until].join('|');
  }
  get offers() {
    const data = this.calendar();
    return data?.key === this.calendarKey ? data.offers : [];
  }
  compare() {
    if (
      !this.car?.prix ||
      !this.pickup ||
      this.from < this.today() ||
      !(this.days > 0 && this.days <= 30)
    )
      return;
    const key = this.calendarKey;
    const params = {
      vehiculeId: Number(this.carId.slice('vehicule-'.length)),
      agenceRetrait: this.pickup,
      agenceRetour: this.dropoff ?? this.pickup,
      prixJournalier: this.car.prix,
      duree: this.days,
      debutFenetre: this.from,
      finFenetre: new Date(Date.parse(this.until) + 6 * 86400000).toISOString().slice(0, 10),
    };
    this.run(this.http.get<{ offres: Offer[] }>(base + '/calendrier-prix', { params }), (data) =>
      this.calendar.set({ key, offers: data.offres }),
    );
  }
  choose(offer: Offer) {
    this.from = offer.dateDebut;
    this.until = offer.dateFin;
    this.calendar.set({ key: this.calendarKey, offers: [offer] });
  }
  get days() {
    return 1 + (Date.parse(this.until) - Date.parse(this.from)) / 86400000;
  }
  get estimate() {
    return rentalEstimate(this.days, this.car?.prix || 0);
  }
  constructor() {
    super();
    inject(DestroyRef).onDestroy(() => this.clearPdf());
  }
  ngOnInit() {
    this.from = this.start();
    this.until = this.end();
    this.run(this.userApi.current(), (u) => {
      this.clientId.set(u?.idUser ?? null);
      if (!u) return;
      this.run(
        forkJoin({
          existing: this.http
            .get<Reservation[]>(base + '/client/' + u.idUser + '/en-cours')
            .pipe(catchError(() => of(null))),
          rates: this.billing.vehicles().pipe(catchError(() => of(null))),
          available: this.http
            .get<Car[]>('/api/vehicules/disponibles')
            .pipe(catchError(() => of(null))),
          network: this.agenciesApi.findAll().pipe(catchError(() => of(null))),
        }),
        (d) => {
          if (d.existing) this.rows.set(d.existing);
          else this.error.set('Réservations indisponibles. Actualisez la liste.');
          if (!d.rates || !d.available || !d.network) {
            this.error.set(
              'Catalogue ou agences indisponibles. La prise de réservation est suspendue.',
            );
            return;
          }
          const ids = new Set(d.available.map((c) => 'vehicule-' + c.idVehicule));
          this.vehicles.set(d.rates.filter((v) => v.prix && ids.has(v.id)));
          this.agencies.set(d.network.filter((a) => a.statut === 'ACTIVE'));
          const id = this.route.snapshot.queryParamMap.get('vehiculeId');
          this.carId =
            this.vehicles().find((v) =>
              id ? v.id === 'vehicule-' + id : v.modele === this.model(),
            )?.id ?? '';
          const agency = this.route.snapshot.queryParamMap.get('agence') || this.agency();
          const destination = this.route.snapshot.queryParamMap.get('agenceRetour');
          this.dropoff = this.agencies().find((a) => a.nom === destination)?.id ?? null;
          this.pickup = this.agencies().find((a) => a.nom === agency)?.id ?? null;
        },
      );
    });
  }
  load() {
    this.run(
      this.http.get<Reservation[]>(base + '/client/' + this.clientId() + '/en-cours'),
      (rows) => this.rows.set(rows),
    );
  }
  reserve() {
    const car = this.car;
    if (
      !car?.prix ||
      this.from < this.today() ||
      !this.estimate ||
      !this.pickup ||
      !this.clientId()
    )
      return;
    const dates = {
      vehiculeId: Number(car.id.slice('vehicule-'.length)),
      dateDebut: this.from,
      dateFin: this.until,
    };
    const body = {
      ...dates,
      clientId: this.clientId(),
      agenceRetraitId: this.pickup,
      agenceRetourId: this.dropoff ?? this.pickup,
      prixJournalier: car.prix,
    };
    this.run(
      this.http
        .get<{ disponible: boolean }>(base + '/disponibilite', { params: dates })
        .pipe(
          switchMap((data) =>
            data.disponible
              ? this.http.post<Reservation>(base, body)
              : throwError(
                  () => new Error('DriveAway · Ce véhicule est indisponible aux dates choisies.'),
                ),
          ),
        ),
      (row) => {
        this.rows.update((rows) => [row, ...rows]);
        this.success.set('Réservation n° ' + row.idReservation + ' · ' + row.montantEstime + ' DT');
      },
    );
  }
  cancel(r: Reservation) {
    if (!confirm('Annuler la réservation ' + r.idReservation + ' ? Des frais peuvent s’appliquer.'))
      return;
    this.run(
      this.http.patch(base + '/' + r.idReservation + '/annulation', {}),
      () => {
        this.clearPdf();
        this.contract.set(null);
        this.demoCode.set('');
        this.load();
      },
      'Réservation annulée.',
    );
  }
  view(r: Reservation) {
    this.clearPdf();
    this.code = '';
    this.demoCode.set('');
    this.contract.set(null);
    this.run(this.http.get<Contract>(base + '/' + r.idReservation + '/contrat'), (c) => {
      this.contract.set(c);
      this.preview(c);
    });
  }
  preview(c: Contract) {
    this.clearPdf();
    this.run(
      this.http.get(base + '/contrats/' + c.idContrat + '/pdf', { responseType: 'blob' }),
      async (blob) => {
        if ((await blob.slice(0, 5).text()) !== '%PDF-') {
          this.error.set('Document PDF invalide.');
          return;
        }
        this.url = URL.createObjectURL(new Blob([blob], { type: 'application/pdf' }));
        this.pdf.set(this.sanitizer.bypassSecurityTrustResourceUrl(this.url));
      },
    );
  }
  private clearPdf() {
    if (this.url) URL.revokeObjectURL(this.url);
    this.url = '';
    this.pdf.set(null);
  }
  otp(c: Contract) {
    this.demoCode.set('');
    this.run(
      this.http.post<{ message: string; codeDemo?: string }>(
        base + '/contrats/' + c.idContrat + '/signature/code',
        {},
      ),
      (r) => {
        this.demoCode.set(r.codeDemo || '');
        this.success.set(r.message);
      },
    );
  }
  sign(c: Contract) {
    this.run(
      this.http.post<Contract>(base + '/contrats/' + c.idContrat + '/signature', {
        code: this.code,
      }),
      (signed) => {
        this.code = '';
        this.demoCode.set('');
        this.contract.set(signed);
        this.preview(signed);
      },
      'Contrat signé.',
    );
  }
}
