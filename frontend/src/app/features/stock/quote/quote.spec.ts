import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { Type, provideZoneChangeDetection } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { NoopAnimationsModule } from '@angular/platform-browser/animations';
import { ActivatedRoute, convertToParamMap, provideRouter } from '@angular/router';
import { MessageService } from 'primeng/api';
import { of } from 'rxjs';
import { AuthService } from '@app/core/auth.service';
import { PERM } from '@app/core/permissions';
import { CompareComponent } from './compare.component';
import { Compared, Offer, Quote, QuoteLine } from './quote.api';
import { applyNames, asksFactor, lineTotal, newLine, quoteTotal, unitKey } from './quote-line';
import { QuoteComponent } from './quote.component';

const LINE: QuoteLine = { id: 'l1', reference: 'REF-1', words: 'Tube DN110', itemId: null, itemName: null, itemUnit: null, factor: null, quantity: 10, unit: 'barre', unitPrice: 60, discountPct: 0,
  vatRate: null, printedTotal: null, totalHt: 600 };
const QUOTE: Quote = { id: 'q1', projectId: 'p1', projectName: 'PRJ-A', supplierId: 's1', supplierName: 'FRN-A', supplierBlocked: null, requestId: null, requestObject: null, number: 'DV-1', quotedOn: '2026-12-01',
  validUntil: null, expired: false, discountPct: 0, transport: 'UNKNOWN', transportAmount: null, deliveryDays: null, paymentDays: null, printedTotal: null, totalHt: 600, note: null, documentId: null, state: 'DRAFT',
  gapReason: null, cancelReason: null, replacesId: null, correctedBy: null, twin: null, checkedBy: null, version: 3, mayWrite: true, lines: [LINE], gaps: [] };
const PIPE = { id: 'i1', name: 'Conduite DN 110', unit: 'm' };

const text = () => document.body.textContent!.replace(/\s+/g, ' ');
const button = (words: string) => Array.from(document.querySelectorAll('button')).find(b => b.textContent!.includes(words));

function open<T>(type: Type<T>, id: string, ...perms: string[]) {
  const map = convertToParamMap({ id });
  TestBed.configureTestingModule({
    imports: [type, NoopAnimationsModule],
    providers: [provideZoneChangeDetection(), provideHttpClient(), provideHttpClientTesting(), provideRouter([]), MessageService,
      { provide: ActivatedRoute, useValue: { paramMap: of(map), snapshot: { paramMap: map, queryParamMap: convertToParamMap({}) } } },
      { provide: AuthService, useValue: { can: (p: string) => perms.includes(p), me: () => null } }],
  });
  const f = TestBed.createComponent(type), http = TestBed.inject(HttpTestingController);
  f.detectChanges();
  const settle = async (ms = 0) => { await new Promise(r => setTimeout(r, ms)); f.detectChanges(); };
  return { f, http, settle };
}

describe('the lines of a quote (T135)', () => {
  it('calculates as the server does, and says nothing while a price is missing', () => {
    expect(lineTotal({ ...newLine(), quantity: 3, price: 33.333, discount: 10 })).toBe(89.999);
    expect(quoteTotal([{ ...newLine(), quantity: 10, price: 100, discount: 15 }, { ...newLine(), quantity: 1, price: 50 }], 2)).toBe(882);
    expect(quoteTotal([{ ...newLine(), quantity: 10, price: 100 }, { ...newLine(), quantity: 1 }], null)).toBeNull();
  });

  it('asks how many metres a bar has, not how many m³ a m3 has', () => {
    expect(unitKey(' M³ ')).toBe('m3');
    expect(asksFactor({ ...newLine(), itemId: 'i', itemUnit: 'm3', unit: 'M³' })).toBeFalse();
    expect(asksFactor({ ...newLine(), itemId: 'i', itemUnit: 'm', unit: 'barre' })).toBeTrue();
  });

  it('fills a taught name, only proposes the others, never touches what a person chose', () => {
    const mine = { ...newLine(), words: 'c', itemId: 'i9', itemName: 'Le mien', link: 'person' as const };
    const all = applyNames([{ ...newLine(), words: 'a' }, { ...newLine(), words: 'b' }, mine], [0, 1], [{ taught: PIPE, factor: 6, proposals: [] }, { taught: null, factor: null, proposals: [PIPE] }]);
    expect([all[0].itemId, all[0].factor, all[0].link]).toEqual(['i1', 6, 'taught']);
    expect([all[1].itemId, all[1].proposals.length]).toEqual([null, 1]);
    expect(all[2]).toBe(mine);
  });
});

describe('a quote (T135)', () => {
  afterEach(() => document.querySelectorAll('dialog').forEach(d => d.remove()));

  const draft = async (q: Quote = QUOTE) => {
    const s = open(QuoteComponent, 'q1', PERM.PURCHASE_READ, PERM.PURCHASE_WRITE);
    s.http.expectOne('/api/quotes/q1').flush(q);
    s.f.detectChanges();
    s.http.match(r => r.method === 'GET').forEach(r => r.flush(r.request.url.includes('price-requests') ? { items: [], total: 0 } : []));
    await s.settle(400);
    return s;
  };

  it('proposes a material, asks the factor, then saves and checks in one press', async () => {
    const { f, http, settle } = await draft();
    const names = http.expectOne('/api/quotes/names');
    expect(names.request.body).toEqual({ supplierId: 's1', lines: [{ reference: 'REF-1', words: 'Tube DN110', unit: 'barre' }] });
    names.flush([{ taught: null, factor: null, proposals: [PIPE] }]);
    f.detectChanges();
    expect(text()).toContain('1 ligne à relier');
    button('Conduite DN 110')!.click();
    f.detectChanges();
    const factor = document.querySelector<HTMLInputElement>('#q-factor-0')!;
    factor.value = '6';
    factor.dispatchEvent(new Event('input', { bubbles: true }));
    f.detectChanges();
    expect(text()).not.toContain('à relier :');
    button('Vérifier')!.click();
    const put = http.expectOne(r => r.method === 'PUT' && r.url === '/api/quotes/q1');
    expect([put.request.body.version, put.request.body.lines[0].itemId, put.request.body.lines[0].factor]).toEqual([3, 'i1', 6]);
    put.flush({ ...QUOTE, version: 4 });
    await settle();
    const check = http.expectOne('/api/quotes/q1/check');
    expect(check.request.body).toEqual({ version: 4, reason: null });
    check.flush({ ...QUOTE, state: 'CHECKED', version: 5 });
    await settle();
    expect(text()).toContain('Vérifié');
    expect(button('Corriger')).toBeDefined();
  });

  it('stops on amounts that do not fall right, and goes on with a written reason', async () => {
    const { f, http, settle } = await draft();
    http.match('/api/quotes/names').forEach(r => r.flush([{ taught: null, factor: null, proposals: [] }]));
    const gap = { ...QUOTE, version: 4, gaps: [{ line: 1, printed: 60, calculated: 600 }] };
    button('Vérifier')!.click();
    http.expectOne(r => r.method === 'PUT').flush(gap);
    await settle();
    http.expectNone('/api/quotes/q1/check');
    expect(text()).toContain('Ligne 1 : écrit 60,000, calculé 600,000');
    const why = document.querySelector<HTMLInputElement>('#q-reason')!;
    why.value = 'Erreur du fournisseur';
    why.dispatchEvent(new Event('input', { bubbles: true }));
    f.detectChanges();
    button('Vérifier')!.click();
    http.expectOne(r => r.method === 'PUT').flush({ ...gap, version: 5 });
    await settle();
    expect(http.expectOne('/api/quotes/q1/check').request.body).toEqual({ version: 5, reason: 'Erreur du fournisseur' });
  });

  it('who may only read sees the quote, without a form nor an action', async () => {
    const { f, http } = open(QuoteComponent, 'q1', PERM.PURCHASE_READ);
    http.expectOne('/api/quotes/q1').flush({ ...QUOTE, state: 'CHECKED', mayWrite: false });
    f.detectChanges();
    expect(text()).toContain('Non reliée');
    expect(document.querySelector('#q-words-0')).toBeNull();
    expect(button('Corriger')).toBeUndefined();
    expect(button('Relier')).toBeUndefined();
  });
});

describe('« À comparer » (T135)', () => {
  const offer = (o: Partial<Offer>): Offer => ({ quoteId: 'q1', supplier: 'FRN-A', number: 'DV-1', validUntil: null, expired: false, deliveryDays: null, arrives: null, late: false, paymentDays: null,
    cells: [], goods: 0, transport: 0, total: 0, missing: 0, toLink: 0, best: false, ...o });
  const DATA: Compared = {
    request: { id: 'n1', object: 'Conduites', projectId: 'p1', projectName: 'PRJ-A', neededOn: null, cancelled: false, version: 0, lines: [{ id: 'nl1', itemId: 'i1', item: 'Conduite DN 110', unit: 'm', quantity: 1000 }] },
    columns: [offer({ best: true, goods: 10000, transport: 600, total: 10600, cells: [{ needId: 'nl1', price: 10, cost: 10000, shortOf: null, cheapest: true }] }),
      offer({ quoteId: 'q2', supplier: 'FRN-B', goods: 0, transport: null, total: null, missing: 1, cells: [{ needId: 'nl1', price: null, cost: null, shortOf: null, cheapest: false }] })],
    split: null, drafts: [{ id: 'q3', supplier: 'FRN-C', number: null }] };

  it('shows the whole cost, what is missing and what is not known; a draft is said, not compared', () => {
    const { f, http } = open(CompareComponent, 'n1', PERM.PURCHASE_READ);
    http.expectOne('/api/price-requests/n1').flush(DATA);
    f.detectChanges();
    const t = text();
    for (const w of ['10 600,000', 'Le moins cher, complet', 'Pas dans ce devis', '1 article en moins', 'Sans le transport', '1 devis en brouillon', 'FRN-C']) expect(t).toContain(w);
    expect(t).not.toContain('Annuler le besoin');
  });
});
