import { ActiveNavigation } from './active-navigation';
import { rentalEstimate } from './reservations/reservation.models';
import { Auth } from './auth/auth';
import { FacturationModule } from './facturation/facturation-module';
import { ReservationsModule } from './reservations/reservations-module';
import { UtilisateursModule } from './utilisateurs/utilisateurs-module';
import { VehiculesModule } from './vehicules/vehicules-module';
import { NgTemplateOutlet } from '@angular/common';
import { ChangeDetectorRef, Component, inject } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { DriveForms } from './validation';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { HttpClient } from '@angular/common/http';
import { signal } from '@angular/core';
import { Car, modelKey } from './vehicules/vehicule.models';
import { AgenceResponse } from './agences/agence.models';

import { AgencesModule } from './agences/agences-module';

import { services } from './services';
import { MaintenanceComponent } from './maintenance/maintenance.component';
import { MaintenanceClientComponent } from './maintenance/maintenance-client';

const featuredVehicle = {
  name: 'Porsche Macan',
  category: 'SUV',
  price: 850,
  image: 'macan',
  transmission: 'Automatique',
  seats: 5,
  premium: true,
};

const vehicles = [
  {
    name: 'Renault Clio',
    category: 'Citadine',
    price: 145,
    image: 'clio',
    transmission: 'Manuelle',
    seats: 5,
    premium: false,
  },
  {
    name: 'Peugeot 3008',
    category: 'SUV',
    price: 285,
    image: '3008',
    transmission: 'Automatique',
    seats: 5,
    premium: false,
  },
  {
    name: 'Volkswagen Golf',
    category: 'Compacte',
    price: 215,
    image: 'golf',
    transmission: 'Automatique',
    seats: 5,
    premium: false,
  },
  {
    name: 'Mercedes-Benz Classe E',
    category: 'Berline',
    price: 490,
    image: 'classe-e',
    transmission: 'Automatique',
    seats: 5,
    premium: true,
  },
  {
    name: 'BMW X5',
    category: 'SUV',
    price: 690,
    image: 'x5',
    transmission: 'Automatique',
    seats: 5,
    premium: true,
  },
  featuredVehicle,
  {
    name: 'Range Rover Sport',
    category: 'SUV',
    price: 990,
    image: 'range-rover',
    transmission: 'Automatique',
    seats: 5,
    premium: true,
  },
];

const agencies = [
  { name: 'Tunis-Carthage', area: 'Aéroport · Grand Tunis', icon: 'flight' },
  { name: 'La Marsa', area: 'Centre-ville · Grand Tunis', icon: 'location_city' },
  { name: 'Sousse', area: 'Centre-ville · Sahel', icon: 'location_on' },
];

interface Booking {
  vehicle: string;
  agency: string;
  start: string;
  end: string;
  days: number;
  total: number;
  reference: string;
}

let demoBooking: Booking | undefined;

const dayInMilliseconds = 86_400_000;

function parseRentalDate(value: string): number {
  if (!/^\d{4}-\d{2}-\d{2}$/.test(value)) return NaN;
  const date = Date.parse(value);
  return Number.isFinite(date) && new Date(date).toISOString().slice(0, 10) === value ? date : NaN;
}

@Component({
  imports: [
    ActiveNavigation,
    RouterLink,
    DriveForms,
    NgTemplateOutlet,
    AgencesModule,
    FacturationModule,
    ReservationsModule,
    UtilisateursModule,
    VehiculesModule,
    MaintenanceComponent,
    MaintenanceClientComponent,
  ],
  templateUrl: './drive-page.html',
})
export class DrivePage {
  protected readonly auth = inject(Auth);
  private readonly router = inject(Router);
  private readonly route = inject(ActivatedRoute);
  protected readonly page = this.route.snapshot.data['page'] as string;
  protected readonly service = services.find((item) => item.path === this.page);
  protected readonly vehicles = vehicles;
  protected readonly services = services;

  protected readonly inventory = signal<Car[] | null>(null);
  protected readonly unavailable = signal(false);
  protected readonly motion =
    typeof matchMedia === 'function' && !matchMedia('(prefers-reduced-motion: reduce)').matches;
  protected paused = true;
  protected progress = 0;
  protected readonly highlights = [
    featuredVehicle,
    ...['x5', 'classe-e'].map((key) => vehicles.find((v) => v.image === key)!),
  ];
  protected readonly destinations = [
    { name: 'Tunis-Carthage', photo: 'tunis' },
    { name: 'La Marsa', photo: 'marsa' },
    { name: 'Sousse', photo: 'sousse' },
  ];
  protected featuredAgencies = signal<(AgenceResponse & { photo: string })[]>([]);

  protected query = '';
  protected transmission = '';
  protected maxPrice: number | null = null;
  protected availableOnly = false;
  protected detail = featuredVehicle;
  protected alternate = false;
  protected branches = signal(agencies);
  protected match(key: string) {
    return this.inventory()?.find((car) => modelKey(car) === key);
  }
  protected bookingParams(key: string) {
    const car = this.match(key);
    return {
      voiture: key,
      vehiculeId: car?.idVehicule,
      agence: this.agency,
      agenceRetour: this.returnAgency,
      depart: this.start || null,
      retour: this.end || null,
    };
  }
  protected loginBooking() {
    const params: Record<string, string> = {
      voiture: this.vehicle,
      agence: this.agency,
      agenceRetour: this.returnAgency,
      depart: this.start,
      retour: this.end,
    };
    const query = this.route.snapshot.queryParamMap;
    const original = query.get('vehiculeId');
    const selected = this.inventory()?.find((c) => String(c.idVehicule) === original);
    const id =
      selected && modelKey(selected) === this.vehicle
        ? selected.idVehicule
        : this.match(this.vehicle)?.idVehicule;

    // Keep the linked vehicle if sign-in starts before inventory arrives.
    const sameModel = !query.get('voiture') || query.get('voiture') === this.vehicle;
    params['vehiculeId'] =
      !this.inventory() && original && sameModel ? original : id ? String(id) : '';
    this.auth.login(params);
  }
  protected readonly categories = [
    'Toutes',
    'Prestige',
    ...new Set(vehicles.map((vehicle) => vehicle.category)),
  ];
  protected readonly prestigeCount = vehicles.filter((vehicle) => vehicle.premium).length;
  protected readonly automaticCount = vehicles.filter(
    (vehicle) => vehicle.transmission === 'Automatique',
  ).length;
  protected readonly fleetByCategory = this.categories
    .slice(2)
    .map((category) => ({
      category,
      sample: vehicles.find((v) => v.category === category)!,
      count: vehicles.filter((vehicle) => vehicle.category === category).length,
    }))
    .sort((a, b) => b.count - a.count);
  protected category = 'Toutes';
  protected sort = 'selection';
  protected agency = agencies[0].name;
  protected returnAgency = '';
  protected vehicle = vehicles[0].image;
  protected start = '';
  protected end = '';
  protected readonly today = new Intl.DateTimeFormat('fr-CA', {
    timeZone: 'Africa/Tunis',
    year: 'numeric',
    month: '2-digit',
    day: '2-digit',
  }).format(new Date());
  protected notice = '';
  protected booking = demoBooking;

  constructor() {
    const changeDetector = inject(ChangeDetectorRef);
    const api = inject(HttpClient, { optional: true });
    if (api && ['accueil', 'vehicules', 'reservations'].includes(this.page)) {
      api
        .get<Car[]>('/api/vehicules/disponibles')
        .pipe(takeUntilDestroyed())
        .subscribe({
          next: (rows) => {
            this.inventory.set(rows);
            const id = this.route.snapshot.queryParamMap.get('vehiculeId');
            const car = rows.find((c) => String(c.idVehicule) === id);
            if (car && modelKey(car)) this.vehicle = modelKey(car);
          },
          error: () => this.unavailable.set(true),
        });
      api
        .get<AgenceResponse[]>('/api/agences')
        .pipe(takeUntilDestroyed())
        .subscribe({
          next: (rows) => {
            this.featuredAgencies.set(
              this.destinations.flatMap(({ name, photo }) => {
                const agency = rows.find((a) => a.statut === 'ACTIVE' && a.nom === name);
                return agency ? [{ ...agency, photo }] : [];
              }),
            );
            this.branches.set(
              rows
                .filter((a) => a.statut === 'ACTIVE')
                .map((a) => ({ name: a.nom, area: a.ville, icon: 'location_on' })),
            );
            const selected = this.route.snapshot.queryParamMap.get('agence');
            this.agency =
              this.branches().find((a) => a.name === (selected || this.agency))?.name ??
              this.branches()[0]?.name ??
              '';
          },
          error: () => this.unavailable.set(true),
        });
    }
    this.route.queryParamMap.pipe(takeUntilDestroyed()).subscribe((params) => {
      if (this.page === 'vehicules') {
        this.category =
          this.categories.find((item) => item === params.get('categorie')) ?? this.categories[0];
      }
      this.agency =
        this.branches().find((item) => item.name === params.get('agence'))?.name ??
        agencies[0].name;
      this.vehicle =
        vehicles.find((item) => item.image === params.get('voiture'))?.image ?? vehicles[0].image;
      this.returnAgency = params.get('agenceRetour') ?? '';
      const start = params.get('depart') ?? '';
      const end = params.get('retour') ?? '';
      this.start = Number.isFinite(parseRentalDate(start)) ? start : '';
      this.end = Number.isFinite(parseRentalDate(end)) ? end : '';
      this.notice = '';
      changeDetector.markForCheck();
    });
  }

  protected get filteredVehicles() {
    const matching = vehicles
      .filter(
        (vehicle) =>
          this.category === 'Toutes' ||
          (this.category === 'Prestige' ? vehicle.premium : vehicle.category === this.category),
      )
      .filter(
        (v) =>
          v.name.toLowerCase().includes(this.query.trim().toLowerCase()) &&
          (!this.transmission || this.transmission === v.transmission) &&
          (this.maxPrice == null || v.price <= this.maxPrice) &&
          (!this.availableOnly || !!this.match(v.image)),
      );

    if (this.sort === 'price-asc') return matching.sort((a, b) => a.price - b.price);
    if (this.sort === 'price-desc') return matching.sort((a, b) => b.price - a.price);
    return matching.sort((a, b) => Number(Boolean(b.premium)) - Number(Boolean(a.premium)));
  }

  protected vehiclePhoto(vehicle: (typeof vehicles)[number]) {
    return 'media/fleet/' + vehicle.image + '.jpg';
  }

  protected get days() {
    return 1 + (parseRentalDate(this.end) - parseRentalDate(this.start)) / dayInMilliseconds;
  }

  protected get earliestReturn() {
    const start = parseRentalDate(this.start);
    if (!Number.isFinite(start) || this.start < this.today) return this.today;
    return new Date(start + dayInMilliseconds).toISOString().slice(0, 10);
  }

  protected get total() {
    return this.start >= this.today && this.days > 1
      ? rentalEstimate(this.days, this.selectedVehicle.price)
      : 0;
  }

  protected get selectedVehicle() {
    return vehicles.find((vehicle) => vehicle.image === this.vehicle) ?? vehicles[0];
  }

  protected prepareBooking() {
    return this.router.navigate(['/vehicules'], {
      queryParams: {
        agence: this.agency,
        agenceRetour: this.returnAgency || null,
        depart: this.start,
        retour: this.end,
      },
    });
  }

  protected reserve() {
    if (this.start < this.today) {
      this.notice = 'Choisissez une date de départ à partir d’aujourd’hui.';
      return;
    }
    if (!(this.days > 1)) {
      this.notice = 'Choisissez une date de retour après la date de départ.';
      return;
    }
    demoBooking = {
      vehicle: this.selectedVehicle.name,
      agency: this.agency,
      start: this.start,
      end: this.end,
      days: this.days,
      total: this.total,
      reference: 'DA-' + Date.now().toString(36).toUpperCase(),
    };
    this.booking = demoBooking;
    this.notice = '';
  }
}
