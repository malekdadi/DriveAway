import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { vi } from 'vitest';
import { GatewayLive } from './gateway-live';

it('keeps live status visible on log failure and stops polling when leaving the tab', () => {
  vi.useFakeTimers();
  try {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    const fixture = TestBed.createComponent(GatewayLive);
    const requests = TestBed.inject(HttpTestingController);
    vi.advanceTimersByTime(0);
    requests
      .expectOne('/api/gateway/status')
      .flush({ servicesCount: 2, services: ['one', 'two'], timestamp: 1000, totalLogs: 4 });
    requests.expectOne('/api/gateway/logs').flush(null, { status: 503, statusText: 'Unavailable' });
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain('En ligne');
    expect(fixture.nativeElement.textContent).toContain('Journal indisponible');
    fixture.destroy();
    vi.advanceTimersByTime(11000);
    requests.verify();
  } finally {
    vi.useRealTimers();
  }
});
