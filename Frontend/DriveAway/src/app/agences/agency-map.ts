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
  output,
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
  circle(latlng: [number, number], opts?: Record<string, unknown>): any;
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
      .map-wrap.picking .leaflet-host {
        cursor: crosshair;
      }
      .geo-search {
        display: flex;
        flex-wrap: wrap;
        gap: 8px;
        align-items: center;
      }
      .geo-search input {
        flex: 1 1 240px;
        min-height: 36px;
        padding: 6px 11px;
        border: 1px solid var(--line);
        border-radius: 7px;
        background: var(--paper);
        color: var(--ink);
        font-size: 0.84rem;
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
  routeTrace = input<number[][] | null>(null);
  routeLabel = input<string>('');
  userLocated = output<Position>();
  live = signal(false);
  degraded = signal(false);
  paused = signal(false);
  locating = signal(false);
  searching = signal(false);
  pickMode = signal(false);
  mapReady = signal(false);
  geoStatus = signal('');
  geoBlocked = signal(false);
  userPosition = signal<
    (Position & { source?: string; accuracy?: number; placeName?: string; openPopup?: boolean }) | null
  >(null);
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
  private routeLayer: any = null;
  private initialBoundsFitted = false;
  private destroyed = false;
  private readonly storageKey = 'driveaway.userPos.v2';
  private geoWatchId: number | null = null;
  private geoRefineTimer: ReturnType<typeof setTimeout> | null = null;
  private geoPermStatus: PermissionStatus | null = null;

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
      this.agencies();
      this.userPosition();
      if (this.mapReady()) {
        this.renderUserPosition();
      }
    });

    effect(() => {
      this.routeTrace();
      this.routeLabel();
      if (this.mapReady()) {
        this.renderSimulatedRoute();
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
    this.routeLayer = L.layerGroup().addTo(this.map);
    this.vehicleLayer = L.layerGroup().addTo(this.map);
    this.userLayer = L.layerGroup().addTo(this.map);

    this.map.on('click', (ev: { latlng?: { lat: number; lng: number } }) => {
      if (!this.pickMode() || !ev?.latlng) {
        return;
      }
      this.pickMode.set(false);
      this.applyUserPosition(ev.latlng.lat, ev.latlng.lng, 'Position choisie sur la carte');
    });

    this.mapReady.set(true);

    setTimeout(() => {
      if (this.destroyed || !this.map) {
        return;
      }
      this.map.invalidateSize();
      if (!this.userPosition()) {
        this.initialBoundsFitted = false;
      }
      this.renderAgencies();
      this.renderSimulatedRoute();
      this.renderVehicles();
      this.renderUserPosition();
      void this.autoLocateOnLoad();
    }, 60);
  }

  ngOnDestroy(): void {
    this.destroyed = true;
    this.stopGpsWatch();
    if (this.geoPermStatus) {
      this.geoPermStatus.onchange = null;
      this.geoPermStatus = null;
    }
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

  togglePickMode(): void {
    const next = !this.pickMode();
    this.pickMode.set(next);
    if (next) {
      this.selected.set(null);
      this.geoStatus.set('Cliquez n’importe où sur la carte pour placer votre position GPS.');
    } else if (!this.userPosition()) {
      this.geoStatus.set('');
    }
  }

  locateMe(): void {
    this.selected.set(null);
    this.pickMode.set(false);
    this.geoBlocked.set(false);
    this.startLiveGpsFix(true);
  }

  focusNearestAgencyRoute(): void {
    const pos = this.userPosition();
    if (!pos || !this.map || !this.L) return;
    const nearest = this.findNearestAgency(pos.latitude, pos.longitude);
    if (nearest) {
      this.map.fitBounds(
        this.L.latLngBounds([
          [pos.latitude, pos.longitude],
          [nearest.latitude, nearest.longitude],
        ]),
        { padding: [65, 65], maxZoom: 13, animate: true },
      );
    }
  }

  private startLiveGpsFix(focusMap: boolean): void {
    this.stopGpsWatch();
    this.locating.set(true);
    this.geoStatus.set(
      'Localisation GPS haute précision en cours… (autorisez la localisation dans votre navigateur si demandé)',
    );

    if (typeof navigator === 'undefined' || !navigator.geolocation) {
      this.locating.set(false);
      this.geoStatus.set(
        'GPS non supporté par ce navigateur — recherchez votre quartier ci-dessous ou cliquez « Placer sur la carte ».',
      );
      return;
    }

    let bestAccuracy = Number.POSITIVE_INFINITY;
    let receivedAny = false;

    const finishWatch = () => {
      this.stopGpsWatch();
      this.locating.set(false);
    };

    const handlePosition = (pos: GeolocationPosition) => {
      if (this.destroyed) return;
      const acc = Math.round(pos.coords.accuracy ?? 0);
      const effectiveAcc = acc > 0 ? acc : 500;
      if (receivedAny && effectiveAcc >= bestAccuracy) {
        return;
      }
      receivedAny = true;
      bestAccuracy = effectiveAcc;
      this.geoBlocked.set(false);
      const label = acc > 0 ? `Position GPS réelle (±${acc} m)` : 'Position GPS réelle';
      this.applyUserPosition(pos.coords.latitude, pos.coords.longitude, label, focusMap, acc);
      void this.enrichPlaceName(pos.coords.latitude, pos.coords.longitude);

      // Stop watching as soon as we have a sharp street/neighborhood lock (<= 250 m)
      if (effectiveAcc <= 250) {
        finishWatch();
      }
    };

    const handleError = (err: GeolocationPositionError) => {
      if (this.destroyed) return;
      if (receivedAny) {
        finishWatch();
        return;
      }
      if (err?.code === 1) {
        finishWatch();
        this.geoBlocked.set(true);
        this.geoStatus.set(
          'Localisation bloquée par votre navigateur : cliquez sur l’icône à gauche de l’adresse (localhost:4200) → Localisation → Autoriser, ou recherchez votre quartier ci-dessous.',
        );
        return;
      }
      // Retry once with standard OS/Wi-Fi accuracy if high-accuracy hardware GPS timed out
      finishWatch();
      this.locating.set(true);
      navigator.geolocation.getCurrentPosition(
        (pos) => {
          this.locating.set(false);
          handlePosition(pos);
        },
        (err2) => {
          this.locating.set(false);
          if (err2?.code === 1) {
            this.geoBlocked.set(true);
            this.geoStatus.set(
              'Localisation bloquée par votre navigateur : cliquez sur l’icône à gauche de l’adresse (localhost:4200) → Localisation → Autoriser.',
            );
          } else {
            this.geoStatus.set(
              'Signal GPS indisponible — vérifiez que la Localisation Windows est activée, ou recherchez votre quartier ci-dessous (ex : Radès).',
            );
          }
        },
        { enableHighAccuracy: false, timeout: 7000, maximumAge: 30000 },
      );
    };

    // Use watchPosition so Chrome/Windows refines from any coarse initial fix to exact ±150m Wi-Fi/GPS fix
    if (typeof navigator.geolocation.watchPosition === 'function') {
      this.geoWatchId = navigator.geolocation.watchPosition(handlePosition, handleError, {
        enableHighAccuracy: true,
        timeout: 10000,
        maximumAge: 0,
      });
      this.geoRefineTimer = setTimeout(() => {
        if (receivedAny) {
          finishWatch();
        }
      }, 6000);
    } else {
      navigator.geolocation.getCurrentPosition(
        (pos) => {
          this.locating.set(false);
          handlePosition(pos);
        },
        handleError,
        { enableHighAccuracy: true, timeout: 10000, maximumAge: 0 },
      );
    }
  }

  private stopGpsWatch(): void {
    if (this.geoRefineTimer !== null) {
      clearTimeout(this.geoRefineTimer);
      this.geoRefineTimer = null;
    }
    if (this.geoWatchId !== null && typeof navigator !== 'undefined' && navigator.geolocation) {
      navigator.geolocation.clearWatch(this.geoWatchId);
      this.geoWatchId = null;
    }
  }

  private async enrichPlaceName(lat: number, lon: number): Promise<void> {
    try {
      const url =
        `https://nominatim.openstreetmap.org/reverse?format=json&accept-language=fr` +
        `&lat=${encodeURIComponent(lat.toFixed(5))}&lon=${encodeURIComponent(lon.toFixed(5))}`;
      const res = await fetch(url);
      if (!res.ok || this.destroyed) return;
      const data = (await res.json()) as {
        address?: Record<string, string>;
        display_name?: string;
      };
      const addr = data.address ?? {};
      const parts = [
        addr['neighbourhood'] || addr['suburb'] || addr['quarter'] || addr['road'],
        addr['town'] || addr['city'] || addr['village'] || addr['municipality'],
      ].filter(Boolean);
      const place = parts.length > 0 ? parts.join(', ') : (data.display_name ?? '').split(',').slice(0, 2).join(', ');
      if (!place || this.destroyed) return;

      const cur = this.userPosition();
      if (!cur || Math.abs(cur.latitude - lat) > 0.002 || Math.abs(cur.longitude - lon) > 0.002) {
        return;
      }
      const accLabel = cur.accuracy ? ` (±${cur.accuracy} m)` : '';
      const updatedSource = `${place}${accLabel}`;
      this.userPosition.set({ ...cur, source: updatedSource, placeName: place });
      try {
        localStorage.setItem(
          this.storageKey,
          JSON.stringify({
            latitude: cur.latitude,
            longitude: cur.longitude,
            source: updatedSource,
            accuracy: cur.accuracy,
          }),
        );
      } catch {
        // ignore
      }
      const nearest = this.findNearestAgency(cur.latitude, cur.longitude);
      this.geoStatus.set(
        nearest
          ? `Position GPS exacte : ${updatedSource} · Agence la plus proche : ${nearest.nom} (${nearest.km.toFixed(1)} km)`
          : `Position GPS exacte : ${updatedSource}`,
      );
      this.renderUserPosition();
    } catch {
      // Reverse geocoding is best-effort
    }
  }

  async searchAddress(rawQuery: string): Promise<void> {
    const query = rawQuery.trim();
    if (!query) {
      this.geoStatus.set('Saisissez une ville, un quartier ou une adresse en Tunisie (ex : Radès, Lac 2, Sousse).');
      return;
    }
    this.searching.set(true);
    this.selected.set(null);
    this.pickMode.set(false);
    this.geoStatus.set(`Recherche de « ${query} » sur OpenStreetMap…`);

    try {
      // 1) Free OpenStreetMap Nominatim (Tunisia scoped, French labels, zero API key)
      const nomUrl =
        'https://nominatim.openstreetmap.org/search?format=json&countrycodes=tn&accept-language=fr&limit=3&q=' +
        encodeURIComponent(query);
      const nomRes = await fetch(nomUrl);
      if (nomRes.ok) {
        const rows = (await nomRes.json()) as Array<{
          lat: string;
          lon: string;
          display_name?: string;
        }>;
        const hit = rows[0];
        if (hit && Number.isFinite(Number(hit.lat)) && Number.isFinite(Number(hit.lon))) {
          const shortName = (hit.display_name ?? query).split(',').slice(0, 2).join(', ');
          this.searching.set(false);
          this.applyUserPosition(Number(hit.lat), Number(hit.lon), shortName, true);
          return;
        }
      }

      // 2) Fallback: free Komoot Photon OSM geocoder biased toward Tunisia
      const phUrl =
        'https://photon.komoot.io/api/?limit=3&lat=36.8&lon=10.18&q=' +
        encodeURIComponent(`${query} Tunisia`);
      const phRes = await fetch(phUrl);
      if (phRes.ok) {
        const data = (await phRes.json()) as {
          features?: Array<{
            geometry?: { coordinates?: [number, number] };
            properties?: { name?: string; city?: string; state?: string };
          }>;
        };
        const feat = data.features?.[0];
        const coords = feat?.geometry?.coordinates;
        if (coords && Number.isFinite(coords[0]) && Number.isFinite(coords[1])) {
          const parts = [feat?.properties?.name, feat?.properties?.city ?? feat?.properties?.state]
            .filter(Boolean)
            .join(', ');
          this.searching.set(false);
          this.applyUserPosition(coords[1], coords[0], parts || query, true);
          return;
        }
      }

      this.searching.set(false);
      this.geoStatus.set(
        `Lieu « ${query} » introuvable. Essayez un nom de ville/quartier (ex : Radès, Ariana, Sousse) ou cliquez « Placer sur la carte ».`,
      );
    } catch {
      this.searching.set(false);
      this.geoStatus.set(
        'Service de recherche temporairement inaccessible — cliquez « Placer sur la carte » pour poser votre position.',
      );
    }
  }

  clearUserPosition(): void {
    this.userPosition.set(null);
    this.geoStatus.set('');
    try {
      localStorage.removeItem(this.storageKey);
    } catch {
      // ignore storage errors
    }
    this.renderUserPosition();
  }

  private async autoLocateOnLoad(): Promise<void> {
    if (this.destroyed) return;

    // 1) Restore last exact v2 position saved by the user
    try {
      const saved = localStorage.getItem(this.storageKey);
      if (saved) {
        const parsed = JSON.parse(saved) as {
          latitude?: number;
          longitude?: number;
          source?: string;
          accuracy?: number;
        };
        if (Number.isFinite(parsed.latitude) && Number.isFinite(parsed.longitude)) {
          this.applyUserPosition(
            parsed.latitude!,
            parsed.longitude!,
            parsed.source || 'Ma position enregistrée',
            false,
            parsed.accuracy,
          );
        }
      }
    } catch {
      // ignore invalid storage
    }

    // 2) Auto-locate immediately via real browser GPS (when granted or prompt) + react if user unlocks permission
    if (typeof navigator !== 'undefined' && navigator.geolocation) {
      try {
        const perm = await navigator.permissions?.query({ name: 'geolocation' as PermissionName });
        if (perm) {
          this.geoPermStatus = perm;
          perm.onchange = () => {
            if (!this.destroyed && perm.state === 'granted') {
              this.geoBlocked.set(false);
              this.startLiveGpsFix(true);
            }
          };
          if (perm.state === 'granted') {
            this.startLiveGpsFix(true);
            return;
          }
          if (perm.state === 'prompt') {
            this.startLiveGpsFix(true);
            return;
          }
          if (perm.state === 'denied') {
            this.geoBlocked.set(true);
            this.geoStatus.set(
              'Localisation bloquée par votre navigateur : cliquez sur l’icône à gauche de l’adresse (localhost:4200) → Localisation → Autoriser, puis votre position exacte apparaîtra automatiquement.',
            );
            return;
          }
        }
      } catch {
        // Permissions API unavailable; request real GPS directly
      }
      this.startLiveGpsFix(true);
    }
  }

  private applyUserPosition(
    lat: number,
    lon: number,
    source: string,
    focusMap = true,
    accuracy?: number,
  ): void {
    const fixedLat = Number(lat.toFixed(5));
    const fixedLon = Number(lon.toFixed(5));
    if (focusMap) {
      this.selected.set(null);
      this.initialBoundsFitted = true;
    }
    this.userPosition.set({
      latitude: fixedLat,
      longitude: fixedLon,
      source,
      accuracy,
      openPopup: focusMap,
    });
    this.userLocated.emit({ latitude: fixedLat, longitude: fixedLon });
    try {
      localStorage.setItem(
        this.storageKey,
        JSON.stringify({ latitude: fixedLat, longitude: fixedLon, source, accuracy }),
      );
    } catch {
      // ignore storage quota errors
    }

    const nearest = this.findNearestAgency(fixedLat, fixedLon);
    this.geoStatus.set(
      nearest
        ? `${source} (${fixedLat.toFixed(4)}, ${fixedLon.toFixed(4)}) · Agence la plus proche : ${nearest.nom} (${nearest.km.toFixed(1)} km)`
        : `${source} : ${fixedLat.toFixed(4)}, ${fixedLon.toFixed(4)}`,
    );

    if (this.map && this.L) {
      if (focusMap) {
        // Zoom directly to street/neighborhood level on the user's exact location (like Google Maps)
        const targetZoom = accuracy && accuracy > 1500 ? 12 : 15;
        this.map.setView([fixedLat, fixedLon], targetZoom, { animate: false });
      }
      this.renderUserPosition();
    }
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
    const nearest = this.findNearestAgency(pos.latitude, pos.longitude);
    if (pos.accuracy && pos.accuracy > 10 && typeof this.L.circle === 'function') {
      this.L.circle([pos.latitude, pos.longitude], {
        radius: Math.min(pos.accuracy, 1000),
        color: '#2563eb',
        weight: 1.5,
        fillColor: '#3b82f6',
        fillOpacity: 0.14,
      }).addTo(this.userLayer);
    }
    if (nearest) {
      this.L.polyline(
        [
          [pos.latitude, pos.longitude],
          [nearest.latitude, nearest.longitude],
        ],
        {
          color: '#2563eb',
          weight: 3,
          opacity: 0.85,
          dashArray: '8 8',
        },
      ).addTo(this.userLayer);
    }

    const userIcon = this.L.divIcon({
      className: 'da-user-pin',
      html:
        `<div style="position:relative;display:flex;flex-direction:column;align-items:center;pointer-events:auto">` +
        `<span style="background:#1d4ed8;color:#fff;font:800 11px/1.2 Manrope,system-ui,sans-serif;padding:3px 8px;border-radius:999px;white-space:nowrap;border:1.5px solid #fff;box-shadow:0 3px 10px rgba(0,0,0,.45);margin-bottom:4px">Vous êtes ici</span>` +
        `<span style="width:18px;height:18px;border-radius:50%;background:#2563eb;border:3px solid #fff;box-shadow:0 0 0 8px rgba(37,99,235,0.32),0 2px 10px rgba(37,99,235,0.8);display:block"></span>` +
        `</div>`,
      iconSize: [104, 46],
      iconAnchor: [52, 37],
    });

    const popupHtml =
      `<strong>Votre position actuelle</strong>` +
      (pos.source ? `<br/><small>${this.escape(pos.source)}</small>` : '') +
      (nearest
        ? `<br/>Agence la plus proche : <b>${this.escape(nearest.nom)}</b> (${nearest.km.toFixed(1)} km)`
        : '');

    const marker = this.L.marker([pos.latitude, pos.longitude], {
      icon: userIcon,
      zIndexOffset: 3000,
      draggable: true,
    })
      .bindPopup(popupHtml)
      .addTo(this.userLayer);
    marker.on('dragend', () => {
      const ll = marker.getLatLng?.();
      if (ll && Number.isFinite(ll.lat) && Number.isFinite(ll.lng)) {
        this.applyUserPosition(ll.lat, ll.lng, 'Position ajustée sur la carte', false);
      }
    });
    if (pos.openPopup) {
      marker.openPopup();
    }
  }

  private renderSimulatedRoute(): void {
    if (!this.L || !this.routeLayer) {
      return;
    }
    this.routeLayer.clearLayers();
    const trace = this.routeTrace();
    if (!trace || trace.length < 2) {
      return;
    }
    this.L.polyline(trace, {
      color: '#7c3aed',
      weight: 6,
      opacity: 0.3,
    }).addTo(this.routeLayer);

    const line = this.L.polyline(trace, {
      color: '#7c3aed',
      weight: 3.5,
      opacity: 0.95,
    }).addTo(this.routeLayer);

    const label = this.routeLabel();
    if (label) {
      line.bindPopup(`<strong>Trajet aller-simple</strong><br/>${this.escape(label)}`);
    }

    if (this.map) {
      const bounds = trace.map((p): [number, number] => [p[0], p[1]]);
      this.map.fitBounds(this.L.latLngBounds(bounds), { padding: [50, 50], maxZoom: 12 });
    }
  }

  private fitAllBounds(): void {
    if (!this.L || !this.map) {
      return;
    }
    const pts: [number, number][] = [
      ...this.points().map((a): [number, number] => [a.latitude, a.longitude]),
      ...this.cars().map((v): [number, number] => [v.latitude, v.longitude]),
    ];
    const user = this.userPosition();
    if (user) {
      pts.push([user.latitude, user.longitude]);
    }
    if (pts.length > 0) {
      this.map.fitBounds(this.L.latLngBounds(pts), { padding: [30, 30] });
    }
  }

  private findNearestAgency(
    lat: number,
    lon: number,
  ): { nom: string; km: number; latitude: number; longitude: number } | null {
    const candidates = this.points();
    const active = candidates.filter((a) => a.statut === 'ACTIVE');
    const pool = active.length > 0 ? active : candidates;
    let best: { nom: string; km: number; latitude: number; longitude: number } | null = null;
    for (const a of pool) {
      const km = this.haversineKm(lat, lon, a.latitude, a.longitude);
      if (!best || km < best.km) {
        best = { nom: a.nom, km, latitude: a.latitude, longitude: a.longitude };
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
