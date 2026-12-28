import { provideZoneChangeDetection } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideNoopAnimations } from '@angular/platform-browser/animations';
import { provideRouter } from '@angular/router';
import { MessageService } from 'primeng/api';
import { AuthService } from '@app/core/auth.service';
import { CashSettingsCardComponent } from './cash-settings-card.component';

describe('Règles de la trésorerie (D354)', () => {
  it('reads and saves the limit towards the account of a partner', async () => {
    TestBed.configureTestingModule({
      imports: [CashSettingsCardComponent],
      providers: [provideZoneChangeDetection(), provideHttpClient(), provideHttpClientTesting(), provideNoopAnimations(), provideRouter([]), MessageService,
        { provide: AuthService, useValue: { can: () => true } }],
    });
    const f = TestBed.createComponent(CashSettingsCardComponent);
    f.detectChanges();
    const http = TestBed.inject(HttpTestingController);
    const rules = { selfPostLimit: 1000, partnerTransferLimit: 7000, bankCreateControl: 'REVIEW', gapTolerance: 1, requireRib: false, buyersCreateParty: true };
    http.expectOne('/api/cash/settings').flush(rules);
    f.detectChanges();
    await f.whenStable();
    expect(f.nativeElement.querySelector('label[for="csc-partner"]').textContent).toContain('le gérant valide');
    f.componentInstance.partnerLimit = 9000;
    f.componentInstance.save();
    expect(http.expectOne('/api/cash/settings').request.body).toEqual({ ...rules, partnerTransferLimit: 9000 });
    f.destroy();
  });
});
