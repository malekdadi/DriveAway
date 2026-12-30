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
  /** Moment de l’annulation ou du refus (absent des plus anciennes). */
  dateAnnulation?: string | null;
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
  codeVerification?: string | null;
  fraisDommages?: number | null;
  cautionRestituee?: number | null;
  statut: string;
}
/** Fiche pré-remplie par l’IA à partir du récit ; null ou vide : à demander au client. */
export interface AccidentDraft {
  iaDisponible: boolean;
  dateAccident: string | null;
  lieu: string | null;
  degats: string[];
  blesses: boolean | null;
  roulable: boolean | null;
  questions: string[];
  alerte: string | null;
}
export interface Accident {
  idDossier: number;
  numero: string;
  reservationId: number;
  numeroContrat: string;
  clientId: number;
  vehiculeId: number;
  dateAccident: string;
  lieu: string;
  degats: string[];
  blesses: boolean;
  roulable: boolean;
  recit: string;
  statut: 'OUVERT' | 'CLOS';
}
/** Fiche pré-remplie depuis la photo du PV ; message : problème de lecture. */
export interface FineDraft {
  numeroPv: string | null;
  immatriculation: string | null;
  dateInfraction: string | null;
  montant: number | null;
  motif: string | null;
  message: string | null;
}
/** Clients qui avaient la voiture ce jour-là. */
export interface FineSearch {
  vehiculeId: number;
  voiture: string;
  fraisDossier: number;
  locations: {
    contratId: number;
    numeroContrat: string;
    reservationId: number;
    clientId: number;
    depart: string;
    retour: string | null;
  }[];
}
export interface Fine {
  idAmende: number;
  numeroPv: string;
  vehiculeId: number;
  immatriculation: string;
  dateInfraction: string;
  motif: string | null;
  montant: number;
  fraisDossier: number;
  total: number;
  statut: 'A_PAYER' | 'PAYEE' | 'CHARGE_AGENCE';
  reservationId: number | null;
  numeroContrat: string | null;
  clientId: number | null;
}
/** Objet cherché par un client. */
export interface LostItem {
  idObjetPerdu: number;
  reservationId: number;
  clientId: number;
  vehiculeId: number;
  description: string;
  categorie: string;
  couleur: string | null;
  statut: 'RECHERCHE' | 'PROPOSE' | 'RENDU';
}
/** Objet trouvé par l’agence, avec les clients possibles. */
export interface FoundItem {
  idObjetTrouve: number;
  vehiculeId: number;
  description: string;
  categorie: string;
  couleur: string | null;
  dateTrouve: string;
  dateRemise: string | null;
  correspondances: LostItem[];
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
  statut?: string;
  idAgence?: number | null;
  idPointRetrait?: number | null;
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

/**
 * Annulation par le client : combien de temps avant le départ (jour du départ à 00:00) et ce qu'elle coûte.
 * Même limite que ReservationService : gratuit à plus de 48 h, sinon 20 %.
 */
export function cancelTiming(r: Reservation) {
  if (r.motifAnnulation !== 'CLIENT' || !r.dateAnnulation) return '';
  const hours = (Date.parse(r.dateDebut + 'T00:00:00') - Date.parse(r.dateAnnulation)) / 3_600_000;
  if (hours <= 0) return 'Après le début de la location : 20 % de frais';
  const minutes = Math.floor(hours * 60);
  const before = Math.floor(minutes / 60) + ' h ' + String(minutes % 60).padStart(2, '0');
  return hours > 48
    ? before + ' avant le départ (plus de 48 h) : gratuit'
    : before + ' avant le départ (48 h ou moins) : 20 % de frais';
}

/** Vérification d'un permis : l'IA lit la photo, le service décide, l'agence consulte. */
export interface LicenceCheck {
  idVerification: number;
  /** null : le client lui-même, sinon le nom du conducteur supplémentaire. */
  conducteur: string | null;
  /** A_VERIFIER_MANUELLEMENT : anciennes lignes seulement. */
  statut: 'VALIDE' | 'REFUSE' | 'A_VERIFIER_MANUELLEMENT';
  motifs: string[];
  nomLu: string | null;
  dateExpirationLue: string | null;
  dateVerification: string;
}
export interface CarPhoto {
  idPhoto: number;
  moment: 'DEPART' | 'RETOUR';
  nomFichier: string;
  url: string;
}
export interface CarReport {
  statut: 'AUCUN_DOMMAGE' | 'DOMMAGES_DETECTES' | 'A_VERIFIER_MANUELLEMENT';
  remarque: string | null;
  dommages: {
    numero: number;
    type: string;
    gravite: string;
    emplacement: string | null;
    description: string | null;
    photoRetour: number | null;
    montant: number;
    ecarte: boolean;
  }[];
  montantDommages: number;
  caution: number;
  retenueCaution: number;
  cautionRestituee: number;
  resteAPayer: number;
}
export interface AssistantProposal {
  vehiculeId: number;
  dateDebut: string;
  dateFin: string;
  dureeJours: number;
  agenceRetraitId: number;
  agenceRetourId: number;
  prixJournalier: number;
  montantTotal: number;
}
export interface AssistantReply {
  conversationId: string;
  reponse: string;
  outilsUtilises: string[];
  proposition: AssistantProposal | null;
}

/** Estimation affichée par l'accueil : les deux dates comptent, remise à 7 et 14 jours. */
export function rentalEstimate(days: number, daily: number) {
  if (!(days > 0)) return 0;
  const percent = days >= 14 ? 90 : days >= 7 ? 95 : 100;
  return Math.round(days * daily * percent) / 100;
}
