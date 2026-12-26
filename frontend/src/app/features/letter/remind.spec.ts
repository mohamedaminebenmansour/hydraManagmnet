import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { MessageService } from 'primeng/api';
import { RemindPage } from './letter.api';
import { remindPlace, tunisToday } from './letter-words';
import { RemindComponent } from './remind.component';

const LATE: RemindPage = {
  what: 'Commande BC-7', says: 'Attendue le jeudi 24 décembre, il y a 2 jours.', late: true, careful: ['Une facture de ce fournisseur est en retard chez nous.'], next: null, state: 'NONE', past: [],
  texts: { FR: { subject: 'Commande BC-7', body: 'Il nous manque 4 ML.' }, AR: { subject: 'الطلبية BC-7', body: 'ينقصنا 4 ML.' } }, lang: 'FR', partyName: 'FRS-1', partyAddress: null, canWrite: true,
};
const WRITTEN = (id: string): RemindPage => ({ ...LATE, texts: {}, state: 'SAY_SENT', next: 'La lettre est faite.', past: [{ id, number: 'COU-2026-0001', lang: 'AR', says: 'Faite aujourd\'hui.', sent: false, cancelled: false, version: 0 }] });

describe('« Relancer » (T191)', () => {
  function open(page: RemindPage) {
    TestBed.configureTestingModule({ providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting(), MessageService] });
    const f = TestBed.createComponent(RemindComponent), http = TestBed.inject(HttpTestingController), el = f.nativeElement as HTMLElement;
    f.componentRef.setInput('kind', 'SUPPLIER_ORDER');
    f.componentRef.setInput('id', 'o1');
    f.detectChanges();
    http.expectOne(r => r.url === '/api/reminders' && r.params.get('id') === 'o1').flush(page);
    f.detectChanges();
    const press = (label: string) => { Array.from(el.querySelectorAll('button')).find(b => b.textContent?.trim() === label)!.click(); f.detectChanges(); };
    return { f, http, el, press };
  }

  it('shows nothing when nothing is late and nobody wrote', () => {
    expect(open({ ...LATE, late: false, says: null, texts: {} }).el.textContent?.trim()).toBe('');
  });

  it('goes from the late order to the letter, then to « it left »', () => {
    const { f, http, el, press } = open(LATE);
    press('Relancer');
    expect(el.textContent).toContain('Une facture de ce fournisseur est en retard chez nous.');
    press('العربية');
    expect(el.querySelector('textarea')!.getAttribute('dir')).toBe('rtl');
    press('Faire la lettre');
    const w = http.expectOne('/api/reminders');
    expect(w.request.body).toEqual(jasmine.objectContaining({ kind: 'SUPPLIER_ORDER', aboutId: 'o1', lang: 'AR', body: 'ينقصنا 4 ML.' }));
    w.flush(WRITTEN(w.request.body.id));
    f.detectChanges();
    expect(el.querySelector('.pdf')!.getAttribute('href')).toBe(`/api/reminders/${w.request.body.id}/pdf`);
    press('Par WhatsApp');
    expect(http.expectOne(`/api/reminders/${w.request.body.id}/sent`).request.body).toEqual({ on: tunisToday(), how: 'WHATSAPP', version: 0 });
  });

  it('makes no letter with an empty place', () => {
    const { el, press } = open({ ...LATE, texts: { FR: { subject: 'x', body: 'le [à compléter : date]' }, AR: LATE.texts.AR } });
    press('Relancer');
    expect(el.textContent).toContain('Il reste un vide');
    expect(Array.from(el.querySelectorAll('button')).find(b => b.textContent?.trim() === 'Faire la lettre')!.disabled).toBe(true);
  });

  it('proposes nothing before the delay, nor to a person who only reads', () => {
    expect(open({ ...LATE, state: 'WAIT', next: 'Prochaine relance proposée : samedi 2 janvier, dans 7 jours.' }).el.textContent).not.toContain('Relancer');
  });

  it('opens the page of the thing', () => {
    expect(remindPlace('CLIENT_BILL', 'd1', 'm1')).toEqual(['/marches/m1', { onglet: 'decomptes', voir: 'd1' }]);
    expect(remindPlace('SUB_CONTRACT', 'c1', null)).toEqual(['/sous-traitants/c1', {}]);
    expect(remindPlace('', '', null)).toBeNull();
  });
});
