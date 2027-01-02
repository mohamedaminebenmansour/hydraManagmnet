import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideZoneChangeDetection } from '@angular/core';
import { TestBed, fakeAsync, tick } from '@angular/core/testing';
import { ActivatedRoute, convertToParamMap, provideRouter } from '@angular/router';
import { MessageService } from 'primeng/api';
import { BehaviorSubject } from 'rxjs';
import { buildPlaces } from '@app/core/modules/places';
import { PERM } from '@app/core/permissions';
import { AmendmentFormComponent } from './amendment-form.component';
import { AttachmentFormComponent } from './attachment-form.component';
import { ContractComponent } from './contract.component';
import { ContractFormComponent } from './contract-form.component';
import { ContractsComponent } from './contracts.component';
import { ReleaseFormComponent } from './release-form.component';
import { RetentionAskComponent } from './retention-ask.component';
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
    priceBasis: 'TTC', vatRate: 19, retentionRate: 5, advanceCapRate: 10, supplyRule: 'ASK', receivedOn: null, note: null, version: 3,
    releaseBasis: null, releaseRef: null },
  account: { contractAmount: 100000, works: 100000, vat: 0, worksTtc: 100000, retention: 5000, supplied: 9000, paidForHim: 10000, due: 76000, paid: 55000,
    inCircuit: 0, left: 21000, advancePaid: 0, advanceCap: 10000, aboveCap: false, toDecide: 0, toDecideCount: 0, offered: 0, handed: 0, state: 'TO_PAY' },
  sentence: ['Il reste 21 000,000 TND à payer à ST-1.', '2 attachements validés, travaux 100 000,000 TND (100 % du contrat).'],
  lines: [{ id: 'l1', position: 1, code: '1.1', designation: 'Terrassement', unit: 'm³', quantity: 5000, unitPrice: 8, amount: 40000, done: 5000,
    doneAmount: 40000, draft: 0, used: true, amended: 0, addedBy: null }],
  attachments: [], charges: [], payments: [], rights: { write: true, validate: true, pay: true },
  bon: { amount: 21000, label: 'Situation n°2 — ST-C-1 — ST-1' }, advance: null, validatedCount: 2, draftId: null, amendments: [], handed: [], ...o,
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

  it('the account: « Reste à payer » first, the lines of ST1 in order, « Demander le paiement » filled', () => {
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

describe('Sous-traitants: avenant and stock given to him (T24b)', () => {
  const setup = (component: unknown, params: Record<string, string> = {}, query: Record<string, string> = {}) => {
    TestBed.configureTestingModule({
      imports: [component as never],
      providers: [provideZoneChangeDetection(), provideRouter([]), provideHttpClient(), provideHttpClientTesting(), MessageService,
        { provide: ActivatedRoute, useValue: { paramMap: new BehaviorSubject(convertToParamMap(params)), queryParamMap: new BehaviorSubject(convertToParamMap(query)) } }],
    });
  };
  const two = (): Detail => detail({ lines: [...detail().lines, { id: 'l2', position: 2, code: '2.1', designation: 'Pose PEHD', unit: 'ml', quantity: 5000, unitPrice: 12,
    amount: 60000, done: 1500, doneAmount: 18000, draft: 0, used: true, amended: 0, addedBy: null }] });
  const type = (el: HTMLElement, i: number, value: string) => {
    const input = el.querySelectorAll<HTMLInputElement>('.moves input')[i];
    input.value = value;
    input.dispatchEvent(new Event('input'));
  };

  it('the avenant moves a quantity, never below what is validated, adds lines, and says the new amount (ST13)', () => {
    setup(AmendmentFormComponent);
    const f = TestBed.createComponent(AmendmentFormComponent);
    const http = TestBed.inject(HttpTestingController);
    f.componentInstance.show(two(), '2026-12-21');
    f.detectChanges();
    const el: HTMLElement = document.body;
    type(el, 0, '1 000');
    type(el, 1, '-4000');                                                               // 1 000 ml < 1 500 validated
    f.detectChanges();
    expect(flat(el.querySelector('.moves li.bad')!.textContent!)).toContain('Moins que le cumul validé (1 500 ml)');
    expect(flat(el.querySelector('.change strong')!.textContent!)).toBe('100 000,000 → 60 000,000');
    type(el, 1, '');
    const obj = el.querySelector<HTMLInputElement>('#am-object')!;
    obj.value = 'Extension du réseau';
    obj.dispatchEvent(new Event('input'));
    f.detectChanges();
    expect(flat(el.querySelector('.change strong')!.textContent!)).toBe('100 000,000 → 108 000,000');
    (Array.from(el.querySelectorAll('hydra-panel button')).find(b => b.textContent!.includes("Enregistrer l'avenant")) as HTMLButtonElement).click();
    const req = http.expectOne('/api/subcontracts/c1/amendments');
    expect(req.request.body).toEqual({ signedOn: '2026-12-21', object: 'Extension du réseau', version: 3, lines: [],
      deltas: [{ contractLineId: 'l1', quantity: 1000 }] });
  });

  it('once an attachement is validated, « Modifier le contrat » sends no lines: they change by an avenant', () => {
    setup(ContractFormComponent);
    const f = TestBed.createComponent(ContractFormComponent);
    const http = TestBed.inject(HttpTestingController);
    f.componentInstance.show(detail());
    f.detectChanges();
    http.expectOne('/api/subcontracts/options').flush({ projects: [{ id: 'p', label: 'PRJ-A' }], parties: [{ id: 's', label: 'ST-1' }] });
    f.detectChanges();
    expect(flat(document.body.textContent!)).toContain('les lignes changent par un avenant');
    expect(document.body.querySelector('app-lines-editor')).toBeNull();
    (Array.from(document.body.querySelectorAll('hydra-panel button')).find(b => flat(b.textContent!) === 'Enregistrer') as HTMLButtonElement).click();
    expect(http.expectOne('/api/subcontracts/c1').request.body.lines).toBeNull();
  });

  it('a stock exit given to him waits on the account and is linked in one click at the proposed price (ST14)', () => {
    setup(ContractComponent, { id: 'c1' }, { onglet: 'deductions' });
    const f = TestBed.createComponent(ContractComponent);
    const http = TestBed.inject(HttpTestingController);
    f.detectChanges();
    http.expectOne('/api/subcontracts/c1').flush(detail({ account: { ...detail().account, handed: 1, state: 'TO_DECIDE' },
      handed: [{ source: 'STOCK', refId: 'm1', date: '2026-12-10', label: 'Sable 0/4', who: 'ST-1', quantity: 24, unit: 'm3', amount: 1080, price: 45,
        priceRule: 'Dernier prix de commande BC-7', mine: true }] }));
    f.detectChanges();
    const el: HTMLElement = f.nativeElement;
    expect(flat(el.textContent!)).toContain('Pour ST-1, pas encore rattaché');
    expect(flat(el.querySelector('.handed')!.textContent!)).toContain('1 080,000 TND');
    expect(el.textContent).toContain('Déductions (1)');
    (Array.from(el.querySelectorAll('.handed button')).find(b => b.textContent!.includes('Rattacher')) as HTMLButtonElement).click();
    expect(http.expectOne('/api/subcontracts/c1/charges').request.body).toEqual({ source: 'STOCK', refId: 'm1', unitPrice: 45, note: null });
  });
  it('a payment made for him waits beside the stock exits and is linked without a price (ST16)', () => {
    setup(ContractComponent, { id: 'c1' }, { onglet: 'deductions' });
    const f = TestBed.createComponent(ContractComponent);
    const http = TestBed.inject(HttpTestingController);
    f.detectChanges();
    http.expectOne('/api/subcontracts/c1').flush(detail({ account: { ...detail().account, handed: 2, state: 'TO_DECIDE' },
      handed: [{ source: 'STOCK', refId: 'm1', date: '2026-12-10', label: 'Sable 0/4', who: 'ST-1', quantity: 24, unit: 'm3', amount: 1080, price: 45,
        priceRule: 'Dernier prix de commande BC-7', mine: true },
        { source: 'PAYMENT', refId: 'p9', date: '2026-12-11', label: 'Location pelle (BP-12)', who: 'Loueur', quantity: null, unit: null, amount: 1190, price: null,
          priceRule: null, mine: true }] }));
    f.detectChanges();
    const el: HTMLElement = f.nativeElement;
    const card = Array.from(el.querySelectorAll('.handed')).find(c => c.textContent!.includes('Payé pour lui')) as HTMLElement;
    expect(flat(card.textContent!)).toContain('payé à Loueur');
    expect(flat(card.textContent!)).toContain('1 190,000 TND');
    expect(card.querySelector('input')).toBeNull();
    (Array.from(card.querySelectorAll('button')).find(b => b.textContent!.includes('Rattacher')) as HTMLButtonElement).click();
    expect(http.expectOne('/api/subcontracts/c1/charges').request.body).toEqual({ source: 'PAYMENT', refId: 'p9', unitPrice: null, note: null });
    expect((f.componentInstance as unknown as { handedText: () => string }).handedText())
      .toBe('1 sortie de stock et 1 paiement pour ST-1 : pas encore sur son compte.');
  });

  it('the retention is released with its reason; a bank guarantee needs its number (ST17)', () => {
    setup(ContractComponent, { id: 'c1' }, { onglet: 'travaux' });
    const f = TestBed.createComponent(ContractComponent);
    const http = TestBed.inject(HttpTestingController);
    f.detectChanges();
    http.expectOne('/api/subcontracts/c1').flush(detail());
    f.detectChanges();
    const el: HTMLElement = f.nativeElement;
    (Array.from(el.querySelectorAll('button')).find(b => b.textContent!.includes('Libérer la retenue')) as HTMLButtonElement).click();
    f.detectChanges();
    const panel = document.querySelector('app-release-form') as HTMLElement;
    expect(flat(panel.textContent!)).toContain('Retenue gardée : 5 000,000 TND');
    (Array.from(panel.querySelectorAll('input[type=radio]')).find(r => (r as HTMLInputElement).value === 'CAUTION') as HTMLInputElement).click();
    f.detectChanges();
    const save = () => (Array.from(panel.querySelectorAll('button')).filter(b => b.textContent!.includes('Libérer la retenue')).pop() as HTMLButtonElement).click();
    save(); f.detectChanges();
    http.expectNone('/api/subcontracts/c1/reception');
    expect(panel.textContent).toContain('Écrivez le numéro de la caution bancaire.');
    const ref = panel.querySelector('#rl-ref') as HTMLInputElement;
    ref.value = 'CB-7'; ref.dispatchEvent(new Event('input'));
    save();
    const body = http.expectOne('/api/subcontracts/c1/reception').request.body;
    expect(body.basis).toBe('CAUTION');
    expect(body.reference).toBe('CB-7');
    expect(body.version).toBe(3);
  });

  it('without the number of the PV, the reason the company asks is written before the retention is freed (T431)', () => {
    setup(ContractComponent, { id: 'c1' }, { onglet: 'travaux' });
    const f = TestBed.createComponent(ContractComponent);
    const http = TestBed.inject(HttpTestingController);
    f.detectChanges();
    http.expectOne('/api/subcontracts/c1').flush(detail());
    f.detectChanges();
    const el: HTMLElement = f.nativeElement;
    (Array.from(el.querySelectorAll('button')).find(b => b.textContent!.includes('Libérer la retenue')) as HTMLButtonElement).click();
    http.expectOne('/api/subcontracts/c1/reception/points').flush([{ code: 'SUB_RETENTION_FREE', mode: 'REASON', text: 'Aucun papier ne prouve la réception.', instead: null }]);
    f.detectChanges();
    const panel = document.querySelector('app-release-form') as HTMLElement;
    const pick = Array.from(panel.querySelectorAll('input[type=radio]')).find(r => (r as HTMLInputElement).value === 'RECEPTION_DEFINITIVE') as HTMLInputElement;
    pick.click(); f.detectChanges();
    expect(panel.textContent).toContain('Aucun papier ne prouve la réception.');
    const save = () => (Array.from(panel.querySelectorAll('button')).filter(b => b.textContent!.includes('Libérer la retenue')).pop() as HTMLButtonElement).click();
    save();
    http.expectNone('/api/subcontracts/c1/reception');
    const why = panel.querySelector('#cp-reason') as HTMLTextAreaElement;
    why.value = 'PV signé, scan demain'; why.dispatchEvent(new Event('input'));
    save();
    expect(http.expectOne('/api/subcontracts/c1/reception').request.body.reason).toBe('PV signé, scan demain');
  });

  it('a released retention says why on the account (ST17)', () => {
    setup(ContractComponent, { id: 'c1' });
    const f = TestBed.createComponent(ContractComponent);
    const http = TestBed.inject(HttpTestingController);
    f.detectChanges();
    http.expectOne('/api/subcontracts/c1').flush(detail({ contract: { ...detail().contract, receivedOn: '2026-12-21', releaseBasis: 'CAUTION', releaseRef: 'CB-7' } }));
    f.detectChanges();
    expect(flat(f.nativeElement.textContent)).toContain('Retenue de garantie libérée le 21/12/2026 (caution bancaire n° CB-7)');
  });
});

describe('Sous-traitants: starting position (T55)', () => {
  const wait = () => new Promise(r => setTimeout(r, 350));
  const page = (d: Detail) => {
    TestBed.configureTestingModule({
      imports: [ContractComponent],
      providers: [provideZoneChangeDetection(), provideRouter([]), provideHttpClient(), provideHttpClientTesting(), MessageService,
        { provide: ActivatedRoute, useValue: { paramMap: new BehaviorSubject(convertToParamMap({ id: 'c1' })), queryParamMap: new BehaviorSubject(convertToParamMap({})) } }],
    });
    const f = TestBed.createComponent(ContractComponent), http = TestBed.inject(HttpTestingController);
    f.detectChanges();
    http.expectOne('/api/subcontracts/c1').flush(d);
    f.detectChanges();
    return { f, http, el: f.nativeElement as HTMLElement };
  };
  const press = (label: string) => Array.from(document.querySelectorAll<HTMLElement>('button')).find(b => b.textContent!.includes(label))!.click();
  const type = (id: string, v: string) => { const i = document.getElementById(id) as HTMLInputElement; i.value = v; i.dispatchEvent(new Event('input')); };
  const opening = { id: 'o', asOf: '2026-11-30', number: 4, paid: 20000, supplied: 3000, paidFor: 1000, note: null, reason: null, recordedBy: 'Gérant',
    recordedAt: '2026-12-01T08:00:00Z', version: 1, editable: true };

  it('is offered while nothing is entered; the balance is shown before saving, then the numbers of the paper are sent', async () => {
    const { f, http, el } = page(detail({ canOpen: true, validatedCount: 0, bon: null }));
    expect(el.textContent).toContain('commencé avant HYDRA');
    press('Saisir la situation de départ');
    f.detectChanges();
    type('op-number', '4');
    type('op-paid', '20 000');
    await wait();
    const ask = http.expectOne('/api/subcontracts/c1/opening/preview');                                    // one call for the three changes
    expect(ask.request.body).toEqual(jasmine.objectContaining({ number: 4, paid: 20000, supplied: 0, version: null }));
    ask.flush({ account: { ...detail().account, left: 8300 }, knownCount: 1, known: 15000, warnings: [], errors: [] });
    f.detectChanges();
    expect(flat(document.querySelector('.result .main')!.textContent!)).toContain('8 300,000 TND');
    expect(flat(document.body.textContent!)).toContain('HYDRA a déjà 1 paiement jusqu\'à ce jour (15 000,000 TND)');
    press('Enregistrer la situation');
    const put = http.expectOne('/api/subcontracts/c1/opening');
    expect(put.request.method).toBe('PUT');
    put.flush(null);
    http.expectOne('/api/subcontracts/c1');                                                                // the page is read again
  });

  it('is said on the account; what it already holds is not in the total of the payments', () => {
    const pay = { number: null, date: '2026-11-30', label: 'Paiement' };
    const { f, el } = page(detail({ opening, openingNotices: ['1 paiement daté jusqu\'au 30/11/2026'], validatedCount: 2, payments: [
      { ...pay, id: '1', amount: 20000, state: 'OPENING' }, { ...pay, id: '2', amount: 15000, state: 'COVERED' }, { ...pay, id: '3', amount: 5000, state: 'PAID' }] }));
    expect(flat(el.textContent!)).toContain('Situation de départ au 30/11/2026, attachement n°4, saisie par Gérant');
    expect(flat(el.textContent!)).toContain('Situation de départ n°4 + 1 attachement validé');
    expect(flat(el.textContent!)).toContain('dont 20 000,000 TND avant HYDRA');
    expect(el.querySelector('.notice.wait')!.textContent).toContain('1 paiement daté');
    f.componentInstance['tab'].set('paiements');
    f.detectChanges();
    expect(flat(el.querySelector('hydra-grid tfoot')!.textContent!)).toContain('25 000,000');
    expect(el.textContent).toContain('Déjà compris');
  });

  it('money he gives back is below zero, said on the account and in its row (T295)', () => {
    const pay = { number: null, date: '2026-12-01', label: 'Paiement' };
    const { f, el } = page(detail({ payments: [{ ...pay, id: '1', amount: 5000, state: 'PAID' }, { ...pay, id: '2', amount: -1200, state: 'GIVEN_BACK' }] }));
    expect(flat(el.textContent!)).toContain('1 200,000 TND rendus par lui, déjà enlevés');
    f.componentInstance['tab'].set('paiements');
    f.detectChanges();
    expect(el.textContent).toContain('Rendu');
    expect(flat(el.querySelector('hydra-grid tfoot')!.textContent!)).toContain('3 800,000');
  });

  it('after another attachement: only the amounts, and a reason is asked (SD6)', async () => {
    const { f, http } = page(detail({ opening: { ...opening, editable: false } }));
    press('Corriger');
    f.detectChanges();
    expect((document.getElementById('op-number') as HTMLInputElement).disabled).toBeTrue();
    expect((document.getElementById('op-paid') as HTMLInputElement).disabled).toBeFalse();
    expect(document.body.textContent).not.toContain('Retirer la situation');
    press('Enregistrer la situation');
    f.detectChanges();
    http.expectNone('/api/subcontracts/c1/opening');
    expect(document.body.textContent).toContain('Écrivez le motif');
  });
});

/** T114 (docs/modules/field/feuille-du-jour.md QT1): the quantities the site accepted are proposed, a person reads and saves. */
describe('Attachement: the quantities of the site (T114)', () => {
  it('proposes what is accepted and not validated yet, and leaves the other lines as typed', fakeAsync(() => {
    TestBed.configureTestingModule({ providers: [provideZoneChangeDetection(), provideRouter([]), provideHttpClient(), provideHttpClientTesting(), MessageService] });
    const f = TestBed.createComponent(AttachmentFormComponent), http = TestBed.inject(HttpTestingController);
    f.componentInstance.show(detail(), '2026-12-31');
    f.detectChanges();
    tick(300);
    const line = { contractLineId: 'k1', designation: 'Fouille', unit: 'm³', unitPrice: 8, contractQuantity: 1000, before: 100, period: 0, after: 100, periodAmount: 0, afterAmount: 800, over: false, onSite: 112.5, unnamed: 7 };
    http.expectOne('/api/subcontracts/c1/attachments/preview?end=2026-12-31').flush({ lines: [line, { ...line, contractLineId: 'k2', before: 40, after: 40, onSite: 30 }, { ...line, contractLineId: 'k3', onSite: null }],
      warnings: [], errors: [] });
    f.detectChanges();
    const text = () => flat(document.body.textContent!);
    expect(text()).toContain('accepté sur le chantier 112,5');
    expect(text()).toContain('7 m³ acceptés sans dire qui les a faits');
    Array.from(document.querySelectorAll('button')).find(b => b.textContent!.includes('Prendre les quantités du chantier'))!.click();
    tick(300);
    const sent = http.expectOne('/api/subcontracts/c1/attachments/preview?end=2026-12-31');
    expect(sent.request.body).toEqual([{ contractLineId: 'k1', quantity: 12.5 }]);
    sent.flush({ lines: [], warnings: [], errors: [] });
    f.destroy();
    http.verify();
  }));
});

/** T459 (docs/modules/subcontract/corriger-un-attachement.md CA1): the person writes the right total, the page finds the difference. */
describe('Attachement: correct a validated quantity (T459)', () => {
  it('sends the difference, more or less, and nothing for an unchanged line', fakeAsync(() => {
    TestBed.configureTestingModule({ providers: [provideZoneChangeDetection(), provideRouter([]), provideHttpClient(), provideHttpClientTesting(), MessageService] });
    const f = TestBed.createComponent(AttachmentFormComponent), http = TestBed.inject(HttpTestingController);
    f.componentInstance.show(detail({ validatedCount: 1 }), '2026-12-31');
    f.componentInstance.correct('n° 1');
    f.detectChanges();
    tick(300);
    const line = { contractLineId: 'k1', designation: 'Fouille', unit: 'm³', unitPrice: 8, contractQuantity: 1000, before: 100.5, period: 0, after: 100.5, periodAmount: 0, afterAmount: 804, over: false, onSite: null, unnamed: 0 };
    http.expectOne('/api/subcontracts/c1/attachments/preview?end=2026-12-31').flush({ lines: [line, { ...line, contractLineId: 'k2' }], warnings: [], errors: [] });
    f.detectChanges();
    const cells = Array.from(document.querySelectorAll<HTMLInputElement>('input.num'));
    expect(cells.map(c => c.value)).toEqual(['100,5', '100,5']);
    expect(flat(document.body.textContent!)).toContain("L'ancien attachement ne change pas");
    cells[0].value = '60,25';
    cells[0].dispatchEvent(new Event('input'));
    tick(300);
    const sent = http.expectOne('/api/subcontracts/c1/attachments/preview?end=2026-12-31');
    expect(sent.request.body).toEqual([{ contractLineId: 'k1', quantity: -40.25 }]);
    sent.flush({ lines: [], warnings: [], errors: [] });
    f.destroy();
    http.verify();
  }));
});

/** T442 (docs/modules/subcontract/au-dessus-du-contrat.md AC3): work above the contract, confirmed by a second person. */
describe('Attachement above the contract (T442)', () => {
  it('the second person reads who asked and why, and confirms without writing the draft again', fakeAsync(() => {
    TestBed.configureTestingModule({ providers: [provideZoneChangeDetection(), provideRouter([]), provideHttpClient(), provideHttpClientTesting(), MessageService] });
    const f = TestBed.createComponent(AttachmentFormComponent), http = TestBed.inject(HttpTestingController);
    const draft = { id: 'a1', number: 2, periodEnd: '2026-12-31', status: 'DRAFT' as const, periodAmount: 1000, cumulAmount: 1000, note: null, validatedBy: null, validatedAt: null, version: 4,
      lines: [{ contractLineId: 'l1', quantity: 7000 }], overBy: 'Ali M.', overReason: 'Le client a demandé plus' };
    f.componentInstance.show(detail({ attachments: [draft], draftId: 'a1' }), '2026-12-31');
    f.detectChanges();
    tick(300);
    http.match(r => r.url.includes('/preview')).forEach(r => r.flush({ lines: [], warnings: [], errors: [], points: [{ code: 'SUB_OVER', mode: 'SECOND', label: 'Plus que le contrat', text: 'Cumul 7 000 m³ pour 5 000.' }] }));
    f.detectChanges();
    expect(flat(document.body.textContent!)).toContain('Ali M. demande de dépasser le contrat');
    (Array.from(document.querySelectorAll('button')).find(b => b.textContent!.includes('Confirmer le dépassement')) as HTMLButtonElement).click();
    expect(http.expectOne('/api/subcontracts/attachments/a1/validate?version=4').request.body).toEqual({ reason: 'Le client a demandé plus' });
    f.destroy();
  }));
});

/** T443 (docs/modules/subcontract/retenue-rendue.md): the retention is asked with its paper, the gérant answers. */
describe('The retention given back (T443)', () => {
  const ask = { id: 'k1', status: 'OPEN' as const, basis: 'RECEPTION_DEFINITIVE' as const, day: '2026-12-01', reference: '12', documentId: null, amount: 360, donePercent: 15.2, reason: null, askedBy: 'Ali M.', askedAt: '2026-12-02T10:00:00Z',
    answer: null, decidedBy: null, decidedAt: null, mine: false, mayDecide: true };
  const state = { kept: 360, donePercent: 15.2, notFinished: 'Le contrat n\'est pas fini : 15,2 % est fait.', backDays: 120, backOn: '2027-03-31', needsGerant: false, last: ask };
  const open = (d: Detail) => {
    TestBed.configureTestingModule({ providers: [provideZoneChangeDetection(), provideRouter([]), provideHttpClient(), provideHttpClientTesting(), MessageService] });
    const f = TestBed.createComponent(RetentionAskComponent);
    f.componentRef.setInput('detail', d);
    f.detectChanges();
    return { f, el: f.nativeElement as HTMLElement, http: TestBed.inject(HttpTestingController) };
  };
  const press = (el: HTMLElement, label: string) => (Array.from(el.querySelectorAll('button')).find(b => b.textContent!.includes(label)) as HTMLButtonElement).click();

  it('the gérant reads the amount, the part done, the paper and the day, and answers in one press', () => {
    const { el, http } = open(detail({ retention: state }));
    const text = flat(el.textContent!);
    for (const t of ['360,000 TND', 'PV de réception n° 12, du 01/12/2026', '15,2 % est fait', '31/03/2027', 'Aucun fichier joint']) expect(text).toContain(t);
    press(el, 'Confirmer');
    http.expectOne('/api/subcontracts/reception/k1/confirm').flush(null);
  });

  it('who asked may only take the question back', () => {
    const { el } = open(detail({ retention: { ...state, last: { ...ask, mine: true, mayDecide: false } } }));
    expect(el.textContent).not.toContain('Confirmer');
    expect(el.textContent).toContain('Retirer ma demande');
  });

  it('the PV without its file goes nowhere; with it, the paper leaves with the question', () => {
    TestBed.configureTestingModule({ providers: [provideZoneChangeDetection(), provideRouter([]), provideHttpClient(), provideHttpClientTesting(), MessageService] });
    const f = TestBed.createComponent(ReleaseFormComponent), http = TestBed.inject(HttpTestingController);
    f.componentInstance.show(detail({ retention: { ...state, needsGerant: true, last: null } }), '2026-12-31');
    http.expectOne('/api/subcontracts/c1/reception/points').flush([{ code: 'SUB_RETENTION_FREE', mode: 'BLOCK', label: 'x', text: 'Il faut le PV.' }]);
    f.componentInstance['ref'].set('PV 12');
    f.detectChanges();
    expect(document.body.textContent).toContain('Il faut le PV.');
    press(document.body, 'Demander au gérant');
    http.expectNone(r => r.url.includes('/reception'));
    f.componentInstance['file'].set(new File(['x'], 'pv.pdf', { type: 'application/pdf' }));
    f.detectChanges();
    press(document.body, 'Demander au gérant');
    const sent = http.expectOne('/api/subcontracts/c1/reception/paper').request.body as FormData;
    expect((sent.get('paper') as File).name).toBe('pv.pdf');
    f.destroy();
  });
});

