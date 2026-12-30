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
  prixJournalier?: number | null;
  statut: string;
  images: string[];
  categorie: Category;
  idAgence?: number | null;
  idPointRetrait?: number | null;
}

const CATALOGUE_RATES: Record<string, number> = {
  clio: 145,
  '3008': 285,
  golf: 215,
  'classe-e': 490,
  x5: 690,
  macan: 850,
  'range-rover': 990,
};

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
export function rateOf(car: Car): number | null {
  if (car.prixJournalier != null && car.prixJournalier > 0) {
    return car.prixJournalier;
  }
  const key = modelKey(car);
  return key && CATALOGUE_RATES[key] ? CATALOGUE_RATES[key] : null;
}

export function photo(car: Car): string {
  const uploaded = car.images?.find(
    (url) => typeof url === 'string' && url.startsWith('/uploads/'),
  );
  if (uploaded) {
    return uploaded;
  }
  const key = modelKey(car);
  return key ? 'media/fleet/' + key + '.jpg' : '';
}

export function allPhotos(car: Car): string[] {
  const list = (car.images ?? []).filter(
    (url) => typeof url === 'string' && url.startsWith('/uploads/'),
  );
  const key = modelKey(car);
  if (key) {
    const local = 'media/fleet/' + key + '.jpg';
    if (!list.includes(local)) {
      list.push(local);
    }
  }
  return list;
}

export function categoryPhoto(category?: Partial<Category> | null): string {
  const url = category?.imageUrl;
  return typeof url === 'string' && url.startsWith('/uploads/') ? url : '';
}
