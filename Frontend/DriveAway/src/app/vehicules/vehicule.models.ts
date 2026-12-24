export interface Category {
  idCategorie: number;
  nom: string;
  description: string;
  statut: boolean;
  imageUrl: string | null;
  nombreVehicules: number;
}
export interface Car {
  idVehicule: number;
  immatriculation: string;
  marque: string;
  modele: string;
  annee: number | null;
  kilometrage: number | null;
  statut: string;
  images: string[];
  categorie: Category;
}
export function photo(car: Car) {
  return (
    car.images?.find((url) => url.startsWith('/uploads/')) ||
    car.images?.find((url) => url.startsWith('https://')) ||
    ''
  );
}
