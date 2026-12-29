import {
  AfterViewInit,
  Component,
  ElementRef,
  OnDestroy,
  ViewChild,
  computed,
  effect,
  inject,
  input,
  signal,
} from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { catchError, exhaustMap, of, timer } from 'rxjs';
import { AgenceResponse } from './agence.models';
import { labelForPointType, photoForAgence, photoForPoint } from './agence-media';
import { Workspace } from '../workspace';
import { Feedback } from '../feedback';

interface Position {
  latitude: number;
  longitude: number;
}

interface Tracked extends Position {
  idVehicule: number;
  immatriculation?: string;
  marque: string;
  modele: string;
  statut?: string;
  vitesseKmh?: number;
  capDegres?: number;
  enMouvement?: boolean;
  trajet: string;
  routingMode: string;
  trail: number[][];
}

interface TrackingPayload {
  running?: boolean;
  movingCount?: number;
  modeDegrade: boolean;
  sourceService?: string;
  vehicules: Tracked[];
}

interface Fleet {
  modeDegrade: boolean;
  vehiculesDisponibles: { idVehicule: number; marque: string; modele: string }[];
}

// Minimal Leaflet runtime facade (loaded dynamically from CDN with zero npm lockfile impact)
interface LeafletLib {
  map(el: HTMLElement, opts?: Record<string, unknown>): any;
  tileLayer(url: string, opts?: Record<string, unknown>): any;
  layerGroup(): any;
  circleMarker(latlng: [number, number], opts?: Record<string, unknown>): any;
  marker(latlng: [number, number], opts?: Record<string, unknown>): any;
  divIcon(opts: Record<string, unknown>): any;
  polyline(latlngs: number[][], opts?: Record<string, unknown>): any;
  latLngBounds(points: [number, number][]): any;
}

let leafletLoader: Promise<LeafletLib | null> | null = null;

function loadLeaflet(): Promise<LeafletLib | null> {
  if (typeof window === 'undefined' || typeof document === 'undefined') {
    return Promise.resolve(null);
  }
  const win = window as unknown as { L?: LeafletLib };
  if (win.L) {
    return Promise.resolve(win.L);
  }
  if (leafletLoader) {
    return leafletLoader;
  }

  leafletLoader = new Promise<LeafletLib | null>((resolve) => {
    const injectCss = (href: string, id: string) => {
      if (!document.getElementById(id)) {
        const link = document.createElement('link');
        link.id = id;
        link.rel = 'stylesheet';
        link.href = href;
        document.head.appendChild(link);
      }
    };

    const loadScript = (src: string, fallbackSrc?: string) => {
      const script = document.createElement('script');
      script.src = src;
      script.async = true;
      script.onload = () => resolve((window as unknown as { L?: LeafletLib }).L ?? null);
      script.onerror = () => {
        if (fallbackSrc) {
          injectCss('https://cdn.jsdelivr.net/npm/leaflet@1.9.4/dist/leaflet.css', 'driveaway-leaflet-css-fb');
          loadScript(fallbackSrc);
        } else {
          resolve(null);
        }
      };
      document.head.appendChild(script);
    };

    injectCss('https://unpkg.com/leaflet@1.9.4/dist/leaflet.css', 'driveaway-leaflet-css');
    loadScript(
      'https://unpkg.com/leaflet@1.9.4/dist/leaflet.js',
      'https://cdn.jsdelivr.net/npm/leaflet@1.9.4/dist/leaflet.js',
    );
  });
  return leafletLoader;
}

@Component({
  selector: 'app-available-fleet',
  imports: [Feedback],
  template: ` <button class="mini" [disabled]="busy()" (click)="load()">Véhicules disponibles</button>
    <app-feedback [state]="this" />
    @if (fleet(); as f) {
      @if (f.modeDegrade) {
        <p>Données de secours</p>
      }
      @for (car of f.vehiculesDisponibles; track car.idVehicule) {
        <p>{{ car.marque }} {{ car.modele }}</p>
      } @empty {
        <p>Aucun véhicule disponible.</p>
      }
    }`,
})
export class AvailableFleet extends Workspace {
  id = input.required<number>();
  fleet = signal<Fleet | null>(null);
  load() {
    this.run(this.http.get<Fleet>('/api/agences/' + this.id() + '/vehicules-disponibles'), (f) =>
      this.fleet.set(f),
    );
  }
}

@Component({
  selector: 'app-agency-map',
  templateUrl: './agency-map.html',
  styles: [
    `
      :host {
        display: block;
        margin-bottom: 20px;
      }
      .map-wrap {
        position: relative;
        border-radius: 14px;
        overflow: hidden;
        border: 1px solid var(--line);
        background: var(--blue-tint);
      }
      .leaflet-host {
        width: 100%;
        height: 440px;
        z-index: 1;
      }
      .gps-strip {
        display: flex;
        flex-wrap: wrap;
        align-items: center;
        justify-content: space-between;
        gap: 10px;
        padding: 10px 14px;
        border-radius: 10px;
        border: 1px solid var(--line);
        font-size: 0.9rem;
      }
      .gps-legend {
        display: flex;
        flex-wrap: wrap;
        gap: 14px;
        font-size: 0.82rem;
        opacity: 0.9;
      }
      .dot {
        display: inline-block;
        width: 10px;
        height: 10px;
        border-radius: 50%;
        margin-right: 5px;
      }
      .dot.ag {
        background: #10b981;
      }
      .dot.pt {
        background: #38bdf8;
      }
      .dot.car {
        background: #e60026;
      }
      .dot.me {
        background: #2563eb;
      }
      svg {
        width: 100%;
        max-height: 370px;
        background: var(--blue-tint);
        border-radius: 12px;
      }
      text {
        font: 700 13px Manrope;
        fill: var(--ink);
      }
      .way {
        stroke: #ce0023;
        fill: none;
        stroke-width: 3;
      }
    `,
  ],
})
export class AgencyMap implements AfterViewInit, OnDestroy {
  @ViewChild('mapContainer') mapContainer?: ElementRef<HTMLDivElement>;

  agencies = input.required<AgenceResponse[]>();
  live = signal(false);
  degraded = signal(false);
  paused = signal(false);
  mapReady = signal(false);
  geoStatus = signal('');
  userPosition = signal<Position | null>(null);
  cars = signal<Tracked[]>([]);
  selected = signal<number | null>(null);

  focus = computed(() => this.cars().find((v) => v.idVehicule === this.selected()) ?? null);
  movingCount = computed(() => this.cars().filter((v) => v.enMouvement !== false).length);
  points = computed(() =>
    this.agencies().filter(
      (a): a is AgenceResponse & Position => a.latitude != null && a.longitude != null,
    ),
  );

  // Fallback equirectangular SVG projection (used in unit tests or offline environments)
  project = computed(() => {
    const v = this.focus();
    const pts: Position[] = v
      ? [v, ...v.trail.map(([latitude, longitude]) => ({ latitude, longitude }))]
      : [...this.points(), ...this.cars()];
    if (!pts.length) {
      return () => [325, 170];
    }
    const xs = pts.map((p) => p.longitude);
    const ys = pts.map((p) => p.latitude);
    const west = Math.min(...xs);
    const north = Math.max(...ys);
    const scale = Math.min(
      470 / Math.max(0.001, (Math.max(...xs) - west) * 0.82),
      270 / Math.max(0.001, north - Math.min(...ys)),
    );
    return (lat: number, lon: number) => [
      65 + (lon - west) * scale * 0.82,
      34 + (north - lat) * scale,
    ];
  });

  private L: LeafletLib | null = null;
  private map: any = null;
  private agencyLayer: any = null;
  private vehicleLayer: any = null;
  private userLayer: any = null;
  private initialBoundsFitted = false;
  private destroyed = false;

  constructor() {
    const http = inject(HttpClient);

    effect(() => {
      this.agencies();
      if (this.mapReady()) {
        this.renderAgencies();
      }
    });

    effect(() => {
      this.cars();
      this.selected();
      if (this.mapReady()) {
        this.renderVehicles();
      }
    });

    effect(() => {
      this.userPosition();
      if (this.mapReady()) {
        this.renderUserPosition();
      }
    });

    timer(100, 1500)
      .pipe(
        exhaustMap(() => {
          if (this.paused()) {
            return of(null);
          }
          return http
            .get<TrackingPayload>('/api/agences/carte/tracking?demo=true', { timeout: 8000 })
            .pipe(catchError(() => of(null)));
        }),
        takeUntilDestroyed(),
      )
      .subscribe((data) => {
        if (!data) {
          return;
        }
        this.degraded.set(!!data.modeDegrade);
        this.live.set(!data.modeDegrade && (data.vehicules?.length ?? 0) > 0);
        this.cars.set(data.vehicules ?? []);
      });
  }

  async ngAfterViewInit(): Promise<void> {
    if (typeof navigator !== 'undefined' && /jsdom/i.test(navigator.userAgent)) {
      return;
    }
    const L = await loadLeaflet();
    if (!L || this.destroyed || !this.mapContainer?.nativeElement) {
      return;
    }
    this.L = L;
    this.map = L.map(this.mapContainer.nativeElement, {
      center: [35.8, 10.1],
      zoom: 7,
      zoomControl: true,
    });

    L.tileLayer('https://tile.openstreetmap.org/{z}/{x}/{y}.png', {
      maxZoom: 19,
      attribution: '&copy; OpenStreetMap contributors · DriveAway GPS',
    }).addTo(this.map);

    this.agencyLayer = L.layerGroup().addTo(this.map);
    this.vehicleLayer = L.layerGroup().addTo(this.map);
    this.userLayer = L.layerGroup().addTo(this.map);
    this.mapReady.set(true);

    setTimeout(() => {
      if (this.destroyed || !this.map) {
        return;
      }
      this.map.invalidateSize();
      this.initialBoundsFitted = false;
      this.renderAgencies();
      this.renderVehicles();
      this.renderUserPosition();
    }, 60);
  }

  ngOnDestroy(): void {
    this.destroyed = true;
    if (this.map) {
      this.map.remove();
      this.map = null;
    }
  }

  trail(car: Tracked): string {
    return car.trail.map(([lat, lon]) => this.project()(lat, lon).join(',')).join(' ');
  }

  selectAll(): void {
    this.selected.set(null);
    this.fitAllBounds();
  }

  selectVehicle(id: number): void {
    this.selected.set(id);
    const target = this.cars().find((v) => v.idVehicule === id);
    if (this.map && target) {
      this.map.setView([target.latitude, target.longitude], 13, { animate: true });
    }
  }

  togglePause(): void {
    this.paused.update((v) => !v);
  }

  locateMe(): void {
    if (typeof navigator === 'undefined' || !navigator.geolocation) {
      this.geoStatus.set('Géolocalisation non supportée par ce navigateur.');
      return;
    }
    this.geoStatus.set('Localisation GPS en cours…');
    navigator.geolocation.getCurrentPosition(
      (pos) => {
        const lat = pos.coords.latitude;
        const lon = pos.coords.longitude;
        this.userPosition.set({ latitude: lat, longitude: lon });
        const nearest = this.findNearestAgency(lat, lon);
        this.geoStatus.set(
          nearest
            ? `Votre position GPS (${lat.toFixed(4)}, ${lon.toFixed(4)}) · Agence la plus proche : ${nearest.nom} (${nearest.km.toFixed(1)} km)`
            : `Votre position GPS : ${lat.toFixed(4)}, ${lon.toFixed(4)}`,
        );
        if (this.map) {
          this.map.setView([lat, lon], 12, { animate: true });
        }
      },
      () => {
        this.geoStatus.set('Accès GPS refusé — autorisez la localisation dans votre navigateur.');
      },
      { enableHighAccuracy: true, timeout: 7000 },
    );
  }

  private renderAgencies(): void {
    if (!this.L || !this.agencyLayer) {
      return;
    }
    this.agencyLayer.clearLayers();
    const boundsPoints: [number, number][] = [];

    for (const a of this.points()) {
      const color = a.statut === 'ACTIVE' ? '#10b981' : '#f59e0b';
      const marker = this.L.circleMarker([a.latitude, a.longitude], {
        radius: 8,
        color: '#ffffff',
        weight: 2,
        fillColor: color,
        fillOpacity: 0.95,
      });
      const agImg = photoForAgence(a);
      marker.bindPopup(
        `<div style="width:210px">` +
          `<img src="${agImg}" alt="${this.escape(a.nom)}" style="width:100%;height:105px;object-fit:cover;border-radius:6px;margin-bottom:6px;display:block"/>` +
          `<strong>${this.escape(a.nom)}</strong><br/>` +
          `${this.escape(a.ville)} · ${this.escape(a.adresse)}<br/>` +
          `Statut : <b>${this.escape(a.statut)}</b> · ${a.nombrePointsRetrait} point(s)<br/>` +
          `Tél : ${this.escape(a.telephone)}</div>`,
      );
      marker.addTo(this.agencyLayer);
      boundsPoints.push([a.latitude, a.longitude]);

      for (const pt of a.pointsRetrait ?? []) {
        if (pt.latitude != null && pt.longitude != null) {
          const ptMarker = this.L.circleMarker([pt.latitude, pt.longitude], {
            radius: 5,
            color: '#0f172a',
            weight: 1.5,
            fillColor: pt.actif ? '#38bdf8' : '#94a3b8',
            fillOpacity: 0.9,
          });
          const ptImg = photoForPoint(pt);
          ptMarker.bindPopup(
            `<div style="width:210px">` +
              `<img src="${ptImg}" alt="${this.escape(pt.nom)}" style="width:100%;height:100px;object-fit:cover;border-radius:6px;margin-bottom:6px;display:block"/>` +
              `<strong>${this.escape(pt.nom)}</strong><br/>` +
              `${this.escape(labelForPointType(pt.typePoint))} · ${pt.capaciteMax} places<br/>` +
              `${this.escape(pt.adresse)}</div>`,
          );
          ptMarker.addTo(this.agencyLayer);
        }
      }
    }

    if (!this.initialBoundsFitted && boundsPoints.length > 0 && this.map) {
      this.initialBoundsFitted = true;
      this.map.fitBounds(this.L.latLngBounds(boundsPoints), { padding: [30, 30] });
    }
  }

  private renderVehicles(): void {
    if (!this.L || !this.vehicleLayer) {
      return;
    }
    this.vehicleLayer.clearLayers();
    const focusedId = this.selected();

    for (const v of this.cars()) {
      if (focusedId !== null && v.idVehicule !== focusedId) {
        continue;
      }
      if (v.trail && v.trail.length > 1) {
        this.L.polyline(v.trail, {
          color: '#e60026',
          weight: focusedId === v.idVehicule ? 4 : 2.5,
          opacity: 0.85,
        }).addTo(this.vehicleLayer);
      }

      const bearing = v.capDegres ?? 0;
      const carIcon = this.L.divIcon({
        className: 'da-car-pin',
        html:
          `<div style="width:26px;height:26px;border-radius:50%;background:#e60026;border:2px solid #fff;` +
          `box-shadow:0 2px 8px rgba(0,0,0,.45);display:flex;align-items:center;justify-content:center;` +
          `color:#fff;font-size:12px;font-weight:700;transform:rotate(${bearing}deg)">▲</div>`,
        iconSize: [26, 26],
        iconAnchor: [13, 13],
      });

      const marker = this.L.marker([v.latitude, v.longitude], { icon: carIcon });
      marker.bindPopup(
        `<strong>${this.escape(v.marque)} ${this.escape(v.modele)}</strong>` +
          (v.immatriculation ? ` (${this.escape(v.immatriculation)})` : '') +
          `<br/>Trajet : ${this.escape(v.trajet)}<br/>` +
          `Vitesse : <b>${v.vitesseKmh ?? 0} km/h</b> · Mode : ${this.escape(v.routingMode)}`,
      );
      marker.on('click', () => this.selected.set(v.idVehicule));
      marker.addTo(this.vehicleLayer);

      if (focusedId === v.idVehicule && this.map) {
        this.map.panTo([v.latitude, v.longitude], { animate: true });
      }
    }
  }

  private renderUserPosition(): void {
    if (!this.L || !this.userLayer) {
      return;
    }
    this.userLayer.clearLayers();
    const pos = this.userPosition();
    if (!pos) {
      return;
    }
    this.L.circleMarker([pos.latitude, pos.longitude], {
      radius: 9,
      color: '#ffffff',
      weight: 3,
      fillColor: '#2563eb',
      fillOpacity: 1,
    })
      .bindPopup('<strong>Votre position GPS</strong>')
      .addTo(this.userLayer);
  }

  private fitAllBounds(): void {
    if (!this.L || !this.map) {
      return;
    }
    const pts: [number, number][] = [
      ...this.points().map((a): [number, number] => [a.latitude, a.longitude]),
      ...this.cars().map((v): [number, number] => [v.latitude, v.longitude]),
    ];
    if (pts.length > 0) {
      this.map.fitBounds(this.L.latLngBounds(pts), { padding: [30, 30] });
    }
  }

  private findNearestAgency(lat: number, lon: number): { nom: string; km: number } | null {
    let best: { nom: string; km: number } | null = null;
    for (const a of this.points()) {
      const km = this.haversineKm(lat, lon, a.latitude, a.longitude);
      if (!best || km < best.km) {
        best = { nom: a.nom, km };
      }
    }
    return best;
  }

  private haversineKm(lat1: number, lon1: number, lat2: number, lon2: number): number {
    const r = 6371;
    const dLat = ((lat2 - lat1) * Math.PI) / 180;
    const dLon = ((lon2 - lon1) * Math.PI) / 180;
    const a =
      Math.sin(dLat / 2) ** 2 +
      Math.cos((lat1 * Math.PI) / 180) *
        Math.cos((lat2 * Math.PI) / 180) *
        Math.sin(dLon / 2) ** 2;
    return 2 * r * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
  }

  private escape(value: string): string {
    return value
      .replaceAll('&', '&amp;')
      .replaceAll('<', '&lt;')
      .replaceAll('>', '&gt;')
      .replaceAll('"', '&quot;');
  }
}
