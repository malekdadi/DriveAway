import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable, map } from 'rxjs';
import {
  GarageDistance,
  Immobilisation,
  ImmobilisationRequest,
  Intervention,
  InterventionRequest,
  MaintenanceAlert,
  MaintenanceDashboard,
  MaintenancePlan,
  MaintenanceQuote,
  PageResponse,
  StatutImmobilisation,
  StatutIntervention,
  TcoVehicule,
  TypeIntervention,
  WeatherSnapshot,
} from './maintenance.models';

export interface BackendHealthHistory {
  vehiculeId: number;
  score: number;
  status: string;
  estimated: boolean;
  tco: number;
  lastIntervention: Intervention | null;
  interventions: Intervention[];
  immobilisations: Immobilisation[];
  alerts: MaintenanceAlert[];
}

export interface ClientMaintenanceRequest {
  id: number;
  vehicle: string;
  service: string;
  agency: string;
  preferredDate: string;
  details: string | null;
  createdAt: string;
  agenceId?: number | null;
  pointRetraitId?: number | null;
  pointRetrait?: string | null;
  vehiculeId?: number | null;
}

export interface CreateClientMaintenanceRequest {
  vehicle: string;
  service: string;
  agency: string;
  preferredDate: string;
  details: string;
  agenceId?: number | null;
  pointRetraitId?: number | null;
  pointRetrait?: string | null;
  vehiculeId?: number | null;
}

export interface OpenStreetMapGarage {
  id: number;
  nomGarage: string;
  adresse: string;
  lat: number;
  lon: number;
}

interface OpenStreetMapElement {
  id: number;
  lat?: number;
  lon?: number;
  center?: { lat: number; lon: number };
  tags?: Record<string, string>;
}

@Injectable({ providedIn: 'root' })
export class MaintenanceService {
  private readonly http = inject(HttpClient);
  private readonly baseUrl = '/api/maintenance';
  private readonly interventionsUrl = `${this.baseUrl}/interventions`;
  private readonly immobilisationsUrl = `${this.baseUrl}/immobilisations`;
  private readonly clientRequestsUrl = `${this.baseUrl}/client-requests`;

  listerDemandesClient(): Observable<ClientMaintenanceRequest[]> {
    return this.http.get<ClientMaintenanceRequest[]>(this.clientRequestsUrl, {
      timeout: 10000,
    });
  }

  creerDemandeClient(payload: CreateClientMaintenanceRequest): Observable<ClientMaintenanceRequest> {
    return this.http.post<ClientMaintenanceRequest>(this.clientRequestsUrl, payload, {
      timeout: 10000,
    });
  }

  // ── Dashboard, TCO & Garages ─────────────────────────────────────────────

  getDashboard(): Observable<MaintenanceDashboard> {
    return this.http.get<MaintenanceDashboard>(`${this.interventionsUrl}/dashboard`);
  }

  getTco(vehiculeId: number): Observable<TcoVehicule> {
    return this.http.get<TcoVehicule>(`${this.interventionsUrl}/tco/${vehiculeId}`);
  }

  getGaragesProches(): Observable<GarageDistance[]> {
    return this.http.get<GarageDistance[]>(`${this.interventionsUrl}/garages-proches`);
  }

  findNearbyOpenStreetMapGarages(lat: number, lon: number): Observable<OpenStreetMapGarage[]> {
    const query = [
      '[out:json][timeout:25];(',
      `nwr["shop"="car_repair"](around:15000,${lat},${lon});`,
      `nwr["amenity"="car_repair"](around:15000,${lat},${lon});`,
      `nwr["craft"="car_mechanic"](around:15000,${lat},${lon});`,
      ');out center tags;',
    ].join('');
    return this.http
      .get<{ elements: OpenStreetMapElement[] }>('https://overpass-api.de/api/interpreter', {
        params: { data: query },
        timeout: 30000,
      })
      .pipe(
        map(({ elements }) =>
          elements.flatMap((element) => {
            const elementLat = element.lat ?? element.center?.lat;
            const elementLon = element.lon ?? element.center?.lon;
            if (
              typeof elementLat !== 'number' ||
              !Number.isFinite(elementLat) ||
              typeof elementLon !== 'number' ||
              !Number.isFinite(elementLon)
            ) {
              return [];
            }
            const tags = element.tags ?? {};
            const street = [tags['addr:housenumber'], tags['addr:street']]
              .filter((part) => Boolean(part))
              .join(' ');
            const area = tags['addr:suburb'] ?? tags['addr:city'] ?? '';
            return [{
              id: element.id,
              nomGarage: tags['name']?.trim() || `Garage OpenStreetMap #${element.id}`,
              adresse: [street, area].filter((part) => Boolean(part)).join(', ') || 'Adresse non renseignée',
              lat: elementLat,
              lon: elementLon,
            }];
          }),
        ),
      );
  }

  listerVehiculeIds(): Observable<number[]> {
    return this.http
      .get<{ idVehicule: number }[]>('/api/vehicules')
      .pipe(
        map((vehicles) =>
          vehicles.map(({ idVehicule }) => {
            if (!Number.isSafeInteger(idVehicule) || idVehicule < 1) {
              throw new Error('Identifiant de véhicule invalide dans le catalogue.');
            }
            return idVehicule;
          }),
        ),
      );
  }

  // ── Interventions ────────────────────────────────────────────────────────

  listerInterventions(): Observable<Intervention[]> {
    return this.http.get<Intervention[]>(this.interventionsUrl);
  }

  rechercherInterventions(params: {
    vehiculeId?: number | null;
    statut?: StatutIntervention | '';
    type?: TypeIntervention | '';
    page?: number;
    size?: number;
  }): Observable<PageResponse<Intervention>> {
    let httpParams = new HttpParams()
      .set('page', String(params.page ?? 0))
      .set('size', String(params.size ?? 50));

    if (params.vehiculeId) httpParams = httpParams.set('vehiculeId', String(params.vehiculeId));
    if (params.statut) httpParams = httpParams.set('statut', params.statut);
    if (params.type) httpParams = httpParams.set('type', params.type);

    return this.http.get<PageResponse<Intervention>>(`${this.interventionsUrl}/recherche`, {
      params: httpParams,
    });
  }

  creerIntervention(payload: InterventionRequest): Observable<Intervention> {
    return this.http.post<Intervention>(this.interventionsUrl, payload);
  }

  mettreAJourIntervention(id: number, payload: Partial<InterventionRequest>): Observable<Intervention> {
    return this.http.patch<Intervention>(`${this.interventionsUrl}/${id}`, payload);
  }

  supprimerIntervention(id: number): Observable<void> {
    return this.http.delete<void>(`${this.interventionsUrl}/${id}`);
  }

  // ── Immobilisations ──────────────────────────────────────────────────────

  listerImmobilisations(): Observable<Immobilisation[]> {
    return this.http.get<Immobilisation[]>(this.immobilisationsUrl);
  }

  listerImmobilisationsParStatut(statut: StatutImmobilisation): Observable<Immobilisation[]> {
    return this.http.get<Immobilisation[]>(`${this.immobilisationsUrl}/statut/${statut}`);
  }

  creerImmobilisation(payload: ImmobilisationRequest): Observable<Immobilisation> {
    return this.http.post<Immobilisation>(this.immobilisationsUrl, payload);
  }

  leverImmobilisation(id: number): Observable<Immobilisation> {
    return this.http.patch<Immobilisation>(`${this.immobilisationsUrl}/${id}/lever`, {});
  }

  supprimerImmobilisation(id: number): Observable<void> {
    return this.http.delete<void>(`${this.immobilisationsUrl}/${id}`);
  }

  // ── Extensions avancées (AdvancedMaintenanceController) ─────────────────

  listerPlans(): Observable<MaintenancePlan[]> {
    return this.http.get<MaintenancePlan[]>(`${this.baseUrl}/plans`);
  }

  creerPlan(plan: Partial<MaintenancePlan>): Observable<MaintenancePlan> {
    return this.http.post<MaintenancePlan>(`${this.baseUrl}/plans`, plan);
  }

  supprimerPlan(id: number): Observable<void> {
    return this.http.delete<void>(`${this.baseUrl}/plans/${id}`);
  }

  listerAlertes(): Observable<MaintenanceAlert[]> {
    return this.http.get<MaintenanceAlert[]>(`${this.baseUrl}/alerts`);
  }

  scannerAlertes(): Observable<void> {
    return this.http.post<void>(`${this.baseUrl}/alerts/scan`, {});
  }

  resoudreAlerte(id: number): Observable<MaintenanceAlert> {
    return this.http.patch<MaintenanceAlert>(`${this.baseUrl}/alerts/${id}/resolve`, {});
  }

  getHealthHistory(vehiculeId: number): Observable<BackendHealthHistory> {
    return this.http.get<BackendHealthHistory>(`${this.baseUrl}/vehicles/${vehiculeId}/health-history`);
  }

  qrCodeUrl(vehiculeId: number): string {
    return `${this.baseUrl}/vehicles/${vehiculeId}/qr`;
  }

  repairOrderUrl(interventionId: number, format: 'pdf' | 'doc' | 'txt' | 'csv'): string {
    return `${this.baseUrl}/interventions/${interventionId}/repair-order.${format}`;
  }

  listerDevisParIntervention(interventionId: number): Observable<MaintenanceQuote[]> {
    return this.http.get<MaintenanceQuote[]>(`${this.interventionsUrl}/${interventionId}/quotes`);
  }

  creerDevis(interventionId: number, quote: Partial<MaintenanceQuote>): Observable<MaintenanceQuote> {
    return this.http.post<MaintenanceQuote>(`${this.interventionsUrl}/${interventionId}/quotes`, quote);
  }

  selectionnerDevis(quoteId: number): Observable<MaintenanceQuote> {
    return this.http.patch<MaintenanceQuote>(`${this.baseUrl}/quotes/${quoteId}/select`, {});
  }

  // ── API externes gratuites (Open-Meteo, OSRM, Nominatim) ─────────────────

  getMeteoTunis(): Observable<WeatherSnapshot> {
    const url =
      'https://api.open-meteo.com/v1/forecast?latitude=36.8065&longitude=10.1815&current=temperature_2m,precipitation,wind_speed_10m,relative_humidity_2m&timezone=Africa%2FTunis';
    return this.http
      .get<{
        current: {
          temperature_2m: number;
          precipitation: number;
          wind_speed_10m: number;
          relative_humidity_2m: number;
        };
      }>(url)
      .pipe(
        map(({ current }) => {
          const temp = current.temperature_2m;
          const rain = current.precipitation;
          const wind = current.wind_speed_10m;
          const humidity = current.relative_humidity_2m;

          let recommandation =
            'Conditions favorables à Tunis. Maintenez le planning d’entretien préventif habituel.';
          let niveau: 'ok' | 'warn' = 'ok';

          if (rain >= 1) {
            recommandation =
              'Pluie détectée à Tunis : vérifiez les essuie-glaces, la pression et l’usure des pneus avant chaque départ.';
            niveau = 'warn';
          } else if (temp >= 34) {
            recommandation =
              'Forte chaleur prévue : contrôlez la climatisation, la batterie et le liquide de refroidissement de la flotte.';
            niveau = 'warn';
          } else if (wind >= 40) {
            recommandation =
              'Vent soutenu : prévoyez une inspection rapide des joints, vitrages et attaches extérieures.';
            niveau = 'warn';
          }

          return {
            temperature: temp,
            precipitation: rain,
            windSpeed: wind,
            humidity,
            recommandation,
            niveau,
          };
        }),
      );
  }

  calculerItineraireOsrm(
    fromLat: number,
    fromLon: number,
    toLat: number,
    toLon: number,
  ): Observable<{ distanceKm: number; dureeMinutes: number }> {
    const url = `https://router.project-osrm.org/route/v1/driving/${fromLon},${fromLat};${toLon},${toLat}?overview=false`;
    return this.http
      .get<{ routes?: { distance: number; duration: number }[] }>(url)
      .pipe(
        map((res) => {
          const route = res.routes?.[0];
          if (!route) {
            throw new Error('Aucun itinéraire trouvé');
          }
          return {
            distanceKm: Math.round((route.distance / 1000) * 10) / 10,
            dureeMinutes: Math.max(1, Math.round(route.duration / 60)),
          };
        }),
      );
  }

  geocoderAdresseNominatim(adresse: string): Observable<{ lat: number; lon: number; label: string } | null> {
    const url = `https://nominatim.openstreetmap.org/search?format=json&limit=1&q=${encodeURIComponent(adresse)}`;
    return this.http
      .get<{ lat: string; lon: string; display_name: string }[]>(url)
      .pipe(
        map((items) => {
          if (!items.length) return null;
          return {
            lat: Number(items[0].lat),
            lon: Number(items[0].lon),
            label: items[0].display_name,
          };
        }),
      );
  }
}
