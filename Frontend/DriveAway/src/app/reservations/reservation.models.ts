export interface Reservation {
  idReservation: number;
  clientId: number;
  vehiculeId: number;
  agenceRetraitId: number;
  agenceRetourId: number;
  dateReservation: string;
  dateDebut: string;
  dateFin: string;
  prixJournalier: number;
  montantEstime: number;
  fraisAllerSimple: number | null;
  montantOptions: number | null;
  fraisAnnulation: number | null;
  motifAnnulation: string | null;
  statut: string;
  vehiculeIdInitial: number | null;
}
export interface Contract {
  idContrat: number;
  numeroContrat: string;
  reservationId: number;
  clientId: number;
  vehiculeId: number;
  dateCreation: string | null;
  signeLe: string | null;
  dateFinPrevue: string;
  kilometrageDepart: number | null;
  kilometrageRetour: number | null;
  montantTotal: number;
  fraisRetard: number | null;
  montantFinal: number | null;
  caution: number;
  signe: boolean;
  statut: string;
}
export interface Page<T> {
  content: T[];
  totalElements: number;
  totalPages: number;
}
export interface Transfer {
  vehiculeId: number;
  agenceDepartId: number;
  agenceArriveeId: number;
  avantLe: string;
  urgent: boolean;
}
export interface Late {
  numeroContrat: string;
  joursRetard: number;
  fraisRetardEstimes: number;
}
export interface Offer {
  dateDebut: string;
  dateFin: string;
  disponible: boolean;
  montantLocation?: number;
  fraisAllerSimple?: number;
  montantTotal?: number;
  prixMoyenParJour?: number;
  niveauDemande: 'FAIBLE' | 'MOYENNE' | 'FORTE';
  meilleureOffre: boolean;
}
export interface PriceCalendar {
  nombreDatesDisponibles: number;
  offres: Offer[];
  suggestionsDuree: {
    dureeJours: number;
    dateDebut: string;
    montantTotal: number;
    prixMoyenParJour: number;
    economieParJourPourcent: number;
  }[];
  remisesDuree?: { joursMinimum: number; pourcent: number }[];
}
export interface CatalogOption {
  code: string;
  libelle: string;
  prixJournalier: number;
  plafond: number | null;
  quantiteMax: number;
  stockLimite: boolean;
  conducteurRequis: boolean;
  actif: boolean;
}
export interface OptionStock {
  code: string;
  libelle: string;
  stockLimite: boolean;
  stock: number | null;
  restant: number | null;
}
export interface Driver {
  nomComplet: string;
  dateNaissance: string;
  numeroPermis: string;
}
export interface ReservationOptions {
  lignes: {
    code: string;
    libelle: string;
    quantite: number;
    montant: number;
    conducteurs: Driver[];
  }[];
  montantOptions: number;
  montantEstime: number;
}
/** Voiture semblable proposée par l'agence à un client en attente. */
export interface Proposal {
  idProposition: number;
  vehiculeId: number;
  prixJournalier: number;
  montantEstime: number;
  /** Écart avec le prix de la voiture demandée (négatif = moins cher). */
  differencePrix: number;
  statut: 'ENVOYEE' | 'ACCEPTEE' | 'REFUSEE' | 'EXPIREE' | 'RETIREE';
  expireA: string;
}
export interface SimilarCar {
  vehiculeId: number;
  marque: string;
  modele: string;
  immatriculation: string;
  categorie: string;
  memeCategorie: boolean;
}
export interface Waiting {
  idDemande: number;
  clientId: number;
  vehiculeId: number;
  dateDebut: string;
  dateFin: string;
  statut: string;
  position: number | null;
  offreExpireA: string | null;
  reservationId: number | null;
  prixJournalier: number;
  propositions: Proposal[];
}
/** Voitures proposées qui attendent encore la réponse du client. */
export const openProposals = (w: Waiting) =>
  (w.propositions ?? []).filter((p) => p.statut === 'ENVOYEE');
/** Voiture du catalogue (vehicule-service) avec son tarif (facturation-service). */
export interface RentCar {
  id: number;
  nom: string;
  categorie: string;
  immatriculation: string;
  annee: number | null;
  image: string;
  prix: number | null;
  disponible: boolean;
}

export const base = '/api/reservations';
export const INSURANCE = 'ASSURANCE_TOUS_RISQUES';
/** Même règle que driveaway.options.categories-assurance-obligatoire (application.yml). */
export const needsInsurance = (car?: RentCar | null) => car?.categorie.toUpperCase() === 'SUV';

const statuses: Record<string, string> = {
  EN_ATTENTE: 'En attente',
  CONFIRMEE: 'Confirmée',
  ANNULEE: 'Annulée',
  TERMINEE: 'Terminée',
  OFFRE_ENVOYEE: 'Une place s’est libérée',
  ACCEPTEE: 'Acceptée',
  REFUSEE: 'Refusée',
  EXPIREE: 'Expirée',
  EN_COURS: 'En cours',
  TERMINE: 'Terminé',
  RESILIE: 'Résilié',
  CLIENT: 'Demande du client',
  EXPIRATION: 'Non confirmée sous 24 h',
  RESILIATION: 'Contrat résilié',
  DEFICIT: 'Manque de voitures',
  EQUILIBRE: 'Équilibrée',
  EXCEDENT: 'Trop de voitures',
};
export const label = (code: string | null) => (code && statuses[code]) || code || '—';

const day = 86_400_000;
export const addDays = (iso: string, n: number) =>
  new Date(Date.parse(iso) + n * day).toISOString().slice(0, 10);
/** Le jour de départ et le jour de retour sont tous les deux facturés. */
export const countDays = (from: string, to: string) =>
  Math.round((Date.parse(to) - Date.parse(from)) / day) + 1;

const amount = new Intl.NumberFormat('fr-FR', { maximumFractionDigits: 2 });
export const money = (value: number | null | undefined) =>
  value == null ? '—' : amount.format(value) + ' DT';
const shortDate = new Intl.DateTimeFormat('fr-FR', {
  day: 'numeric',
  month: 'short',
  year: 'numeric',
  timeZone: 'UTC',
});
export const frDate = (iso: string) => shortDate.format(new Date(iso.slice(0, 10)));
/** Période lisible, ex. « du 27 au 29 déc. 2026 » ou « du 26 déc. 2026 au 1er janv. 2027 ». */
export const frPeriod = (from: string, until: string) => {
  const first = (text: string) => text.replace(/^1(?!\d)/, '1er');
  const start = frDate(from).split(/\s/);
  const end = frDate(until).split(/\s/);
  if (from === until) return 'le ' + first(end.join(' '));
  if (start[2] === end[2]) start.pop();
  if (start.length === 2 && start[1] === end[1]) start.pop();
  return 'du ' + first(start.join(' ')) + ' au ' + first(end.join(' '));
};
/** Date et heure telles qu'enregistrées par le serveur, ex. « 25 déc. 2026 à 14:30 ». */
export const frDateTime = (iso: string) => frDate(iso) + ' à ' + iso.slice(11, 16);
