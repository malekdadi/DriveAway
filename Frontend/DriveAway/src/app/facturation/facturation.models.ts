export interface FactureInput {
  email: string;
  vehicule: string;
  jours?: number;
  depart?: string;
  retour?: string;
  cautionId?: number;
  reservationId?: number;
}

export interface Invoice {
  id: number;
  numero: string;
  email: string;
  modele: string;
  date: string;
  jours: number;
  prix: number;
  total: number;
  solde: number;
  emailStatut: string;
  copieCompte?: boolean;
  caution: number;
  cautionId: string | null;
  operations: number;
  depart: string | null;
  retour: string | null;
}

export interface Vehicle {
  id: string;
  modele: string;
  prix: number | null;
  image: string | null;
  immatriculation: string | null;
}

export interface Advance {
  id: number;
  modele: string;
  montant: number;
  date: string;
  factureId: number | null;
}

export interface Stats {
  factures: number;
  reglees: number;
  total: number;
  cautions: number;
  solde: number;
}
