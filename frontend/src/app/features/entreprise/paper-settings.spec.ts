import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideZoneChangeDetection } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { MessageService } from 'primeng/api';
import { PaperNumbersComponent } from './paper-numbers.component';
import { UsualConditionsComponent } from './usual-conditions.component';

/** T456: what the company usually signs, and the look of its numbers. */
describe('Conditions habituelles et numéros (T456)', () => {
  beforeEach(() => TestBed.configureTestingModule({ providers: [provideZoneChangeDetection(), provideHttpClient(), provideHttpClientTesting(), MessageService] }));
  const type = (el: HTMLElement, box: string, value: string, event = 'input') => { const i = el.querySelector<HTMLInputElement>(box)!; i.value = value; i.dispatchEvent(new Event(event)); };

  it('sends numbers written the French way, and an empty day as nothing', () => {
    const f = TestBed.createComponent(UsualConditionsComponent), http = TestBed.inject(HttpTestingController);
    http.expectOne('/api/company/papers/usual').flush({ subBasis: 'TTC', subRetention: 5, subAdvanceCap: 10, subSupply: 'ASK', subBackDays: null, marketRetention: 10, marketBase: 'TTC' });
    f.detectChanges();
    expect(f.nativeElement.querySelector('button').disabled).toBe(true);
    type(f.nativeElement, '#ps-market', '7,5'); f.detectChanges();
    f.nativeElement.querySelector('button').click();
    const sent = http.expectOne(r => r.method === 'PUT').request.body;
    expect(sent.marketRetention).toBe(7.5);
    expect(sent.subBackDays).toBeNull();
  });

  it('shows the next number as it will be, and takes back a refused look', () => {
    const f = TestBed.createComponent(PaperNumbersComponent), http = TestBed.inject(HttpTestingController);
    const bp = { type: 'BP', label: 'Bon pour paiement', pattern: 'BP-{ANNEE}-{NUMERO}', example: 'BP-2027-0001', choices: [] };
    http.expectOne('/api/company/papers/numbers').flush([bp]);
    f.detectChanges();
    type(f.nativeElement, '#ps-n-BP', '{NUMERO}/{ANNEE}', 'change');
    http.expectOne('/api/company/papers/numbers/BP').flush({ ...bp, pattern: '{NUMERO}/{ANNEE}', example: '0001/2027' });
    f.detectChanges();
    expect(f.nativeElement.textContent).toContain('0001/2027');
    type(f.nativeElement, '#ps-n-BP', 'X', 'change');
    http.expectOne('/api/company/papers/numbers/BP').flush({ message: 'Le modèle garde…' }, { status: 400, statusText: 'x' });
    expect(f.nativeElement.querySelector('#ps-n-BP').value).toBe('{NUMERO}/{ANNEE}');
  });
});
