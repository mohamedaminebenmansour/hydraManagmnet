import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideZoneChangeDetection } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { ActivatedRoute, convertToParamMap, provideRouter } from '@angular/router';
import { MessageService } from 'primeng/api';
import { BehaviorSubject } from 'rxjs';
import { buildPlaces } from '@app/core/modules/places';
import { PERM } from '@app/core/permissions';
import { ContractComponent } from './contract.component';
import { ContractsComponent } from './contracts.component';
import { ContractRequest, Detail } from './subcontract.api';
import { SUBCONTRACT_MANIFEST } from './subcontract.manifest';
import { STATES, contractErrors, readNumber, stateLook } from './subcontract-words';

const flat = (s: string) => s.replace(/[\s\u00a0\u202f]+/g, ' ').trim();

const request = (o: Partial<ContractRequest> = {}): ContractRequest => ({
  reference: 'ST-C-1', title: 'Pose du réseau', projectId: 'p', partyId: 's', signedOn: null, priceBasis: 'TTC', vatRate: 19, retentionRate: 5,
  advanceCapRate: 10, supplyRule: 'ASK', note: null, version: null,
  lines: [{ id: null, code: '1.1', designation: 'Terrassement', unit: 'm³', quantity: 5000, unitPrice: 8 }], ...o,
});

/** The example of doc 49 §2, as the server answers it (ST2). */
const detail = (o: Partial<Detail> = {}): Detail => ({
  contract: { id: 'c1', reference: 'ST-C-1', title: 'Pose du réseau', projectId: 'p', projectName: 'PRJ-A', partyId: 's', partyName: 'ST-1', signedOn: null,
    priceBasis: 'TTC', vatRate: 19, retentionRate: 5, advanceCapRate: 10, supplyRule: 'ASK', receivedOn: null, note: null, version: 3 },
  account: { contractAmount: 100000, works: 100000, vat: 0, worksTtc: 100000, retention: 5000, supplied: 9000, paidForHim: 10000, due: 76000, paid: 55000,
    inCircuit: 0, left: 21000, advancePaid: 0, advanceCap: 10000, aboveCap: false, toDecide: 0, toDecideCount: 0, offered: 0, state: 'TO_PAY' },
  sentence: ['Il reste 21 000,000 TND à payer à ST-1.', '2 attachements validés, travaux 100 000,000 TND (100 % du contrat).'],
  lines: [{ id: 'l1', position: 1, code: '1.1', designation: 'Terrassement', unit: 'm³', quantity: 5000, unitPrice: 8, amount: 40000, done: 5000,
    doneAmount: 40000, draft: 0, used: true }],
  attachments: [], charges: [], payments: [], rights: { write: true, validate: true, pay: true },
  bon: { amount: 21000, label: 'Situation n°2 — ST-C-1 — ST-1' }, advance: null, validatedCount: 2, draftId: null, ...o,
});

describe('Sous-traitants: words and checks (T24)', () => {
  it('names each state with a word and an icon, never a colour alone (DS-02)', () => {
    for (const s of Object.values(STATES)) { expect(s.label).toBeTruthy(); expect(s.look.icon).toMatch(/^pi-/); }
    expect(stateLook('ADVANCE').label).toBe('Avance en cours');
    expect(stateLook('TOO_MUCH_CAP').label).toBe('Trop payé');
    expect(stateLook('X').label).toBe('X');
  });

  it('reads numbers typed in French', () => {
    expect(readNumber('1 500,5')).toBe(1500.5);
    expect(readNumber('12.25')).toBe(12.25);
    expect(readNumber('')).toBeNull();
    expect(readNumber('abc')).toBeNull();
  });

  it('checks the contract form as the server does', () => {
    expect(contractErrors(request())).toEqual({});
    const e = contractErrors(request({ reference: ' ', projectId: null, retentionRate: 25, priceBasis: 'HT', vatRate: null,
      lines: [{ id: null, code: null, designation: 'x', unit: '', quantity: 0, unitPrice: -1 }] }));
    expect(Object.keys(e).sort()).toEqual(['line-0-designation', 'line-0-quantity', 'line-0-unit', 'line-0-unitPrice', 'projectId', 'reference',
      'retentionRate', 'vatRate']);
    expect(contractErrors(request({ lines: [] }))['lines']).toBe('Ajoutez au moins une ligne de prix.');
  });

  it('is the 5th tab of « Achats », and goes to « Chantiers » for who has no purchase page', () => {
    const places = buildPlaces([SUBCONTRACT_MANIFEST], e => e.perm === PERM.SUBCONTRACT_READ);
    expect(places.map(p => p.code)).toEqual(['chantiers']);
    expect(places[0].pages[0].path).toBe('/sous-traitants');
  });
});

describe('Sous-traitants pages (T24)', () => {
  const setup = (component: unknown, params: Record<string, string> = {}) => {
    TestBed.configureTestingModule({
      imports: [component as never],
      providers: [provideZoneChangeDetection(), provideRouter([]), provideHttpClient(), provideHttpClientTesting(), MessageService,
        { provide: ActivatedRoute, useValue: { paramMap: new BehaviorSubject(convertToParamMap(params)), queryParamMap: new BehaviorSubject(convertToParamMap({})) } }],
    });
  };

  it('the list: one row per contract, the total of the rows, « Nouveau contrat » for who may write', () => {
    setup(ContractsComponent);
    const f = TestBed.createComponent(ContractsComponent);
    const http = TestBed.inject(HttpTestingController);
    f.detectChanges();
    http.expectOne('/api/subcontracts').flush({ canWrite: true, rows: [
      { id: 'c1', reference: 'ST-C-1', title: 'Pose', projectId: 'p', projectName: 'PRJ-A', partyId: 's', partyName: 'ST-1', contractAmount: 100000, works: 100000,
        due: 76000, paid: 55000, left: 21000, state: 'TO_PAY', aboveCap: false, toDecide: 0, draft: false },
      { id: 'c2', reference: 'ST-C-2', title: 'Génie civil', projectId: 'p', projectName: 'PRJ-A', partyId: 't', partyName: 'ST-2', contractAmount: 50000, works: 0,
        due: 0, paid: 30000, left: -30000, state: 'TOO_MUCH_CAP', aboveCap: true, toDecide: 0, draft: true },
    ] });
    f.detectChanges();
    const el: HTMLElement = f.nativeElement;
    expect(el.querySelectorAll('hydra-grid tbody tr').length).toBe(2);
    expect(flat(el.querySelector('hydra-grid tfoot')!.textContent!)).toContain('-9 000,000');      // total of the filtered rows
    expect(flat(el.textContent!)).toContain('Trop payé');
    expect(flat(el.textContent!)).toContain('attachement en brouillon');
    expect(el.textContent).toContain('Nouveau contrat');
  });

  it('the account: « Reste à payer » first, the lines of ST1 in order, « Faire le bon » filled', () => {
    setup(ContractComponent, { id: 'c1' });
    const f = TestBed.createComponent(ContractComponent);
    const http = TestBed.inject(HttpTestingController);
    f.detectChanges();
    http.expectOne('/api/subcontracts/c1').flush(detail());
    f.detectChanges();
    const el: HTMLElement = f.nativeElement;
    expect(flat(el.querySelector('.left')!.textContent!)).toContain('21 000,000');
    const rows = Array.from(el.querySelectorAll('.account tr')).map(r => flat(r.textContent!));
    expect(rows.map(r => r.replace(/[−=]\s?/, '').split(' ')[0])).toEqual(['Travaux', 'Retenue', 'Fourni', 'Payé', 'Dû', 'Déjà', 'Reste']);
    expect(rows[1]).toContain('−5 000,000');
    expect(rows[6]).toContain('21 000,000');
    const bon = el.querySelector('a[href*="/tresorerie/operations/new"]') as HTMLAnchorElement;
    expect(decodeURIComponent(bon.href)).toContain('amount=21000');
    expect(decodeURIComponent(bon.href)).toContain('label=Situation n°2 — ST-C-1 — ST-1');
    expect(el.textContent).toContain('Relevé PDF');
  });

  it('paid too much: red, the advance said, no bon (ST9, ST10)', () => {
    setup(ContractComponent, { id: 'c2' });
    const f = TestBed.createComponent(ContractComponent);
    const http = TestBed.inject(HttpTestingController);
    f.detectChanges();
    http.expectOne('/api/subcontracts/c2').flush(detail({ bon: null, account: { ...detail().account, due: 0, paid: 30000, left: -30000, advancePaid: 30000,
      aboveCap: true, state: 'TOO_MUCH_CAP' } }));
    f.detectChanges();
    const el: HTMLElement = f.nativeElement;
    expect(el.querySelector('.left.bad')).toBeTruthy();
    expect(el.querySelector('a[href*="/tresorerie/operations/new"]')).toBeNull();
    expect(flat(el.querySelector('.notice.bad')!.textContent!)).toContain("Payé d'avance, pas encore couvert par des travaux : 30 000,000 TND");
  });
});
