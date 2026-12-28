import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideZoneChangeDetection } from '@angular/core';
import { TestBed, fakeAsync, tick } from '@angular/core/testing';
import { ActivatedRoute, convertToParamMap, provideRouter } from '@angular/router';
import { MessageService } from 'primeng/api';
import { BehaviorSubject } from 'rxjs';
import { buildPlaces } from '@app/core/modules/places';
import { PERM } from '@app/core/permissions';
import { Detail, Figures, MarketRequest } from './market.api';
import { DecompteFormComponent } from './decompte-form.component';
import { MarketComponent } from './market.component';
import { MARKET_MANIFEST } from './market.manifest';
import { MarketsComponent } from './markets.component';
import { STATES, figureLines, marketErrors, missingLines, readNumber, stateLook } from './market-words';

const flat = (s: string) => s.replace(/[\s\u00a0\u202f]+/g, ' ').trim();

const request = (o: Partial<MarketRequest> = {}): MarketRequest => ({
  projectId: 'p', partyId: 'c', reference: 'M-1', signedOn: null, vatRate: 19, retentionRate: 10, retentionBase: 'TTC', rsRate: 1.5,
  vatWithholdingRate: 25, advanceAmount: 2500, advanceRecoveryRate: 10, note: null, version: null, ...o,
});

/** Décompte n°2 of the spec example MK2, as the server answers it. */
const n2: Figures = { worksHt: 25000, previousHt: 9000, periodHt: 16000, vat: 3040, periodTtc: 19040, retention: 1904, advanceRepaid: 1600, rs: 285.6,
  vatWithheld: 760, net: 14490.4 };

const detail = (o: Partial<Detail> = {}): Detail => ({
  market: { id: 'm1', reference: 'M-1', projectId: 'p', projectName: 'PRJ-A', partyId: 'c', partyName: 'MO-A', signedOn: null, vatRate: 19, retentionRate: 10,
    retentionBase: 'TTC', rsRate: 1.5, vatWithholdingRate: 25, advanceAmount: 2500, advanceRecoveryRate: 10, note: null, version: 2 },
  account: { marketHt: 25000, worksHt: 25000, advance: 2500, netIssued: 22641.25, due: 25141.25, received: 10000, left: 15141.25, retentionKept: 2618.8,
    taxesKept: 1453.95, state: 'TO_COLLECT' },
  lines: [{ bordereauLineId: 'b1', key: '1|pose', articleNo: '1', designation: 'Pose PEHD DN110', unit: 'ml', quantity: 1000, unitPrice: 20, amount: 20000,
    done: 1000, doneAmount: 20000, draft: 0 }],
  decomptes: [{ id: 'd2', number: 2, clientRef: null, periodEnd: '2026-11-30', status: 'ISSUED', note: null, figures: n2, issuedBy: 'Gérant', version: 1 }],
  receipts: [{ id: 'r1', number: 'OP-1', date: '2026-12-01', label: 'Virement client', amount: 10000 }],
  rights: { write: true, issue: true }, draftId: null, draft: null, checks: [], site: {}, ...o,
});

describe('Marchés clients: words and checks (T27)', () => {
  it('names each state with a word and an icon, never a colour alone (DS-02)', () => {
    for (const s of Object.values(STATES)) { expect(s.label).toBeTruthy(); expect(s.look.icon).toMatch(/^pi-/); }
    expect(stateLook('TO_COLLECT').label).toBe('À encaisser');
    expect(stateLook('RECEIVED_MORE').label).toBe('Reçu en plus');
    expect(stateLook('X').label).toBe('X');
  });

  it('reads numbers typed in French', () => {
    expect(readNumber('1 500,5')).toBe(1500.5);
    expect(readNumber('')).toBeNull();
    expect(readNumber('abc')).toBeNaN();
  });

  it('gives the lines A to J in order, the subtracted ones marked (MK1)', () => {
    const l = figureLines(n2);
    expect(l.map(x => x.letter).join('')).toBe('ABCDEFGHIJ');
    expect(l.filter(x => x.minus).map(x => x.letter).join('')).toBe('BFGHI');
    expect(l[9].label).toBe('Net à payer');
    expect(l[9].amount).toBe(14490.4);
  });

  it('checks the market form as the server does', () => {
    expect(marketErrors(request())).toEqual({});
    const e = marketErrors(request({ projectId: null, partyId: null, reference: ' ', vatRate: 40, rsRate: NaN, advanceAmount: -1 }));
    expect(Object.keys(e).sort()).toEqual(['advanceAmount', 'partyId', 'projectId', 'reference', 'rsRate', 'vatRate']);
  });

  it('says what an invoice would still need, with a link only for who may complete it (T35 S1)', () => {
    const missing = [{ where: 'CLIENT' as const, label: 'adresse' }, { where: 'COMPANY' as const, label: 'RIB' }, { where: 'CLIENT' as const, label: 'ville' }];
    const l = missingLines(missing, 'c', true, false);
    expect(l.map(x => x.text)).toEqual(['Pour facturer, il manque sur la fiche du client : adresse, ville.',
      'Pour facturer, il manque sur la fiche de votre société : RIB.']);
    expect(l.map(x => x.link)).toEqual(['/tresorerie/parties/c', null]);
    expect(missingLines([], 'c', true, true)).toEqual([]);
  });

  it('is a tab of « Chantiers »', () => {
    const places = buildPlaces([MARKET_MANIFEST], e => e.perm === PERM.MARKET_READ);
    expect(places.map(p => p.code)).toEqual(['chantiers']);
    expect(places[0].pages[0].path).toBe('/marches');
  });
});

describe('Marchés clients pages (T27)', () => {
  const setup = (component: unknown, params: Record<string, string> = {}) => {
    TestBed.configureTestingModule({
      imports: [component as never],
      providers: [provideZoneChangeDetection(), provideRouter([]), provideHttpClient(), provideHttpClientTesting(), MessageService,
        { provide: ActivatedRoute, useValue: { paramMap: new BehaviorSubject(convertToParamMap(params)), queryParamMap: new BehaviorSubject(convertToParamMap({})) } }],
    });
  };

  it('the list: one row per market, the total of the rows, « Nouveau marché » for who may write', () => {
    setup(MarketsComponent);
    const f = TestBed.createComponent(MarketsComponent);
    const http = TestBed.inject(HttpTestingController);
    f.detectChanges();
    http.expectOne('/api/markets').flush({ canWrite: true, rows: [
      { id: 'm1', reference: 'M-1', projectId: 'p', projectName: 'PRJ-A', partyId: 'c', partyName: 'MO-A', marketHt: 25000, worksHt: 22000, due: 25141.25,
        received: 10000, left: 15141.25, state: 'TO_COLLECT', draft: false, toCheck: 2 },
      { id: 'm2', reference: 'M-2', projectId: 'q', projectName: 'PRJ-B', partyId: 'c', partyName: 'MO-A', marketHt: 10000, worksHt: 0, due: 0,
        received: 1000, left: -1000, state: 'RECEIVED_MORE', draft: true, toCheck: 0 },
    ] });
    f.detectChanges();
    const el: HTMLElement = f.nativeElement;
    expect(el.querySelectorAll('hydra-grid tbody tr').length).toBe(2);
    expect(flat(el.querySelector('hydra-grid tfoot')!.textContent!)).toContain('14 141,250');
    expect(flat(el.textContent!)).toContain('Reçu en plus');
    expect(flat(el.textContent!)).toContain('décompte en brouillon');
    expect(flat(el.textContent!)).toContain('2 points à vérifier');
    expect(el.textContent).toContain('Nouveau marché');
  });

  it('the market: « Reste à encaisser » first, then the account of MK3 in order', () => {
    setup(MarketComponent, { id: 'm1' });
    const f = TestBed.createComponent(MarketComponent);
    const http = TestBed.inject(HttpTestingController);
    f.detectChanges();
    http.expectOne('/api/markets/m1').flush(detail());
    f.detectChanges();
    const el: HTMLElement = f.nativeElement;
    expect(flat(el.querySelector('.left')!.textContent!)).toContain('15 141,250');
    expect(flat(el.querySelector('.left')!.textContent!)).toContain('À encaisser');
    const rows = Array.from(el.querySelectorAll('.account tr')).map(r => flat(r.textContent!));
    const labels = Array.from(el.querySelectorAll('.account th')).map(h => flat(h.textContent!).replace(/^[−=]\s?/, '').split(' ')[0]);
    expect(labels).toEqual(['Avance', 'Net', 'Dû', 'Encaissé', 'Reste']);
    expect(rows[2]).toContain('25 141,250');
    expect(rows[3]).toContain('−10 000,000');
    expect(el.textContent).toContain('Exporter le décompte n°2');
    expect(el.textContent).toContain('Nouveau décompte');
  });

  it('says each check with a word, and « — » where nothing was entered on site (T40)', () => {
    setup(MarketComponent, { id: 'm1' });
    const f = TestBed.createComponent(MarketComponent);
    const http = TestBed.inject(HttpTestingController);
    f.detectChanges();
    const line = detail().lines[0];
    http.expectOne('/api/markets/m1').flush(detail({ lines: [line, { ...line, key: '2|regard', designation: 'Regard' }], site: { '1|pose': 900 }, checks: [
      { code: 'MARKET_ARTICLE', level: 'URGENT', key: '2|regard', text: 'Regard dépasse le marché' }, { code: 'SITE', level: 'TODO', key: '1|pose', text: 'Pose à vérifier' }] }));
    f.detectChanges();
    const el: HTMLElement = f.nativeElement;
    expect(Array.from(el.querySelectorAll('.checks .word')).map(w => flat(w.textContent!))).toEqual(['Urgent', 'À vérifier']);
    Array.from(el.querySelectorAll<HTMLElement>('[role=tab]')).find(t => t.textContent!.includes('Travaux'))!.click();
    f.detectChanges();
    const cells = Array.from(el.querySelectorAll('hydra-grid tbody tr')).map(r => flat(r.textContent!));
    expect(cells[0]).toContain('900');
    expect(cells[1]).toContain('—');
  });

  it('keeps an article that left the bordereau, and the price of the work already billed (T86)', () => {
    setup(MarketComponent, { id: 'm1' });
    const f = TestBed.createComponent(MarketComponent);
    f.detectChanges();
    const line = detail().lines[0];
    TestBed.inject(HttpTestingController).expectOne('/api/markets/m1').flush(detail({ lines: [
      { ...line, unitPrice: 25, done: 700, doneAmount: 14500, parts: [{ price: 20, quantity: 600 }, { price: 25, quantity: 100 }] },
      { ...line, key: '3|tube', designation: 'Tube', quantity: 0, amount: 0, done: 40, doneAmount: 800, parts: [{ price: 20, quantity: 40 }], gone: true }] }));
    f.detectChanges();
    const el: HTMLElement = f.nativeElement;
    Array.from(el.querySelectorAll<HTMLElement>('[role=tab]')).find(t => t.textContent!.includes('Travaux'))!.click();
    f.detectChanges();
    const rows = Array.from(el.querySelectorAll('hydra-grid tbody tr')).map(r => flat(r.textContent!));
    expect(rows[0]).toContain('70 % · 600 à 20,000');
    expect(rows[1]).toContain('Plus dans le bordereau');
  });

  it('only the last bill that the client does not have goes back to draft (D249)', () => {
    setup(MarketComponent, { id: 'm1' });
    const figures: Figures = { worksHt: 100, previousHt: 0, periodHt: 100, vat: 19, periodTtc: 119, retention: 0, advanceRepaid: 0, rs: 0, vatWithheld: 0, net: 119 };
    const life = (steps: unknown[]) => ({ bills: [{ id: 'd1', number: 1, opening: false, day: '2026-10-31', amount: 119, paid: 0, left: 119, state: { code: 'TO_FILE', since: null, due: null, lateDays: 0 },
      paidOn: null, daysToPay: null, steps, next: ['FILED'] }], receipts: [], unplaced: 0, delay: { days: null, bills: 0, toAccept: null, toPay: null }, acceptDays: 8, payDays: 60, rights: { steps: true, place: true } });
    const text = (steps: unknown[]) => {
      const f = TestBed.createComponent(MarketComponent), http = TestBed.inject(HttpTestingController);
      f.detectChanges();
      http.expectOne('/api/markets/m1').flush(detail({ life: life(steps) as never, decomptes: [{ id: 'd1', number: 1, clientRef: null, periodEnd: '2026-10-31', status: 'ISSUED', note: null, figures, issuedBy: 'Gérant', version: 1 }] }));
      f.detectChanges();
      Array.from((f.nativeElement as HTMLElement).querySelectorAll<HTMLElement>('[role=tab]')).find(t => t.textContent!.includes('Décomptes'))!.click();
      f.detectChanges();
      return f.nativeElement.textContent as string;
    };
    expect(text([])).toContain('le reprendre en brouillon');
    expect(text([{ id: 's1', kind: 'FILED', day: '2026-11-02', note: null, by: 'Finance' }])).not.toContain('le reprendre en brouillon');
  });

  it('who may only read sees no button to write', () => {
    setup(MarketComponent, { id: 'm1' });
    const f = TestBed.createComponent(MarketComponent);
    const http = TestBed.inject(HttpTestingController);
    f.detectChanges();
    http.expectOne('/api/markets/m1').flush(detail({ rights: { write: false, issue: false } }));
    f.detectChanges();
    expect(f.nativeElement.textContent).not.toContain('Nouveau décompte');
  });
});

describe('Marchés clients: starting position (T55)', () => {
  const wait = () => new Promise(r => setTimeout(r, 350));
  const start: Figures = { worksHt: 9000, previousHt: 0, periodHt: 9000, vat: 1710, periodTtc: 10710, retention: 1000, advanceRepaid: 900, rs: 160.65,
    vatWithheld: 427.5, net: 8221.85 };
  const row = { id: 'd1', number: 3, clientRef: null, periodEnd: '2026-10-31', status: 'ISSUED' as const, note: null, figures: start, issuedBy: 'Gérant', version: 1, opening: true };
  const opening = { id: 'd1', asOf: '2026-10-31', number: 3, worksHt: 9000, received: 9000, note: null, reason: null, recordedBy: 'Gérant', recordedAt: '2026-11-01T08:00:00Z',
    version: 1, editable: true };
  const page = (d: Detail) => {
    TestBed.configureTestingModule({
      imports: [MarketComponent],
      providers: [provideZoneChangeDetection(), provideRouter([]), provideHttpClient(), provideHttpClientTesting(), MessageService,
        { provide: ActivatedRoute, useValue: { paramMap: new BehaviorSubject(convertToParamMap({ id: 'm1' })), queryParamMap: new BehaviorSubject(convertToParamMap({})) } }],
    });
    const f = TestBed.createComponent(MarketComponent), http = TestBed.inject(HttpTestingController);
    f.detectChanges();
    http.expectOne('/api/markets/m1').flush(d);
    f.detectChanges();
    return { f, http, el: f.nativeElement as HTMLElement };
  };
  const press = (label: string) => Array.from(document.querySelectorAll<HTMLElement>('button')).find(b => b.textContent!.includes(label))!.click();

  it('is said on the account; the next décompte follows the number of the paper; no Excel of it (SD2, SD11)', () => {
    const { f, el } = page(detail({ decomptes: [row], opening, openingLines: [{ key: '1|pose', quantity: 400 }], receipts: [
      { id: '1', number: null, date: '2026-10-31', label: 'Avant', amount: 9000, state: 'OPENING' }, { id: '2', number: 'OP-1', date: '2026-10-20', label: 'Virement', amount: 9000, state: 'COVERED' }] }));
    expect(flat(el.textContent!)).toContain('Situation de départ au 31/10/2026 : ');
    expect(flat(el.textContent!)).toContain('dont 9 000,000 TND avant HYDRA');
    expect(el.textContent).not.toContain('Exporter le décompte');
    press('Encaissements');
    f.detectChanges();
    expect(flat(el.querySelector('hydra-grid tfoot')!.textContent!)).toContain('9 000,000');
    expect(flat(el.querySelector('hydra-grid tfoot')!.textContent!)).not.toContain('18 000,000');
    press('Nouveau décompte');
    f.detectChanges();
    expect(document.body.textContent).toContain('Décompte n°4');
  });

  it('money given back to the client is below zero, said on the account and in its row (T295, AR4)', () => {
    const { f, el } = page(detail({ decomptes: [row], opening: null, receipts: [
      { id: '1', number: 'OP-1', date: '2026-12-01', label: 'Virement client', amount: 9000, state: 'COUNTED' }, { id: '2', number: 'OP-2', date: '2026-12-05', label: 'Trop reçu', amount: -2000, state: 'GIVEN_BACK' }] }));
    expect(flat(el.textContent!)).toContain('2 000,000 TND rendus au client, déjà enlevés');
    press('Encaissements');
    f.detectChanges();
    expect(el.textContent).toContain('Rendu au client');
    expect(flat(el.querySelector('hydra-grid tfoot')!.textContent!)).toContain('7 000,000');
  });

  it('« Corriger »: an amount of the rates goes back to « proposed », the one of the paper stays (SD8)', async () => {
    const { f, http } = page(detail({ decomptes: [row], opening, openingLines: [{ key: '1|pose', quantity: 400 }] }));
    press('Corriger');
    f.detectChanges();
    await wait();
    const answer = { proposed: { ...start, retention: 1071, net: 8150.85 }, figures: start, account: { ...detail().account, left: 1721.85 }, knownCount: 0, known: 0, warnings: [], errors: [] };
    http.expectOne('/api/markets/m1/opening/preview').flush(answer);
    f.detectChanges();
    const value = (id: string) => (document.getElementById(id) as HTMLInputElement).value;
    expect(value('mo-retention')).toBe('1000');
    expect(value('mo-rs')).toBe('');
    press('Enregistrer la situation');
    const put = http.expectOne('/api/markets/m1/opening');
    expect(put.request.body).toEqual(jasmine.objectContaining({ number: 3, retention: 1000, rs: null, advanceRepaid: null, received: 9000, version: 1,
      lines: [{ key: '1|pose', quantity: 400 }] }));
  });
});

/** T114 (docs/modules/field/feuille-du-jour.md QT1): the quantities the site accepted are proposed, a person reads and saves. */
describe('Décompte: the quantities of the site (T114)', () => {
  it('proposes what is accepted and not billed yet, and leaves the other lines as typed', fakeAsync(() => {
    TestBed.configureTestingModule({ providers: [provideZoneChangeDetection(), provideRouter([]), provideHttpClient(), provideHttpClientTesting(), MessageService] });
    const f = TestBed.createComponent(DecompteFormComponent), http = TestBed.inject(HttpTestingController);
    f.componentInstance.show(detail(), '2026-12-31');
    f.detectChanges();
    tick(300);
    const line = { key: 'k1', articleNo: '1', designation: 'Pose', unit: 'ml', unitPrice: 20, marketQuantity: 1000, before: 100, period: 0, after: 100, periodAmount: 0, afterAmount: 2000, over: false, onSite: 112.5 };
    http.expectOne('/api/markets/m1/decomptes/preview?end=2026-12-31').flush({ lines: [line, { ...line, key: 'k2', before: 40, after: 40, onSite: 30 }, { ...line, key: 'k3', onSite: null }],
      figures: n2, warnings: [], errors: [] });
    f.detectChanges();
    const text = () => flat(document.body.textContent!);
    expect(text()).toContain('accepté sur le chantier 112,5');
    Array.from(document.querySelectorAll('button')).find(b => b.textContent!.includes('Prendre les quantités du chantier'))!.click();
    tick(300);
    const sent = http.expectOne('/api/markets/m1/decomptes/preview?end=2026-12-31');
    expect(sent.request.body).toEqual([{ key: 'k1', quantity: 12.5 }]);
    sent.flush({ lines: [], figures: n2, warnings: [], errors: [] });
    f.destroy();
    http.verify();
  }));
});
