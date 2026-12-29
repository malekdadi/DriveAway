import { AgenceResponse, PointRetraitResponse, TypePointRetrait } from './agence.models';

function slugify(value: string | null | undefined): string {
  return (value ?? '')
    .normalize('NFD')
    .replace(/[\u0300-\u036f]/g, '')
    .toLowerCase()
    .replace(/[^a-z0-9]+/g, '-')
    .replace(/^-+|-+$/g, '');
}

const AGENCY_PHOTOS: Record<string, string> = {
  'tunis-carthage': 'media/agences/tunis-carthage.jpg',
  'la-marsa': 'media/agences/la-marsa.jpg',
  sousse: 'media/agences/sousse.jpg',
  'sfax-centre': 'media/agences/sfax-centre.jpg',
  'hammamet-nord': 'media/agences/hammamet-nord.jpg',
  'monastir-habib-bourguiba': 'media/agences/monastir-habib-bourguiba.jpg',
  'djerba-houmt-souk': 'media/agences/djerba-houmt-souk.jpg',
  'bizerte-corniche': 'media/agences/bizerte-corniche.jpg',
  'nabeul-centre': 'media/agences/nabeul-centre.jpg',
  'tozeur-oasis': 'media/agences/tozeur-oasis.jpg',
  'gabes-maritime': 'media/agences/gabes-maritime.jpg',
  'kairouan-medina': 'media/agences/kairouan-medina.jpg',
};

const CITY_FALLBACKS: Record<string, string> = {
  tunis: 'media/tunis.jpg',
  sousse: 'media/agences/sousse.jpg',
  sfax: 'media/agences/sfax-centre.jpg',
  hammamet: 'media/agences/hammamet-nord.jpg',
  monastir: 'media/agences/monastir-habib-bourguiba.jpg',
  djerba: 'media/agences/djerba-houmt-souk.jpg',
  bizerte: 'media/agences/bizerte-corniche.jpg',
  nabeul: 'media/agences/nabeul-centre.jpg',
  tozeur: 'media/agences/tozeur-oasis.jpg',
  gabes: 'media/agences/gabes-maritime.jpg',
  kairouan: 'media/agences/kairouan-medina.jpg',
};

const POINT_PHOTOS: Record<string, string> = {
  'terminal-1-hall-arrivees': 'media/points/terminal-1-hall-arrivees.jpg',
  'terminal-1': 'media/points/terminal-1-hall-arrivees.jpg',
  'parking-express-p2': 'media/points/parking-express-p2.jpg',
  'agence-corniche-la-marsa': 'media/points/agence-corniche-la-marsa.jpg',
  'relais-les-berges-du-lac-2': 'media/points/relais-berges-du-lac-2.jpg',
  'corniche-boujaafar': 'media/points/corniche-boujaafar.jpg',
  'marina-port-el-kantaoui': 'media/points/marina-port-el-kantaoui.jpg',
  'gare-sncft-sfax': 'media/points/gare-sncft-sfax.jpg',
  'relais-hotel-mrezga': 'media/points/relais-hotel-mrezga.jpg',
  'aeroport-monastir-terminal': 'media/points/aeroport-monastir-terminal.jpg',
  'marina-cap-monastir': 'media/points/marina-cap-monastir.jpg',
  'aeroport-djerba-zarzis': 'media/points/aeroport-djerba-zarzis.jpg',
  'relais-zone-midoun': 'media/points/relais-zone-midoun.jpg',
  'vieux-port-bizerte': 'media/points/vieux-port-bizerte.jpg',
  'gare-sncft-bizerte': 'media/points/gare-sncft-bizerte.jpg',
  'station-centre-nabeul': 'media/points/station-centre-nabeul.jpg',
  'aeroport-tozeur-nefta': 'media/points/aeroport-tozeur-nefta.jpg',
  'relais-palmeraie-tozeur': 'media/points/relais-palmeraie-tozeur.jpg',
  'gare-sncft-gabes': 'media/points/gare-sncft-gabes.jpg',
};

const POINT_TYPE_META: Record<
  TypePointRetrait,
  { label: string; icon: string; fallbackPhoto: string }
> = {
  AEROPORT: {
    label: 'Aéroport',
    icon: 'flight',
    fallbackPhoto: 'media/points/terminal-1-hall-arrivees.jpg',
  },
  CENTRE_VILLE: {
    label: 'Centre-ville',
    icon: 'location_city',
    fallbackPhoto: 'media/points/agence-corniche-la-marsa.jpg',
  },
  PORT: {
    label: 'Port & Marina',
    icon: 'directions_boat',
    fallbackPhoto: 'media/points/marina-port-el-kantaoui.jpg',
  },
  GARE: {
    label: 'Gare SNCFT',
    icon: 'train',
    fallbackPhoto: 'media/points/gare-sncft-bizerte.jpg',
  },
  HOTEL: {
    label: 'Relais Hôtel',
    icon: 'hotel',
    fallbackPhoto: 'media/points/relais-hotel-mrezga.jpg',
  },
};

export function photoForAgence(agence: Pick<AgenceResponse, 'nom' | 'ville'>): string {
  const byName = AGENCY_PHOTOS[slugify(agence.nom)];
  if (byName) return byName;
  const byCity = CITY_FALLBACKS[slugify(agence.ville)];
  return byCity ?? 'media/tunis.jpg';
}

export function photoForPoint(
  point: Pick<PointRetraitResponse, 'nom' | 'typePoint'>,
): string {
  const byName = POINT_PHOTOS[slugify(point.nom)];
  if (byName) return byName;
  return POINT_TYPE_META[point.typePoint]?.fallbackPhoto ?? 'media/tunis.jpg';
}

export function labelForPointType(type: TypePointRetrait): string {
  return POINT_TYPE_META[type]?.label ?? type;
}

export function iconForPointType(type: TypePointRetrait): string {
  return POINT_TYPE_META[type]?.icon ?? 'location_on';
}
