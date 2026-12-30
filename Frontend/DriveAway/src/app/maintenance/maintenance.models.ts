export type TypeIntervention =
  | 'PREVENTIVE'
  | 'CURATIVE'
  | 'CORRECTIVE'
  | 'VIDANGE'
  | 'FREINS'
  | 'PNEUS'
  | 'MOTEUR';

export type StatutIntervention = 'PLANIFIEE' | 'EN_COURS' | 'TERMINEE' | 'ANNULEE';

export type StatutImmobilisation = 'ACTIVE' | 'LEVEE';

export type PrioriteAlerte = 'CRITIQUE' | 'MOYENNE' | 'FAIBLE';

export type MaintenanceSection =
  | 'overview'
  | 'interventions'
  | 'planning'
  | 'plans'
  | 'sante'
  | 'stock'
  | 'garages'
  | 'tco'
  | 'reports';

export interface PieceRechange {
  id?: number;
  reference: string;
  designation: string;
  quantite: number;
  prixUnitaire: number;
}

export interface Intervention {
  id: number;
  vehiculeId: number;
  type: TypeIntervention;
  statut: StatutIntervention;
  dateIntervention: string;
  kilometrage: number | null;
  coutTotal: number;
  garageNom: string | null;
  pieces: PieceRechange[];
  description?: string;
}

export interface InterventionRequest {
  vehiculeId: number;
  type: TypeIntervention;
  statut?: StatutIntervention;
  dateIntervention?: string;
  kilometrage?: number | null;
  coutTotal?: number | null;
  garageNom?: string | null;
  pieces?: PieceRechange[];
}

export interface PageResponse<T> {
  content: T[];
  totalElements: number;
  totalPages: number;
  number: number;
  size: number;
}

export interface Immobilisation {
  id: number;
  vehiculeId: number;
  interventionId: number | null;
  dateDebut: string;
  dateFinPrevue: string | null;
  statut: StatutImmobilisation;
  motif: string;
}

export interface ImmobilisationRequest {
  vehiculeId: number;
  motif: string;
  dateFinPrevue?: string;
}

export interface MaintenanceDashboard {
  totalInterventions: number;
  interventionsPlanifiees: number;
  interventionsEnCours: number;
  interventionsTerminees: number;
  coutTotalGlobal: number;
  vehiculesImmobilises: number;
}

export interface TcoVehicule {
  vehiculeId: number;
  totalCoutEntretien: number;
  nombreInterventions: number;
  seuilReforme: number;
  seuilReformeAtteint: boolean;
  recommandation: string;
}

export interface GarageDistance {
  nomGarage: string;
  adresse: string;
  distanceKm: number;
  dureeMinutes: number;
  specialite?: string;
  telephone?: string;
  note?: number;
  tarifHoraire?: number;
  disponible?: boolean;
  lat?: number;
  lon?: number;
}

export interface MaintenancePlan {
  id: number;
  vehiculeId: number;
  operation: string;
  frequenceKm: number;
  frequenceMois: number;
  dernierKm: number;
  derniereDate: string;
  nextKm: number;
  nextDate: string;
  responsable: string;
  active: boolean;
}

export interface MaintenanceAlert {
  id: number;
  vehiculeId: number;
  operation: string;
  typeAlerte: 'ECHEANCE_DEPASSEE' | 'MAINTENANCE_PROCHAINE' | 'STOCK_FAIBLE' | 'ANOMALIE_COUT' | 'METEO';
  priorite: PrioriteAlerte;
  message: string;
  currentKm?: number | null;
  nextKm?: number | null;
  retardKm?: number | null;
  resolved: boolean;
  createdAt: string;
}

export interface MaintenanceQuote {
  id: number;
  vehiculeId: number;
  interventionLabel: string;
  garageNom: string;
  prixPieces: number;
  mainOeuvre: number;
  prixTotal: number;
  delaiJours: number;
  garantieMois: number;
  qualiteGarage: number;
  selected: boolean;
}

export interface SparePartStock {
  id: number;
  reference: string;
  designation: string;
  categorie: string;
  quantite: number;
  seuilMinimal: number;
  prixUnitaire: number;
  fournisseur: string;
}

export interface StockMovement {
  id: number;
  partId: number;
  reference: string;
  designation: string;
  type: 'ENTREE' | 'SORTIE';
  quantite: number;
  motif: string;
  date: string;
}

export interface WeatherSnapshot {
  temperature: number;
  precipitation: number;
  windSpeed: number;
  humidity: number;
  recommandation: string;
  niveau: 'ok' | 'warn';
}

export interface VehicleHealth {
  vehiculeId: number;
  nom: string;
  score: number;
  label: string;
  niveau: 'ok' | 'warn' | 'crit';
  kmActuel: number;
  prochaineVidangeKm: number;
  moisEstimes: number;
  nbInterventions: number;
  nbAlertes: number;
  immobilise: boolean;
  coutTotal: number;
  derniereDate: string | null;
}

export interface CalendarDay {
  day: number;
  dateStr: string;
  inMonth: boolean;
  isToday: boolean;
  events: Intervention[];
}

export const TYPES_INTERVENTION: { value: TypeIntervention; label: string; icon: string }[] = [
  { value: 'VIDANGE', label: 'Vidange', icon: 'oil_barrel' },
  { value: 'FREINS', label: 'Freins', icon: 'tire_repair' },
  { value: 'PNEUS', label: 'Pneus', icon: 'album' },
  { value: 'MOTEUR', label: 'Moteur', icon: 'manufacturing' },
  { value: 'PREVENTIVE', label: 'Préventive', icon: 'verified_user' },
  { value: 'CURATIVE', label: 'Curative', icon: 'handyman' },
  { value: 'CORRECTIVE', label: 'Corrective', icon: 'build' },
];

export const STATUTS_INTERVENTION: { value: StatutIntervention; label: string }[] = [
  { value: 'PLANIFIEE', label: 'Planifiée' },
  { value: 'EN_COURS', label: 'En cours' },
  { value: 'TERMINEE', label: 'Terminée' },
  { value: 'ANNULEE', label: 'Annulée' },
];

export const VEHICLE_LABELS: Record<number, string> = {
  1: 'Renault Clio · 123 TU 4567',
  2: 'Peugeot 3008 · 245 TU 8910',
  3: 'Volkswagen Golf · 198 TU 3321',
  4: 'Mercedes Classe E · 214 TU 7702',
  5: 'BMW X5 · 230 TU 5540',
  6: 'Porsche Macan · 241 TU 9901',
};

export const GARAGE_EXTRA: Record<string, Partial<GarageDistance>> = {
  'Garage Express Charguia': {
    specialite: 'Mécanique générale & Vidange',
    telephone: '+216 71 780 120',
    note: 4.7,
    tarifHoraire: 65,
    disponible: true,
    lat: 36.8468,
    lon: 10.2072,
  },
  'Auto Service La Marsa': {
    specialite: 'Freinage & Diagnostic',
    telephone: '+216 71 742 300',
    note: 4.8,
    tarifHoraire: 80,
    disponible: true,
    lat: 36.8782,
    lon: 10.3247,
  },
  'Centre Mécanique Ariana': {
    specialite: 'Pneumatiques & Géométrie',
    telephone: '+216 71 715 440',
    note: 4.4,
    tarifHoraire: 55,
    disponible: true,
    lat: 36.8625,
    lon: 10.1956,
  },
  'Garage Mégauto': {
    specialite: 'Moteur & Transmission',
    telephone: '+216 71 920 880',
    note: 4.5,
    tarifHoraire: 75,
    disponible: false,
    lat: 36.854,
    lon: 10.153,
  },
};

export const AGENCY_TUNIS_COORDS = {
  name: 'Agence Tunis-Carthage',
  lat: 36.851,
  lon: 10.2272,
};
