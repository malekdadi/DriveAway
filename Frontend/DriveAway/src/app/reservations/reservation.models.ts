export interface Reservation {
  idReservation: number;
  clientId: number;
  vehiculeId: number;
  agenceRetraitId: number;
  agenceRetourId: number;
  dateDebut: string;
  dateFin: string;
  prixJournalier: number;
  montantEstime: number;
  statut: string;
}
export interface Contract {
  idContrat: number;
  numeroContrat: string;
  reservationId: number;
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
export const base = '/api/reservations';

// ReservationService counts both dates. Prices in the billing catalogue are whole dinars.
export function rentalEstimate(days: number, daily: number) {
  if (!(days > 0)) return 0;
  const percent = days >= 14 ? 90 : days >= 7 ? 95 : 100;
  return Math.round(days * daily * percent) / 100;
}
