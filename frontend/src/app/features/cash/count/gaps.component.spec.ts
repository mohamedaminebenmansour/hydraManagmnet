import { provideZoneChangeDetection } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideNoopAnimations } from '@angular/platform-browser/animations';
import { provideRouter } from '@angular/router';
import { MessageService } from 'primeng/api';
import { AuthService } from '@app/core/auth.service';
import { CashGapsComponent } from './gaps.component';

describe('« Écarts de caisse », petits manques (T350)', () => {
  it('shows the total of each box and person, and when the next one waits', async () => {
    TestBed.configureTestingModule({
      imports: [CashGapsComponent],
      providers: [provideZoneChangeDetection(), provideHttpClient(), provideHttpClientTesting(), provideNoopAnimations(), provideRouter([]), MessageService,
        { provide: AuthService, useValue: { can: () => true, me: () => ({ isOwner: true }) } }],
    });
    const f = TestBed.createComponent(CashGapsComponent);
    f.detectChanges();
    const http = TestBed.inject(HttpTestingController);
    http.expectOne(r => r.url === '/api/cash/gaps/small').flush({ from: '2026-12-01', to: '2026-12-31', total: 4.5, limit: 5,
      items: [{ potId: 'c1', potName: 'Caisse PRJ-B', holderId: 'u1', holderName: 'MO-A', counts: 3, missing: 4.5 }] });
    http.expectOne(r => r.url === '/api/cash/gaps').flush({ items: [], total: 0, missing: 0, surplus: 0, page: 0, size: 50 });
    f.detectChanges();
    await f.whenStable();
    const said = f.nativeElement.querySelector('.small').textContent;
    expect(said).toContain('Caisse PRJ-B — MO-A');
    expect(said).toContain('3 comptages');
    expect(said).toContain('attend une décision');
    f.destroy();
  });
});
