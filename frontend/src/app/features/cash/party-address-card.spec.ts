import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideZoneChangeDetection } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { NoopAnimationsModule } from '@angular/platform-browser/animations';
import { MessageService } from 'primeng/api';
import { AuthService } from '@app/core/auth.service';
import { PERM } from '@app/core/permissions';
import { PartyAddressCardComponent } from './party-address-card.component';

describe('Address of a third party (T35 S1)', () => {
  const setup = (mayEdit: boolean, readOnly = false) => {
    TestBed.configureTestingModule({
      imports: [PartyAddressCardComponent, NoopAnimationsModule],
      providers: [provideZoneChangeDetection(), provideHttpClient(), provideHttpClientTesting(), MessageService,
        { provide: AuthService, useValue: { can: (p: string) => p === PERM.PARTY_MANAGE && mayEdit } }],
    });
    const f = TestBed.createComponent(PartyAddressCardComponent);
    f.componentRef.setInput('partyId', 'c');
    f.componentRef.setInput('readOnly', readOnly);
    f.detectChanges();
    const http = TestBed.inject(HttpTestingController);
    http.expectOne('/api/parties/c/address').flush({ address: null, city: 'Ville B', rne: null, taxId: null });
    f.detectChanges();
    return { f, http, el: f.nativeElement as HTMLElement };
  };

  it('says what is not filled, and « Compléter » for who may change it', () => {
    const { el } = setup(true);
    expect(el.textContent).toContain('Ville B');
    expect(el.querySelectorAll('dd.none').length).toBe(3);
    expect(el.textContent).toContain('Compléter');
  });

  it('gives no button to who may only read, nor on a merged record', () => {
    expect(setup(false).el.querySelector('button')).toBeNull();
    TestBed.resetTestingModule();
    expect(setup(true, true).el.querySelector('button')).toBeNull();
  });

  it('keeps the form open and shows the reason when the server refuses', () => {
    const { f, http, el } = setup(true);
    el.querySelector<HTMLButtonElement>('.head button')!.click();
    f.detectChanges();
    f.componentInstance['form'].taxId = '1234567/A/B/M/000';
    f.componentInstance['save']();
    const put = http.expectOne(r => r.method === 'PUT' && r.url === '/api/parties/c/address');
    expect(put.request.body).toEqual({ address: '', city: 'Ville B', rne: '', taxId: '1234567/A/B/M/000' });
    put.flush({ error: 'PARTY_TAX_ID_USED', message: 'Ce matricule fiscal est déjà celui de « MO-A ».' }, { status: 409, statusText: 'Conflict' });
    f.detectChanges();
    expect(f.componentInstance['visible']()).toBeTrue();
    expect(document.body.textContent).toContain('déjà celui de « MO-A »');
  });
});
