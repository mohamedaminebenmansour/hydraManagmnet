import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, TestRequest, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed, fakeAsync, flush, tick } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { MessageService } from 'primeng/api';
import { AuthService } from '@app/core/auth.service';
import { OperationFormComponent } from './operation-form.component';
import { OperationResult, Prepared } from './operation.api';
import { OperationStart } from './operation.state';

const INVOICE = { id: 'f1', reference: 'FA-112', dueDate: '2026-12-12', leftToPay: 1190, projectId: 'p1', projectName: 'PRJ-A' };
const PREPARED: Prepared = { accountId: 'b1', accountOrigin: 'Votre dernier compte', partyId: null, partyName: null, partyType: null, projectId: null, projectName: null,
  bcId: null, amount: null, amountOrigin: null, label: null, partLabel: null, paymentMode: null, invoice: null, openInvoices: [] };
const OF_INVOICE: Prepared = { ...PREPARED, partyId: 's1', partyName: 'Fournisseur A', partyType: 'SUPPLIER', projectId: 'p1', projectName: 'PRJ-A', amount: 1190,
  label: 'Facture FA-112, solde', partLabel: 'Facture FA-112, versement 2', invoice: INVOICE };
const SETTINGS = { title: 'BON', footer: null, paper: 'A5', hidden: [], fields: [], version: 0, modes: [{ id: 'm1', kind: 'VIREMENT', label: 'Virement', proof: 'BANK', active: true, fields: [] }] };

describe('T21: one form for all money', () => {
  let http: HttpTestingController;
  let f: ComponentFixture<OperationFormComponent>;
  let done: OperationResult | null;
  let may: Set<string>;
  /** T101: what the server proposes to keep. */
  let withholding: unknown;
  /** D249: the checks that want a reason. */
  let points: unknown[];
  let missing: unknown;
  /** T432: the company writes its bon by hand. */
  let own: boolean;

  beforeEach(() => {
    may = new Set(['CASH_DRAFT', 'CASH_SUBMIT', 'CASH_POST']);
    localStorage.removeItem('hydra.pay.lastMode.ALL'); localStorage.removeItem('hydra.pay.lastMode.VIREMENT');
    TestBed.configureTestingModule({ imports: [OperationFormComponent], providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([]), MessageService,
      { provide: AuthService, useValue: { can: (p: string) => may.has(p), me: () => null } }] });
    http = TestBed.inject(HttpTestingController);
    done = null;
    withholding = null;
    points = [];
    missing = null;
    own = false;
  });

  /** Answers every waiting request with what the test gives, else with nothing special. */
  const RULES = [{ id: 'r1', name: 'Société à 20 %', family: 'WITHHOLDING', mode: 'PERCENT', value: 1, inVatBase: false, from: 1000 }];
  const answer = (prepared: Prepared, lines: unknown[] = []) => {
    const one = (r: TestRequest) => {
      if (r.cancelled) return;
      const url = r.request.url;
      if (url === '/api/cash/pots') r.flush([{ id: 'b1', type: 'BANK', name: 'BQ-1', active: true }, { id: 'x1', type: 'PROJECT', projectId: 'p1', name: 'Caisse PRJ-A', active: true }]);
      else if (url === '/api/projects/options') r.flush([{ id: 'p1', name: 'PRJ-A' }, { id: 'p2', name: 'PRJ-B' }]);
      else if (url.endsWith('/payment-settings')) r.flush({ ...SETTINGS, own });
      else if (url.endsWith('/prepare')) r.flush(prepared);
      else if (url.endsWith('/check')) r.flush({ lines, canSend: !lines.some(l => (l as { level: string }).level === 'BLOCK'), canPost: true, withholding, points, missing, rules: withholding ? RULES : [] });
      else r.flush([]);
    };
    for (let i = 0; i < 4; i++) { http.match(r => r.method === 'GET').forEach(one); f.detectChanges(); tick(350); }
  };
  const open = (start: OperationStart, prepared: Prepared, lines: unknown[] = []) => {
    f = TestBed.createComponent(OperationFormComponent);
    f.componentRef.setInput('start', start);
    f.componentInstance.done.subscribe(r => done = r);
    f.detectChanges();
    answer(prepared, lines);
  };
  const main = () => f.nativeElement.querySelector('button.main') as HTMLButtonElement;
  const click = (b: HTMLElement) => { b.click(); f.detectChanges(); };

  it('asks the number and the photo of the bon only in a company that writes its own (T432)', fakeAsync(() => {
    open({}, PREPARED);
    expect(f.nativeElement.querySelector('#op-own')).toBeNull();
    expect(f.nativeElement.querySelector('#op-paper')).not.toBeNull();
    f.destroy(); own = true;
    open({}, PREPARED);
    expect(f.nativeElement.querySelector('#op-own')).not.toBeNull();
    expect(f.nativeElement.querySelector('#op-paper')).withContext('asked once').toBeNull();
    expect(f.nativeElement.querySelectorAll('input[type=file]').length).withContext('one place for one photo').toBe(1);
    flush();
  }));

  it('from the bank a transfer is proposed first, from a box cash (T200)', fakeAsync(() => {
    open({}, PREPARED);
    const s = f.componentInstance['s'];
    expect(s.firstMode()).toBe('VIREMENT');
    s.from.set('x1');
    expect(s.firstMode()).toBe('ESPECE');
    s.usualMode.set('CHEQUE');
    expect(s.firstMode()).toBe('CHEQUE');
    s.usualMode.set(null);
    flush();
  }));

  it('a check of the company asks why before the payment leaves (D249)', fakeAsync(() => {
    points = [{ code: 'PAY_CHEQUE', mode: 'REASON', label: 'Chèque déjà utilisé', text: 'Le chèque n° 12 de ce compte est déjà utilisé.' }];
    open({ factureId: 'f1' }, OF_INVOICE);
    expect(f.nativeElement.textContent).toContain('déjà utilisé');
    click(main());
    http.expectNone(x => x.method === 'POST');
    const why = f.nativeElement.querySelector('#cp-reason') as HTMLTextAreaElement;
    why.value = 'Premier chèque déchiré';
    why.dispatchEvent(new Event('input'));
    f.detectChanges();
    click(main());
    expect(http.expectOne(x => x.method === 'POST' && x.url === '/api/cash/operations').request.body.controlReason).toBe('Premier chèque déchiré');
    flush();
  }));

  it('an invoice: everything is there, one click sends it, the button says the amount', fakeAsync(() => {
    open({ factureId: 'f1' }, OF_INVOICE);
    expect(main().textContent).toContain('Envoyer 1\u00a0190,000 TND');
    expect(f.nativeElement.querySelector('hydra-choice')).withContext('the kind is not asked').toBeNull();
    click(main());
    const r = http.expectOne(x => x.method === 'POST' && x.url === '/api/cash/operations');
    expect(r.request.body).toEqual(jasmine.objectContaining({ kind: 'OUT', send: true, amount: 1190, fromPotId: 'b1', projectId: 'p1', partyId: 's1', factureId: 'f1',
      label: 'Facture FA-112, solde', noInvoiceReason: null, mode: { modeId: 'm1', details: {} } }));
    click(main());
    http.expectNone(x => x.method === 'POST');                           // busy: a double click sends nothing
    r.flush({ id: 'm1', state: 'SENT', warnings: [] });
    expect(done!.state).toBe('SENT');
    flush();
  }));

  it('a part of an invoice changes the wording, but never the words of the person', fakeAsync(() => {
    open({ factureId: 'f1' }, OF_INVOICE);
    const s = f.componentInstance.s;
    s.amount.set(500); s.followAmount();
    expect(s.label()).toBe('Facture FA-112, versement 2');
    s.label.set('Acompte négocié'); s.amount.set(1190); s.followAmount();
    expect(s.label()).toBe('Acompte négocié');
    s.amount.set(1190.001);
    expect(s.problems().amount).toContain('dépasse');
    flush();
  }));

  it('without an invoice the amount and the chantier stay empty, and errors wait for the first try', fakeAsync(() => {
    open({ partyId: 's1' }, { ...PREPARED, partyId: 's1', partyName: 'Fournisseur A', partyType: 'SUPPLIER', openInvoices: [INVOICE] });
    const s = f.componentInstance.s;
    expect(s.amount()).toBeNull();
    expect(s.project()).toBeNull();
    expect(f.nativeElement.textContent).toContain('Une facture est à payer');
    expect(f.nativeElement.querySelector('.bad')).toBeNull();
    click(main());
    http.expectNone(x => x.method === 'POST');
    const text = f.nativeElement.textContent;
    for (const m of ['Saisissez le montant', 'Choisissez le chantier', "Expliquez pourquoi il n'y a pas de facture"]) expect(text).toContain(m);
    flush();
  }));

  it('a lost answer is sent again with the same key', fakeAsync(() => {
    open({ factureId: 'f1' }, OF_INVOICE);
    click(main());
    const first = http.expectOne(x => x.method === 'POST');
    first.error(new ProgressEvent('offline'));
    f.detectChanges(); tick();
    expect(f.nativeElement.querySelector('.refused').textContent).toContain('rien ne sera payé deux fois');
    click(main());
    expect(http.expectOne(x => x.method === 'POST').request.body.key).toBe(first.request.body.key);
    flush();
  }));

  it('what the server would refuse is not sent', fakeAsync(() => {
    open({ factureId: 'f1' }, OF_INVOICE, [{ level: 'INFO', icon: 'approve', text: 'À approuver' }, { level: 'BLOCK', icon: 'month', text: 'Mois clôturé' }]);
    expect(f.nativeElement.querySelector('hydra-next li').textContent).withContext('the blocking line first').toContain('Impossible.');
    click(main());
    http.expectNone(x => x.method === 'POST');
    flush();
  }));

  it('Payer to Encaisser keeps the account on the right side; a transfer needs two accounts', fakeAsync(() => {
    open({}, PREPARED);
    const s = f.componentInstance.s;
    s.setKind('IN'); answer({ ...PREPARED, accountId: null });
    expect([s.from(), s.to()]).toEqual([null, 'b1']);
    s.setKind('TRANSFER'); answer({ ...PREPARED, accountId: null });
    expect([s.from(), s.to()]).toEqual(['b1', null]);
    s.to.set('b1');
    expect(s.problems().to).toContain('autre compte');
    s.to.set('x1'); s.amount.set(10);
    expect(s.body(true)).toEqual(jasmine.objectContaining({ kind: 'TRANSFER', projectId: null, partyId: null, mode: null, label: 'Transfert BQ-1 vers Caisse PRJ-A' }));
    flush();
  }));

  it('the box of a chantier gives its chantier; another account takes it back', fakeAsync(() => {
    open({ fromPotId: 'x1' }, PREPARED);
    const s = f.componentInstance.s;
    expect([s.project(), s.projectOrigin()]).toEqual(['p1', 'Chantier de cette caisse']);
    s.setAccount('from', 'b1'); f.detectChanges();
    expect(s.project()).toBeNull();
    flush();
  }));

  it('without the right to send, the request is kept as a draft', fakeAsync(() => {
    may = new Set(['CASH_DRAFT']);
    open({}, PREPARED);
    expect(main().textContent).toContain('Enregistrer le brouillon');
    f.componentInstance.s.amount.set(10);
    click(main());
    expect(http.expectOne(x => x.method === 'POST').request.body.send).toBeFalse();
    flush();
  }));

  it('a refused payment opens with the reason, today, and replaces the old request', fakeAsync(() => {
    f = TestBed.createComponent(OperationFormComponent);
    f.componentRef.setInput('start', { editId: 'm9' });
    f.detectChanges();
    http.expectOne('/api/cash/movements/m9/detail').flush({ id: 'm9', movementType: 'OUT', status: 'DRAFT', amount: 800, movementDate: '2026-01-05', fromPotId: 'b1', projectId: 'p1',
      partyId: 's1', label: 'Avance ciment' });
    http.expectOne('/api/cash/operations/m9').flush({ factureId: null, bcId: null, noInvoiceReason: 'Avance', refusal: 'Montant faux', canCancel: true });
    answer({ ...PREPARED, partyId: 's1', partyName: 'Fournisseur A', partyType: 'SUPPLIER' });
    expect(f.nativeElement.textContent).toContain('Montant faux');
    expect(f.componentInstance.s.body(true)).toEqual(jasmine.objectContaining({ replaces: 'm9', amount: 800, noInvoiceReason: 'Avance', label: 'Avance ciment' }));
    expect(f.componentInstance.s.date()).not.toBe('2026-01-05');
    flush();
  }));
  it('a reversed payment is done again with its values, today, and names the old bon (T37 A6)', fakeAsync(() => {
    f = TestBed.createComponent(OperationFormComponent);
    f.componentRef.setInput('start', { redoId: 'm9' });
    f.detectChanges();
    http.expectOne('/api/cash/movements/m9/detail').flush({ id: 'm9', movementType: 'OUT', status: 'POSTED', amount: 800, movementDate: '2026-01-05', fromPotId: 'b1', projectId: 'p1',
      partyId: 's1', label: 'Ciment' });
    http.expectOne('/api/cash/operations/m9').flush({ factureId: null, bcId: null, noInvoiceReason: 'Avance', refusal: null, canCancel: false });
    http.expectOne('/api/cash/vouchers/m9').flush({ movementId: 'm9', number: 'BP-2026-0007', links: { replaces: null, replacedBy: null, cancelledFor: 'La banque a payé 850' } });
    answer({ ...PREPARED, partyId: 's1', partyName: 'Fournisseur A', partyType: 'SUPPLIER' });
    expect(f.nativeElement.textContent).toContain('BP-2026-0007');
    expect(f.nativeElement.textContent).toContain('La banque a payé 850');
    expect(f.componentInstance.s.body(true)).toEqual(jasmine.objectContaining({ redoes: 'm9', replaces: null, amount: 800 }));
    expect(f.componentInstance.s.date()).not.toBe('2026-01-05');
    flush();
  }));

  it('a payment still valid is not done again', fakeAsync(() => {
    f = TestBed.createComponent(OperationFormComponent);
    f.componentRef.setInput('start', { redoId: 'm9' });
    f.detectChanges();
    http.expectOne('/api/cash/movements/m9/detail').flush({ id: 'm9', movementType: 'OUT', status: 'POSTED', amount: 800, movementDate: '2026-01-05' });
    http.expectOne('/api/cash/operations/m9').flush({});
    http.expectOne('/api/cash/vouchers/m9').flush({ movementId: 'm9', number: 'BP-2026-0007', links: { replaces: null, replacedBy: null, cancelledFor: null } });
    answer(PREPARED);
    expect(f.nativeElement.textContent).toContain('encore valable');
    flush();
  }));

  it('« Pour qui ? » lists the subcontractors of the chantier, never the one paid, and goes with the payment (ST16)', fakeAsync(() => {
    open({ partyId: 's1' }, { ...PREPARED, partyId: 's1', partyName: 'Loueur', partyType: 'SUPPLIER' });
    const s = f.componentInstance.s;
    expect(f.nativeElement.querySelector('#op-for')).withContext('no chantier yet: no question').toBeNull();
    s.setProject('p1'); f.detectChanges(); tick(10);
    http.expectOne(r => r.url === '/api/subcontracts/on-site' && r.params.get('projectId') === 'p1')
      .flush([{ id: 'st1', label: 'ST-1 — ST-C-1' }, { id: 's1', label: 'Loueur — ST-C-9' }]);
    f.detectChanges();
    expect(f.nativeElement.querySelector('#op-for')).not.toBeNull();
    expect((f.componentInstance as unknown as { forWhom: () => { id: string }[] }).forWhom().map(o => o.id)).toEqual(['st1']);
    s.forParty.set('st1');
    expect(s.body(true).forPartyId).toBe('st1');
    s.setKind('IN');
    expect(s.body(true).forPartyId).withContext('only a payment says « pour qui ? »').toBeNull();
    flush();
  }));

  it('materials without an invoice ask for the delivery note, or why there is none (T37 A4)', fakeAsync(() => {
    open({ partyId: 'w1' }, { ...PREPARED, partyId: 'w1', partyName: 'Loueur', partyType: 'OTHER' });
    const s = f.componentInstance.s;
    expect(f.nativeElement.querySelector('#op-bl')).withContext('not asked for wages or meals').toBeNull();
    s.nature.set('LOCATION'); f.detectChanges();
    expect(f.nativeElement.querySelector('#op-bl')).not.toBeNull();
    expect(s.problems().noInvoice).toContain('bon de livraison');
    s.deliveries.set(' BL 45, BL 46 '); f.detectChanges(); tick(350);
    expect(s.problems().noInvoice).toBeUndefined();
    expect(f.nativeElement.querySelector('#op-why')).toBeNull();
    expect(http.match(r => r.url.endsWith('/check') && r.params.get('deliveryRefs') === 'BL 45, BL 46').length).toBe(1);
    expect(s.body(true).deliveryRefs).toBe('BL 45, BL 46');
    s.setMoneyKind('ADVANCE'); f.detectChanges(); tick(350);
    expect(http.match(r => r.url.endsWith('/check') && r.params.get('moneyKind') === 'ADVANCE').length).withContext('the server knows it is an advance (T37 A2)').toBe(1);
    expect(s.body(true).deliveryRefs).withContext('an advance has no delivery yet').toBeNull();
    flush();
  }));

  it('T101: the tax is taken off, and the button says what really leaves', fakeAsync(() => {
    withholding = { ruleId: 'r1', name: 'Société à 20 %', origin: 'PARTY', why: null, rate: 1, settled: 1190, base: 1190, expected: 11.9, amount: 11.9, net: 1178.1 };
    open({ factureId: 'f1' }, OF_INVOICE);
    expect(main().textContent).toContain('Envoyer 1\u00a0178,100 TND');
    expect(f.nativeElement.textContent).toContain('Net à payer');
    click(Array.from(f.nativeElement.querySelectorAll('app-operation-withholding button') as NodeListOf<HTMLButtonElement>).find(b => b.textContent!.includes('Changer'))!);
    const pick = f.nativeElement.querySelector('#op-tax-rule') as HTMLSelectElement;
    pick.value = 'NONE';
    pick.dispatchEvent(new Event('change'));
    f.detectChanges();
    tick(350);
    const asked = http.match(r => r.url.endsWith('/check')).at(-1)!;
    expect(asked.request.params.get('withholdingNone')).toBe('true');
    asked.flush({ lines: [], canSend: true, canPost: true, withholding: null, rules: RULES });
    f.detectChanges();
    click(main());
    const body = http.expectOne(r => r.method === 'POST').request.body;
    expect(body.amount).withContext('what the supplier is settled for').toBe(1190);
    expect(body.withholding).toEqual({ ruleId: null, none: true, amount: null, reason: null });
    flush();
  }));

  it('T324: the number of the paper goes with the check, so a number already used is said before the send', fakeAsync(() => {
    open({ kind: 'OUT' }, PREPARED);
    f.componentInstance['s'].voucherNo.set(' 45 '); f.detectChanges(); tick(350);
    expect(http.match(r => r.url.endsWith('/check') && r.params.get('voucherNo') === '45').length).toBe(1);
    flush();
  }));

  it('T325: without enough money the missing entry is written beside, and what is typed stays', fakeAsync(() => {
    missing = { potId: 'x1', name: 'Caisse PRJ-A', start: false, mayCount: true };
    open({ kind: 'OUT', fromPotId: 'x1', amount: 150 }, PREPARED, [{ level: 'BLOCK', icon: 'money', text: 'Solde insuffisant' }]);
    const button = (words: string) => Array.from(f.nativeElement.querySelectorAll('.missing button') as NodeListOf<HTMLButtonElement>).find(b => b.textContent!.includes(words));
    expect(button('au départ')).withContext('this box already moved').toBeUndefined();
    click(button('Une entrée manque')!);
    answer(PREPARED);
    const inner = f.componentInstance['inner']()!;
    expect(inner.s.kind()).toBe('IN');
    expect(inner.s.to()).toBe('x1');
    inner.done.emit({ id: 'm9', warnings: [] } as unknown as OperationResult);
    missing = null;
    f.componentInstance['closeEntry'](); f.detectChanges(); tick(350);
    expect(http.match(r => r.url.endsWith('/check')).length).withContext('the same payment is checked again').toBeGreaterThan(0);
    expect(f.componentInstance['s'].amount()).toBe(150);
    flush();
  }));

  it('T325: a box that never held money is asked what it held', fakeAsync(() => {
    missing = { potId: 'x1', name: 'Caisse PRJ-A', start: true, mayCount: true };
    open({ kind: 'OUT', fromPotId: 'x1', amount: 150 }, PREPARED, [{ level: 'BLOCK', icon: 'money', text: 'Solde insuffisant' }]);
    expect(f.nativeElement.querySelector('.missing').textContent).toContain('Quel était l\'argent au départ ?');
    flush();
  }));
});
