import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { NO_ERRORS_SCHEMA, provideZoneChangeDetection } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { ActivatedRoute, convertToParamMap, provideRouter } from '@angular/router';
import { MessageService } from 'primeng/api';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { AuthService } from '@app/core/auth.service';
import { PotDetailComponent } from './pot-detail.component';
import { PotLedgerPanelComponent } from './pot-ledger-panel.component';
import { FormsModule } from '@angular/forms';
import { DatePickerModule } from 'primeng/datepicker';
import { RouterLink } from '@angular/router';

describe('The page of a cash box (T319)', () => {
  it('one balance, one list: what arrived, what is on its way, the calculation closed', () => {
    TestBed.configureTestingModule({ providers: [provideZoneChangeDetection(), provideRouter([]), provideHttpClient(), provideHttpClientTesting(), MessageService,
      { provide: ActivatedRoute, useValue: { snapshot: { paramMap: convertToParamMap({ potId: 'b1' }) } } }, { provide: AuthService, useValue: { can: () => false, me: () => null } }] });
    TestBed.overrideComponent(PotDetailComponent, { set: { imports: [ButtonComponent, DatePickerModule, FormsModule, RouterLink, PotLedgerPanelComponent], schemas: [NO_ERRORS_SCHEMA] } });
    const f = TestBed.createComponent(PotDetailComponent), http = TestBed.inject(HttpTestingController), el = f.nativeElement as HTMLElement;
    const text = () => el.textContent!.replace(/\s/g, ' ');
    f.detectChanges();
    http.expectOne('/api/cash/pots').flush([{ id: 'b1', type: 'COMPANY', name: 'Caisse centrale' }]);
    f.detectChanges();
    http.match('/api/cash/pots/b1/balance').forEach(r => r.flush({ potId: 'b1', balance: 1400, nonReal: 300, real: 1100, transitIn: 200, transitOut: 0, transitGap: 0 }));
    const asked = http.expectOne(r => r.url.startsWith('/api/cash/movements'));
    asked.flush([{ id: 'm1', movementType: 'TRANSFER', amount: 1500, receivedAmount: 1400, movementDate: '2026-12-01', fromPotId: 'x', toPotId: 'b1', status: 'POSTED', voucherNo: '112' }]);
    http.expectNone(r => r.url.includes('/statement'));
    f.detectChanges();
    expect(el.querySelector('.pd-balance')!.textContent!.replace(/\s/g, ' ')).toContain('1 400,000');
    expect(text()).toContain('200,000 TND en route');
    expect(el.querySelector('details')!.open).toBeFalse();
    expect(text()).toContain('+1 400,000');
    expect(text()).toContain('sur 1 500,000 TND envoyés');
    expect(text()).toContain('112');
    expect(el.querySelectorAll('.pd-movements').length).toBe(1);
    // Between two dates: the same list is asked again.
    f.componentInstance.from = new Date(2026, 11, 15);
    f.componentInstance.operations.load();
    http.expectOne(r => r.url.startsWith('/api/cash/movements') && r.params.get('from') === '2026-12-15').flush([]);
    f.detectChanges();
    expect(text()).toContain('Aucune opération entre ces dates');
  });
});
