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

export function modelKey(car: Car) {
  const name = (car.marque + car.modele).toLowerCase().replace(/[^a-z0-9]/g, '');
  const models: Record<string, string | undefined> = {
    renaultclio: 'clio',
    peugeot3008: '3008',
    volkswagengolf: 'golf',
    mercedeseclass: 'classe-e',
    mercedesbenzclassee: 'classe-e',
    bmwx5: 'x5',
    porschemacan: 'macan',
    rangeroversport: 'range-rover',
  };
  return models[name] ?? '';
}
export function photo(car: Car) {
  const key = modelKey(car);
  return key
    ? 'media/fleet/' + key + '.jpg'
    : car.images?.find((url) => url.startsWith('/uploads/')) || '';
}
