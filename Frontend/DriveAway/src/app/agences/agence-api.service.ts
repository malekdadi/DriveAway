import {userMessage} from '../user-message';
import { HttpClient, HttpErrorResponse, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable, throwError } from 'rxjs';
import {
  AgenceFilterParams,
  AgenceHorairesPatch,
  AgenceProximiteResponse,
  AgenceRecommandationResponse,
  AgenceRequest,
  AgenceResponse,
  OuvertureResponse,
  PointRetraitParametresPatch,
  PointRetraitRequest,
  PointRetraitResponse,
  ProblemDetail,
  ReseauStatistiquesResponse,
  RetourAutoriseResponse,
  StatutAgence,
  TrajetAllerSimpleResponse,
  TypePointRetrait,
} from './agence.models';

@Injectable({ providedIn: 'root' })
export class AgenceApiService {
  private readonly http = inject(HttpClient, { optional: true });
  private readonly baseUrl = '/api/agences';

  get isHttpAvailable(): boolean {
    return this.http !== null;
  }

  private client(): HttpClient {
    if (!this.http) {
      throw new Error('HttpClient indisponible');
    }
    return this.http;
  }

  findAll(filters: AgenceFilterParams = {}): Observable<AgenceResponse[]> {
    let params = new HttpParams();
    if (filters.ville?.trim()) params = params.set('ville', filters.ville.trim());
    if (filters.nom?.trim()) params = params.set('nom', filters.nom.trim());
    if (filters.statut) params = params.set('statut', filters.statut);
    if (filters.ouvert24h !== undefined) params = params.set('ouvert24h', String(filters.ouvert24h));
    if (filters.ouverteMaintenant !== undefined) params = params.set('ouverteMaintenant', String(filters.ouverteMaintenant));
    if (filters.typePoint) params = params.set('typePoint', filters.typePoint);
    if (filters.retraitAutorise !== undefined) params = params.set('retraitAutorise', String(filters.retraitAutorise));
    if (filters.retourAutorise !== undefined) params = params.set('retourAutorise', String(filters.retourAutorise));
    if (filters.autreVilleAutorise !== undefined) params = params.set('autreVilleAutorise', String(filters.autreVilleAutorise));
    if (filters.sortBy) params = params.set('sortBy', filters.sortBy);
    if (filters.direction) params = params.set('direction', filters.direction);

    return this.client().get<AgenceResponse[]>(this.baseUrl, { params });
  }

  createAgence(request: AgenceRequest): Observable<AgenceResponse> {
    return this.client().post<AgenceResponse>(this.baseUrl, request);
  }

  updateAgence(id: number, request: AgenceRequest): Observable<AgenceResponse> {
    return this.client().put<AgenceResponse>(`${this.baseUrl}/${id}`, request);
  }

  deleteAgence(id: number): Observable<void> {
    return this.client().delete<void>(`${this.baseUrl}/${id}`);
  }

  updateHoraires(id: number, patch: AgenceHorairesPatch): Observable<AgenceResponse> {
    return this.client().patch<AgenceResponse>(`${this.baseUrl}/${id}/horaires`, patch);
  }

  updateStatut(id: number, statut: StatutAgence): Observable<AgenceResponse> {
    return this.client().patch<AgenceResponse>(`${this.baseUrl}/${id}/statut`, { statut });
  }

  verifierOuverture(id: number, dateHeure?: string): Observable<OuvertureResponse> {
    let params = new HttpParams();
    if (dateHeure) params = params.set('dateHeure', dateHeure);
    return this.client().get<OuvertureResponse>(`${this.baseUrl}/${id}/ouverture`, { params });
  }

  verifierRetourAutorise(id: number, autreVille = false): Observable<RetourAutoriseResponse> {
    const params = new HttpParams().set('autreVille', String(autreVille));
    return this.client().get<RetourAutoriseResponse>(`${this.baseUrl}/${id}/retour-autorise`, { params });
  }

  findProximite(latitude: number, longitude: number, rayonKm = 25, activeUniquement = true): Observable<AgenceProximiteResponse[]> {
    const params = new HttpParams()
      .set('latitude', String(latitude))
      .set('longitude', String(longitude))
      .set('rayonKm', String(rayonKm))
      .set('activeUniquement', String(activeUniquement));
    return this.client().get<AgenceProximiteResponse[]>(`${this.baseUrl}/proximite`, { params });
  }

  getStatistiques(): Observable<ReseauStatistiquesResponse> {
    return this.client().get<ReseauStatistiquesResponse>(`${this.baseUrl}/statistiques`);
  }

  calculerTrajet(departId: number, retourId: number): Observable<TrajetAllerSimpleResponse> {
    const params = new HttpParams()
      .set('departId', String(departId))
      .set('retourId', String(retourId));
    return this.client().get<TrajetAllerSimpleResponse>(`${this.baseUrl}/trajet`, { params });
  }

  recommanderAgences(options: {
    latitude?: number | null;
    longitude?: number | null;
    dateHeure?: string;
    autreVille?: boolean;
    typePoint?: TypePointRetrait | '';
    limit?: number;
  }): Observable<AgenceRecommandationResponse[]> {
    let params = new HttpParams().set('limit', String(options.limit ?? 3));
    if (options.latitude != null && options.longitude != null) {
      params = params
        .set('latitude', String(options.latitude))
        .set('longitude', String(options.longitude));
    }
    if (options.dateHeure) params = params.set('dateHeure', options.dateHeure);
    if (options.autreVille !== undefined) params = params.set('autreVille', String(options.autreVille));
    if (options.typePoint) params = params.set('typePoint', options.typePoint);
    return this.client().get<AgenceRecommandationResponse[]>(`${this.baseUrl}/recommandation`, {
      params,
    });
  }

  passPdfUrl(agenceId: number, pointId: number): string {
    return `${this.baseUrl}/${agenceId}/points/${pointId}/pass-pdf`;
  }

  createPoint(agenceId: number, request: PointRetraitRequest): Observable<PointRetraitResponse> {
    return this.client().post<PointRetraitResponse>(`${this.baseUrl}/${agenceId}/points`, request);
  }

  updatePoint(agenceId: number, pointId: number, request: PointRetraitRequest): Observable<PointRetraitResponse> {
    return this.client().put<PointRetraitResponse>(`${this.baseUrl}/${agenceId}/points/${pointId}`, request);
  }

  updatePointParametres(agenceId: number, pointId: number, patch: PointRetraitParametresPatch): Observable<PointRetraitResponse> {
    return this.client().patch<PointRetraitResponse>(`${this.baseUrl}/${agenceId}/points/${pointId}/parametres`, patch);
  }

  deletePoint(agenceId: number, pointId: number): Observable<void> {
    return this.client().delete<void>(`${this.baseUrl}/${agenceId}/points/${pointId}`);
  }

  extractProblem(error: unknown): ProblemDetail {
    if (error instanceof HttpErrorResponse) {
      if (error.error && typeof error.error === 'object' && ('detail' in error.error || 'title' in error.error)) {
        return {status:error.status,title:'Demande impossible',detail:userMessage(error.error.detail,'Vérifiez les informations saisies et réessayez.')};
      }
      if (error.status === 0 || error.status === 500 || error.status === 502 || error.status === 503 || error.status === 504) {
        return {
          status: 0,
          title: 'Service injoignable',
          detail: 'Les agences sont momentanément indisponibles. Réessayez dans un instant.',
        };
      }
      return { status: error.status, title: 'Demande impossible', detail: 'Vérifiez les informations saisies puis réessayez.' };
    }
    return { title: 'Erreur', detail: 'Une erreur inattendue est survenue.' };
  }

  unavailable(): Observable<never> {
    return throwError(() => new Error('Agences indisponibles'));
  }
}
