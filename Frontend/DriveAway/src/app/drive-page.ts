import { ActiveNavigation } from './active-navigation';
import { rentalEstimate } from './reservations/reservation.models';
import { Auth } from './auth/auth';
import { FacturationModule } from './facturation/facturation-module';
import { ReservationsModule } from './reservations/reservations-module';
import { UtilisateursModule } from './utilisateurs/utilisateurs-module';
import { AiRecommendations, recordUserChoice } from './vehicules/ai-recommendations';
import { NgTemplateOutlet } from '@angular/common';
import { ChangeDetectorRef, Component, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { DriveForms } from './validation';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { HttpClient } from '@angular/common/http';
import { allPhotos, Car, Category, modelKey, photo, rateOf } from './vehicules/vehicule.models';
import { AgenceResponse } from './agences/agence.models';

import { AgencesModule } from './agences/agences-module';

import { services } from './services';
import { MaintenanceComponent } from './maintenance/maintenance.component';
import { MaintenanceClientComponent } from './maintenance/maintenance-client';

export interface CatalogueCard {
  idVehicule?: number;
  name: string;
  marque: string;
  modele: string;
  immatriculation?: string;
  category: string;
  price: number | null;
  image: string;
  photoUrl: string;
  gallery: string[];
  transmission: string;
  seats: number;
  premium: boolean;
  annee?: number | null;
  kilometrage?: number | null;
  statut: string;
  live?: Car;
}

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
    FormsModule,
    DriveForms,
    NgTemplateOutlet,
    AgencesModule,
    FacturationModule,
    ReservationsModule,
    UtilisateursModule,
    AiRecommendations,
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
  protected readonly liveCategories = signal<Category[]>([]);
  protected readonly unavailable = signal(false);
  protected readonly motion =
    typeof matchMedia === 'function' && !matchMedia('(prefers-reduced-motion: reduce)').matches;
  protected paused = true;
  protected progress = 0;
  protected readonly highlights: CatalogueCard[] = [
    featuredVehicle,
    ...['x5', 'classe-e'].map((key) => vehicles.find((v) => v.image === key)!),
  ].map((v) => this.toStaticCard(v));
  protected readonly destinations = [
    { name: 'Tunis-Carthage', photo: 'tunis' },
    { name: 'La Marsa', photo: 'marsa' },
    { name: 'Sousse', photo: 'sousse' },
  ];
  protected featuredAgencies = signal<(AgenceResponse & { photo: string })[]>([]);

  protected query = '';
  protected transmission = '';
  protected brandFilter = '';
  protected statusFilter = '';
  protected minYear: number | null = null;
  protected maxYear: number | null = null;
  protected maxKm: number | null = null;
  protected maxPrice: number | null = null;
  protected availableOnly = false;
  protected detail: CatalogueCard = this.toStaticCard(featuredVehicle);
  protected galleryIndex = 0;
  protected recTrigger = 0;
  protected branches = signal(agencies);
  protected match(key: string) {
    return this.inventory()?.find((car) => modelKey(car) === key);
  }
  protected bookingParams(cardOrKey: CatalogueCard | string) {
    const key = typeof cardOrKey === 'string' ? cardOrKey : cardOrKey.image;
    const car = typeof cardOrKey === 'string' ? this.match(key) : (cardOrKey.live ?? this.match(key));
    return {
      voiture: key || null,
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
  protected get categories(): string[] {
    const base = ['Toutes', 'Prestige'];
    if (this.page === 'vehicules') {
      const fromDb = this.liveCategories()
        .filter((c) => c.statut !== false)
        .map((c) => c.nom);
      const fromCars = this.cataloguePool.map((c) => c.category);
      const dynamic = [...new Set([...fromDb, ...fromCars].filter(Boolean))];
      if (dynamic.length) {
        return [...base, ...dynamic];
      }
    }
    return [...base, ...new Set(vehicles.map((vehicle) => vehicle.category))];
  }

  protected get brands(): string[] {
    return Array.from(new Set(this.cataloguePool.map((c) => c.marque).filter(Boolean))).sort(
      (a, b) => a.localeCompare(b, 'fr'),
    );
  }

  protected readonly prestigeCount = vehicles.filter((vehicle) => vehicle.premium).length;
  protected readonly automaticCount = vehicles.filter(
    (vehicle) => vehicle.transmission === 'Automatique',
  ).length;
  protected readonly fleetByCategory = [
    ...new Set(vehicles.map((vehicle) => vehicle.category)),
  ]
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
      const carEndpoint = this.page === 'vehicules' ? '/api/vehicules' : '/api/vehicules/disponibles';
      api
        .get<Car[]>(carEndpoint)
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
      if (this.page === 'vehicules') {
        api
          .get<Category[]>('/api/categories')
          .pipe(takeUntilDestroyed())
          .subscribe({
            next: (cats) => {
              this.liveCategories.set(cats ?? []);
              const requested = this.route.snapshot.queryParamMap.get('categorie');
              if (requested) {
                this.category =
                  this.categories.find((item) => item === requested) ?? this.category;
              }
            },
            error: () => undefined,
          });
      }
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

  protected get cataloguePool(): CatalogueCard[] {
    const live = this.inventory();
    if (this.page === 'vehicules' && live) {
      return live.map((c) => this.toLiveCard(c));
    }
    return vehicles.map((v) => this.toStaticCard(v));
  }

  protected resetCatalogueFilters() {
    this.query = '';
    this.transmission = '';
    this.brandFilter = '';
    this.statusFilter = '';
    this.minYear = null;
    this.maxYear = null;
    this.maxKm = null;
    this.maxPrice = null;
    this.category = 'Toutes';
    this.availableOnly = false;
    this.sort = 'selection';
  }

  protected get filteredVehicles(): CatalogueCard[] {
    const term = this.query.trim().toLowerCase();
    const matching = this.cataloguePool.filter((v) => {
      if (this.category !== 'Toutes') {
        if (this.category === 'Prestige') {
          if (!v.premium) return false;
        } else if (v.category !== this.category) {
          return false;
        }
      }
      if (this.brandFilter && v.marque !== this.brandFilter) return false;
      if (this.transmission && v.transmission !== this.transmission) return false;
      if (this.statusFilter && v.statut !== this.statusFilter) return false;
      if (this.minYear != null && (v.annee == null || v.annee < this.minYear)) return false;
      if (this.maxYear != null && (v.annee == null || v.annee > this.maxYear)) return false;
      if (this.maxKm != null && (v.kilometrage == null || v.kilometrage > this.maxKm)) return false;
      if (this.maxPrice != null && (v.price == null || v.price > this.maxPrice)) return false;
      if (this.availableOnly) {
        if (this.inventory()) {
          const isAvail = v.live ? (v.live.statut || 'DISPONIBLE') === 'DISPONIBLE' : !!this.match(v.image);
          if (!isAvail) return false;
        }
      }
      if (!term) return true;
      return [
        v.name,
        v.marque,
        v.modele,
        v.immatriculation,
        v.category,
        v.statut,
        v.annee,
        v.kilometrage,
        v.price,
      ]
        .filter((x) => x != null)
        .some((x) => String(x).toLowerCase().includes(term));
    });

    return [...matching].sort((a, b) => {
      switch (this.sort) {
        case 'price-asc':
          return (a.price ?? Number.MAX_SAFE_INTEGER) - (b.price ?? Number.MAX_SAFE_INTEGER);
        case 'price-desc':
          return (b.price ?? -1) - (a.price ?? -1);
        case 'marque-asc':
          return a.marque.localeCompare(b.marque, 'fr');
        case 'marque-desc':
          return b.marque.localeCompare(a.marque, 'fr');
        case 'modele-asc':
          return a.modele.localeCompare(b.modele, 'fr');
        case 'modele-desc':
          return b.modele.localeCompare(a.modele, 'fr');
        case 'categorie-asc':
          return a.category.localeCompare(b.category, 'fr');
        case 'categorie-desc':
          return b.category.localeCompare(a.category, 'fr');
        case 'annee-desc':
          return (b.annee ?? 0) - (a.annee ?? 0);
        case 'annee-asc':
          return (a.annee ?? 0) - (b.annee ?? 0);
        case 'km-asc':
          return (a.kilometrage ?? Number.MAX_SAFE_INTEGER) - (b.kilometrage ?? Number.MAX_SAFE_INTEGER);
        case 'km-desc':
          return (b.kilometrage ?? -1) - (a.kilometrage ?? -1);
        case 'statut-asc':
          return a.statut.localeCompare(b.statut, 'fr');
        case 'statut-desc':
          return b.statut.localeCompare(a.statut, 'fr');
        case 'plate-asc':
          return (a.immatriculation ?? '').localeCompare(b.immatriculation ?? '', 'fr');
        case 'plate-desc':
          return (b.immatriculation ?? '').localeCompare(a.immatriculation ?? '', 'fr');
        default:
          return Number(Boolean(b.premium)) - Number(Boolean(a.premium));
      }
    });
  }

  protected trackChoice(update: Parameters<typeof recordUserChoice>[1]) {
    const u = this.auth.user();
    if (!u || this.page !== 'vehicules') return;
    recordUserChoice(u.id, update);
    this.recTrigger += 1;
  }

  protected openGallery(card: CatalogueCard, dialog: HTMLDialogElement) {
    this.detail = card;
    this.galleryIndex = 0;
    if (card.idVehicule) {
      this.trackChoice({
        vehiculesConsultes: [card.idVehicule],
        categoriesPreferees: card.category ? [card.category] : undefined,
        marquesPreferees: card.marque ? [card.marque] : undefined,
      });
    }
    dialog.showModal();
  }

  private toStaticCard(v: (typeof vehicles)[number]): CatalogueCard {
    const parts = v.name.split(' ');
    const live = this.match(v.image);
    return {
      idVehicule: live?.idVehicule,
      name: v.name,
      marque: parts[0] ?? v.name,
      modele: parts.slice(1).join(' ') || v.name,
      immatriculation: live?.immatriculation,
      category: v.category,
      price: live ? (rateOf(live) ?? v.price) : v.price,
      image: v.image,
      photoUrl: live ? photo(live) || 'media/fleet/' + v.image + '.jpg' : 'media/fleet/' + v.image + '.jpg',
      gallery: [
        'media/fleet/' + v.image + '.jpg',
        'media/fleet/' + v.image + '-detail.jpg',
      ],
      transmission: v.transmission,
      seats: v.seats,
      premium: v.premium,
      annee: live?.annee ?? null,
      kilometrage: live?.kilometrage ?? null,
      statut: live?.statut ?? 'DISPONIBLE',
      live,
    };
  }

  private toLiveCard(c: Car): CatalogueCard {
    const key = modelKey(c);
    const meta = key ? vehicles.find((v) => v.image === key) : undefined;
    const price = rateOf(c) ?? meta?.price ?? null;
    const photos = allPhotos(c);
    if (key) {
      const detailUrl = 'media/fleet/' + key + '-detail.jpg';
      if (!photos.includes(detailUrl)) {
        photos.push(detailUrl);
      }
    }
    return {
      idVehicule: c.idVehicule,
      name: `${c.marque} ${c.modele}`.trim(),
      marque: c.marque,
      modele: c.modele,
      immatriculation: c.immatriculation,
      category: c.categorie?.nom || meta?.category || 'Véhicule',
      price,
      image: key,
      photoUrl: photo(c),
      gallery: photos,
      transmission: meta?.transmission ?? ((price ?? 0) >= 280 ? 'Automatique' : 'Standard'),
      seats: meta?.seats ?? 5,
      premium: meta?.premium ?? ((price ?? 0) >= 450),
      annee: c.annee ?? null,
      kilometrage: c.kilometrage ?? null,
      statut: c.statut || 'DISPONIBLE',
      live: c,
    };
  }

  protected vehiclePhoto(vehicle: { photoUrl?: string; image: string }) {
    return vehicle.photoUrl ?? (vehicle.image ? 'media/fleet/' + vehicle.image + '.jpg' : '');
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
