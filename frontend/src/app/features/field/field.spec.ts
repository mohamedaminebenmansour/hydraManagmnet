import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { ActivatedRoute, Router, convertToParamMap, provideRouter } from '@angular/router';
import { of } from 'rxjs';
import { MessageService } from 'primeng/api';
import { arrivalHint, EntryOrder, SiteEntry, entryLook, linesOf, overMarket, receivedLines, resultOf, stateOf } from '@app/core/models/site-entry.model';
import { actionLink } from '@app/core/services/my-actions.service';
import { checkLink } from '../periods/month-review.component';
import { AuthService } from '@app/core/auth.service';
import { FieldEntryDialogComponent } from './field-entry-dialog.component';
import { FieldDecisionComponent } from './field-decision.component';
import { FieldDetailComponent, factsOf } from './field-detail.component';

const entry = (x: Partial<SiteEntry>): SiteEntry => ({
  id: 'e1', projectId: 'p1', projectName: 'PRJ-B', kind: 'CASH', source: 'web', status: 'PENDING', authorName: 'MO-A', reportedBy: null,
  capturedAt: '2026-12-18T09:00:00Z', receivedAt: '2026-12-18T09:05:00Z', note: null, partyName: null, paperRef: null, quantity: null,
  uom: null, amount: null, photos: 1, warnings: [], canCheck: true, decidedByName: null, decidedAt: null, refuseReason: null, blId: null,
  movementId: null, resultRef: null, resultStatus: null, lot: null, article: null, doneQuantity: null, doneUom: null, lat: null, lng: null,
  accuracyM: null, correctsId: null, correctedById: null, mine: false, sameChecker: false, ...x,
});
const order: EntryOrder = { id: 'o1', label: 'BC-1', partyId: 's1', lines: [
  { id: 'l1', itemId: 'i1', item: 'Tube', uom: 'ML', ordered: 100, left: 60 },
  { id: 'l2', itemId: 'i2', item: 'Vanne', uom: 'U', ordered: 2, left: 0 }] };

describe('« Saisies de terrain » (V1.8)', () => {
  it('proposes the lines still to receive without guessing the quantity, and sends only what was received', () => {
    const lines = linesOf(order);
    expect(lines.map(l => [l.itemId, l.quantity])).toEqual([['i1', null]]);
    expect(receivedLines(lines)).withContext('the quantity is read on the paper').toBeNull();
    expect(receivedLines([{ ...lines[0], quantity: 60 }])).toEqual([{ bcLineId: 'l1', itemId: 'i1', quantity: 60, uom: 'ML' }]);
    expect(receivedLines([{ ...lines[0], quantity: 0 }])).toBeNull();
    expect(receivedLines(linesOf(undefined))).toBeNull();
  });

  it('« tout est là » proposes what was awaited, « il manque » and « abîmé » leave the count to the office (T372)', () => {
    expect(linesOf(order, true).map(l => l.quantity)).toEqual([60]);
    expect(arrivalHint({ said: 'ALL', orderId: 'o1', order: 'BC-1' }, 'o1')).toContain('sont proposées');
    expect(arrivalHint({ said: 'DAMAGED', orderId: null, order: null }, '')).toContain('« Quelque chose est abîmé ». Écrivez seulement ce que vous gardez');
    expect(arrivalHint({ said: null, orderId: 'o1', order: 'BC-1' }, '')).toBe('Le chantier a reconnu la commande BC-1.');
    expect(arrivalHint(null, 'o1')).toBe('');
    expect(factsOf(entry({ kind: 'RECEPTION' }), { said: 'MISSING', orderId: 'o1', order: 'BC-1' })).toContain({ label: 'Dit sur le chantier', value: 'Il manque quelque chose' });
  });

  it('says when the quantity passes the market', () => {
    const a = { key: 'k', label: 'Tube', lot: 'Lot 2', unit: 'ML', market: 500, done: 450 };
    expect(overMarket(a, 50)).toBeNull();
    expect(overMarket(a, 60)).toContain('510 ML');
    expect(overMarket(undefined, 60)).toBeNull();
  });

  it('tells the state of today, not only « acceptée »', () => {
    expect(resultOf(entry({}))).toBeNull();
    expect(resultOf(entry({ status: 'ACCEPTED', movementId: 'm1', resultStatus: 'DRAFT' }))?.label).toContain('en attente de validation');
    expect(resultOf(entry({ status: 'ACCEPTED', movementId: 'm1', resultStatus: 'VOID' }))?.label).toContain('annulé');
    expect(resultOf(entry({ kind: 'RECEPTION', status: 'ACCEPTED', blId: 'b1', resultStatus: 'POSTED' }))?.link).toEqual(['/stock/receptions', 'b1']);
  });

  it('says which invoice a paper became, without an amount (T148)', () => {
    const r = resultOf(entry({ kind: 'PAPER', paperKind: 'INVOICE', status: 'ACCEPTED', factureId: 'f1', resultRef: 'FA-7', resultStatus: 'DRAFT' }));
    expect(r).toEqual({ label: 'Facture n° FA-7 — à valider', link: ['/stock/factures', 'f1'] });
  });

  it('a cancelled quantity is never read as accepted, and the cancellation says why (T292)', () => {
    const old = entry({ kind: 'WORK', status: 'ACCEPTED', doneQuantity: 100, doneUom: 'ML', article: 'Pose', correctedById: 'e2', cancelled: true });
    expect(entryLook(stateOf(old)).label).toBe('Annulée');
    expect(resultOf(old)?.label).toContain('annulée, ne compte plus');
    const zero = entry({ kind: 'WORK', status: 'ACCEPTED', doneQuantity: 0, article: 'Pose', note: 'Saisie en double', correctsId: 'e1', cancels: true });
    expect(entryLook(stateOf(zero)).label).toBe('Annulation');
    expect(resultOf(zero)?.label).toBe('Quantité annulée — Pose : Saisie en double');
    expect(factsOf(zero)).toContain({ label: 'Motif', value: 'Saisie en double' });
  });

  const decide = (x: Partial<SiteEntry>, options: object) => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([]), MessageService] });
    const f = TestBed.createComponent(FieldDecisionComponent), http = TestBed.inject(HttpTestingController);
    f.componentRef.setInput('entry', entry({ kind: 'PAPER', ...x }));
    f.detectChanges();
    http.expectOne('/api/field-entries/e1/options').flush({ parties: [], suggestedPartyId: null, locations: [], orders: [], items: [], pots: [], articles: [], joins: [], ...options });
    f.detectChanges();
    return { f, http, press: (t: string) => { ([...f.nativeElement.querySelectorAll('button')] as HTMLButtonElement[]).find(b => b.textContent!.includes(t))!.click(); f.detectChanges(); } };
  };

  it('a paper of an invoice is never only filed: it becomes one, or joins one (T148)', () => {
    const { f, http } = decide({ paperKind: 'INVOICE' }, { joins: [{ id: 'f1', label: 'FA-1' }] });
    expect(f.nativeElement.textContent).not.toContain('Classer ');
    expect(f.nativeElement.querySelector('a.main').getAttribute('href')).toBe('/stock/factures/new?paper=e1');
    f.componentInstance.join('f1');
    expect(http.expectOne('/api/field-entries/e1/accept').request.body).toEqual({ paper: { factureId: 'f1' } });
  });

  it('the order recognised on site comes before the guess of HYDRA (T372)', () => {
    const two = [{ ...order, id: 'o9', label: 'BC-9', partyId: 's9' }, order];
    const { f } = decide({ kind: 'RECEPTION', paperKind: null }, { suggestedPartyId: 's9', orders: two, locations: [{ id: 'd1', label: 'Dépôt' }] });
    expect(f.componentInstance.order()).withContext('nothing said: the supplier').toBe('o9');
    f.componentRef.setInput('arrival', { said: 'ALL', orderId: 'o1', order: 'BC-1' });
    f.componentInstance.setOrder('o1');
    expect(f.componentInstance.body()?.reception?.lines.map(l => l.quantity)).toEqual([60]);
    f.componentInstance.setOrder('o9');
    expect(f.componentInstance.body()).withContext('another order: the office counts').toBeNull();
  });

  it('the number of the paper is read on the photo and written by the office; what the site wrote is proposed (T390)', () => {
    const shown = { orders: [order], locations: [{ id: 'd1', label: 'Dépôt' }] };
    const { f } = decide({ kind: 'RECEPTION', paperKind: null, paperRef: 'BL-3' }, shown);
    f.componentInstance.setOrder('o1');
    f.componentInstance.patch(0, { quantity: 60 });
    expect(f.componentInstance.body()?.reception?.reference).toBe('BL-3');
    const field = f.nativeElement.querySelector('#fd-ref') as HTMLInputElement;
    field.value = ' BL-31 ';
    field.dispatchEvent(new Event('input'));
    expect(f.componentInstance.body()?.reception?.reference).toBe('BL-31');
  });

  it('a new chantier has no store: the one this delivery makes is chosen (T200)', () => {
    const { f } = decide({ paperKind: 'DELIVERY' }, { locations: [{ id: null, label: 'Dépôt du chantier' }, { id: 'd0', label: 'Magasin' }] });
    f.componentInstance.lines.set([{ bcLineId: null, itemId: 'i1', uom: 'ML', quantity: 3, left: null }]);
    expect(f.componentInstance.body()?.reception?.locationId).toBeNull();
  });

  it('a delivery paper is received with the form of a delivery; the wrong kind goes to somebody else (T148)', () => {
    const { f, http, press } = decide({ paperKind: 'DELIVERY' }, { locations: [{ id: 'l1', label: 'Dépôt' }] });
    expect(f.nativeElement.textContent).toContain('Lieu de réception');
    f.componentInstance.lines.set([{ bcLineId: null, itemId: 'i1', uom: 'ML', quantity: 3, left: null }]);
    expect(f.componentInstance.body()?.reception?.locationId).toBe('l1');
    let moved = false;
    f.componentInstance.moved.subscribe(() => moved = true);
    press('Facture');
    const sent = http.expectOne('/api/field-entries/e1/paper-kind');
    expect(sent.request.body).toEqual({ kind: 'INVOICE' });
    sent.flush(null);
    expect(moved).toBeTrue();
  });

  it('who hands in papers and nothing else sees a photo, a kind and « Envoyer » (T148)', () => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([]), MessageService,
      { provide: AuthService, useValue: { can: (p: string) => p === 'PAPER_SEND', me: () => null } }] });
    const f = TestBed.createComponent(FieldEntryDialogComponent), http = TestBed.inject(HttpTestingController), c = f.componentInstance;
    f.componentRef.setInput('visible', true);
    f.detectChanges();
    http.expectOne('/api/field-entries/projects?paper=true').flush([{ id: 'p1', label: 'PRJ-B' }]);
    f.detectChanges();
    expect(c.project()).withContext('the only chantier is chosen').toBe('p1');
    expect(f.nativeElement.textContent).not.toContain('Travail fait');
    expect(c.problem()).toBe('Ajoutez la photo du papier.');
    c.files.set([new File(['x'], 'papier.jpg', { type: 'image/jpeg' })]);
    c.save();
    const form = http.expectOne('/api/field-entries').request.body as FormData;
    expect(form.getAll('files').length).toBe(1);
  });

  it('files a paper without making an invoice or a payment', () => {
    expect(resultOf(entry({ kind: 'PAPER', status: 'ACCEPTED' }))).toEqual({ label: 'Papier classé', link: null });
    expect(factsOf(entry({ kind: 'PAPER', paperKind: 'INVOICE' })).find(f => f.label === 'Papier')?.value).toBe('Facture');
  });

  it('the mark of a rock is noted: nobody accepts it, the office may refuse it (T415)', async () => {
    expect(entryLook(stateOf(entry({ kind: 'WORK', status: 'NOTED' }))).label).toBe('Notée');
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([]), MessageService, { provide: ActivatedRoute, useValue: { paramMap: of(convertToParamMap({ id: 'e1' })) } }] });
    const http = TestBed.inject(HttpTestingController), f = TestBed.createComponent(FieldDetailComponent);
    const detail = { entry: entry({ kind: 'WORK', status: 'NOTED', photos: 0 }), files: [], checker: null, batch: null, arrival: null };
    f.detectChanges();
    http.expectOne(r => r.url.endsWith('/e1')).flush(detail);
    f.detectChanges();
    await f.whenStable();
    const page = f.nativeElement as HTMLElement;
    expect(page.textContent).toContain('Rien à vérifier');
    expect(page.querySelector('app-field-decision')).withContext('nothing to accept').toBeNull();
    f.componentInstance.refuse({ reason: 'Mauvais endroit', code: null } as never);
    const sent = http.expectOne(r => r.url.endsWith('/refuse'));
    expect(sent.request.method).toBe('POST');
    expect(sent.request.body.reason).toBe('Mauvais endroit');
  });

  it('opens from « Mes actions » and from « Valider le mois »', () => {
    expect(actionLink({ stepInstanceId: 's', instanceId: 'i', subjectType: 'SITE_ENTRY', subjectId: 'e1' })).toEqual(['/terrain', 'e1']);
    expect(checkLink('FIELD_TODO')?.path).toBe('/terrain');
  });

  it('shows only the facts that were written', () => {
    expect(factsOf(entry({ partyName: 'ST-1' })).map(f => f.label)).toEqual(['Sur le chantier le', 'Reçue au bureau le', 'Saisie par', 'Payé à']);
  });

  it('asks why when the office pays another amount than the voucher', () => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([]), MessageService] });
    const f = TestBed.createComponent(FieldDecisionComponent);
    f.componentRef.setInput('entry', entry({ amount: 80 }));
    f.detectChanges();
    TestBed.inject(HttpTestingController).expectOne('/api/field-entries/e1/options').flush(
      { parties: [], suggestedPartyId: null, locations: [], orders: [], items: [], pots: [{ id: 'c1', label: 'Caisse' }], articles: [] });
    const c = f.componentInstance;
    expect(c.pot()).withContext('the only box is chosen').toBe('c1');
    c.nature.set('CARBURANT');
    expect(c.body()?.cash?.amount).toBe(80);
    c.amount.set(75);
    expect(c.body()).toBeNull();
    c.difference.set('Remise');
    expect(c.body()?.cash?.differenceReason).toBe('Remise');
  });

  it('proposes the box and the nature of the last ticket of the same payee, and lets the person change them (T437)', () => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([]), MessageService] });
    const f = TestBed.createComponent(FieldDecisionComponent);
    f.componentRef.setInput('entry', entry({ amount: 80, partyName: 'Quincaillerie' }));
    f.detectChanges();
    TestBed.inject(HttpTestingController).expectOne('/api/field-entries/e1/options').flush(
      { parties: [], suggestedPartyId: null, locations: [], orders: [], items: [], pots: [{ id: 'c1', label: 'Caisse' }, { id: 'c2', label: 'Siège' }], articles: [], ticket: { potId: 'c1', nature: 'MATERIEL' } });
    f.detectChanges();
    const c = f.componentInstance;
    expect(c.body()?.cash).toEqual(jasmine.objectContaining({ potId: 'c1', nature: 'MATERIEL', amount: 80 }));
    expect(f.nativeElement.textContent).toContain('Comme le dernier ticket de Quincaillerie');
    c.nature.set('CARBURANT');
    f.detectChanges();
    expect(f.nativeElement.textContent).not.toContain('Comme le dernier ticket');
  });

  it('says the tax kept on a site ticket, lets the office refuse it, and refuses a year typed wrong (T291b, T297)', async () => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([]), MessageService] });
    const f = TestBed.createComponent(FieldDecisionComponent), http = TestBed.inject(HttpTestingController);
    f.componentRef.setInput('entry', entry({ amount: 2000 }));
    f.detectChanges();
    http.expectOne('/api/field-entries/e1/options').flush(
      { parties: [{ id: 'p1', label: 'F-1' }], suggestedPartyId: 'p1', locations: [], orders: [], items: [], pots: [{ id: 'c1', label: 'Caisse' }], articles: [] });
    const c = f.componentInstance;
    c.nature.set('MATERIEL');
    f.detectChanges(); await new Promise(r => setTimeout(r, 350));
    http.expectOne(r => r.url === '/api/cash/operations/check' && r.params.get('partyId') === 'p1' && r.params.get('amount') === '2000')
      .flush({ withholding: { name: 'Achats 1 %', why: null, settled: 2000, amount: 20, net: 1980 } });
    f.detectChanges();
    expect(f.nativeElement.textContent).toMatch(/Retenue à la source « Achats 1 % » :\s*20,000 TND/);
    expect(c.body()?.cash?.withholding).withContext('the rule of the third party').toBeUndefined();
    (Array.from(f.nativeElement.querySelectorAll('app-field-withholding button')) as HTMLButtonElement[])[0].click();
    expect(c.body()?.cash?.withholding).toEqual({ none: true });
    c.date.set('2099-01-01');
    f.detectChanges();
    expect(c.body()).toBeNull();
    expect(f.nativeElement.textContent).toContain("vérifiez l'année");
  });

  it('the metres already counted are taken out of the proposal, a stretch counted in full cannot be accepted (T360)', async () => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([]), MessageService] });
    await TestBed.inject(Router).navigateByUrl('/?fiche=1');           // T436: « Voir la saisie » of the page of the stretch
    const f = TestBed.createComponent(FieldDecisionComponent), http = TestBed.inject(HttpTestingController);
    f.componentRef.setInput('entry', entry({ kind: 'WORK', amount: null, quantity: 100, uom: 'ML' }));
    f.detectChanges();
    http.expectOne('/api/field-entries/e1/options').flush({ parties: [], suggestedPartyId: null, locations: [], orders: [], items: [], pots: [], contracts: [],
      articles: [{ key: 'a1', label: 'Pose', lot: 'LOT 1', unit: 'ML', market: 300, done: 100 }, { key: 'a2', label: 'Sable', lot: 'LOT 1', unit: 'ML', market: 300, done: 100 }, { key: 'a3', label: 'Fouille', lot: 'LOT 1', unit: 'ML', market: 300, done: 0 }],
      place: { words: 'T1 — Pose, de P2 à P4', metres: 100, held: [{ articleKey: 'a1', metres: 60, by: 'le 18/12/2026 par MO-A' }, { articleKey: 'a2', metres: 100, by: 'le 18/12/2026 par MO-A' }] } });
    const c = f.componentInstance;
    c.setArticle('a1'); f.detectChanges();
    expect(c.quantity()).withContext('the new metres only').toBe(40);
    expect(f.nativeElement.textContent).toContain('60 m sont déjà comptés, 40 m sont nouveaux');
    c.setArticle('a2'); f.detectChanges();
    expect(c.body()).toBeNull();
    expect(f.nativeElement.textContent).toContain('déjà compté en entier');
    c.setArticle('a3'); f.detectChanges();
    expect(c.quantity()).withContext('another work at the same place').toBe(100);
    expect(c.body()?.work?.stretch).toBeUndefined();
  });

  it('a stretch opens on its own page at once, without a press (T436)', () => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([]), MessageService] });
    const f = TestBed.createComponent(FieldDecisionComponent), go = spyOn(TestBed.inject(Router), 'navigate').and.resolveTo(true);
    f.componentRef.setInput('entry', entry({ kind: 'WORK', amount: null, quantity: 100, uom: 'ML' }));
    f.detectChanges();
    TestBed.inject(HttpTestingController).expectOne('/api/field-entries/e1/options').flush({ parties: [], suggestedPartyId: null, locations: [], orders: [], items: [], pots: [], contracts: [], articles: [], place: { words: 'T1', metres: 100, held: [] } });
    expect(go).toHaveBeenCalledWith(['/morceau', 'e1'], { replaceUrl: true });
  });

  it('a quantity corrected keeps its article and « Fait par », and asks again for another article (T365)', () => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([]), MessageService] });
    const http = TestBed.inject(HttpTestingController);
    const open = (corrected: object | null) => {
      const f = TestBed.createComponent(FieldDecisionComponent);
      f.componentRef.setInput('entry', entry({ kind: 'WORK', amount: null, quantity: 95, uom: 'ML', correctsId: 'e0', askedArticleKey: corrected ? 'a1' : null }));
      f.detectChanges();
      http.expectOne('/api/field-entries/e1/options').flush({ parties: [], suggestedPartyId: null, locations: [], orders: [], items: [], pots: [],
        contracts: [{ id: 'c1', label: 'ST-1', articles: ['a1', 'a2'] }], articles: [{ key: 'a1', label: 'Pose', lot: 'LOT 1', unit: 'ML', market: 300, done: 0 }, { key: 'a2', label: 'Sable', lot: 'LOT 1', unit: 'ML', market: 300, done: 0 }], corrected });
      return f.componentInstance;
    };
    const his = open({ articleKey: 'a1', contractId: 'c1' });
    expect(his.body()?.work).toEqual(jasmine.objectContaining({ articleKey: 'a1', quantity: 95, contractId: 'c1' }));
    his.setArticle('a2');
    expect(his.body()).withContext('another work: who did it is asked').toBeNull();
    expect(open({ articleKey: 'a1', contractId: null }).team()).withContext('our own team').toBe('');
    expect(open(null).article()).toBeNull();
  });

  it('a zero too many: « Accepter » waits for a reason, and sends it (D249)', async () => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([]), MessageService] });
    const f = TestBed.createComponent(FieldDecisionComponent), http = TestBed.inject(HttpTestingController);
    const settle = async () => { f.detectChanges(); await new Promise(r => setTimeout(r, 350)); };
    f.componentRef.setInput('entry', entry({ kind: 'WORK', amount: null, quantity: 3000, uom: 'ML' }));
    f.detectChanges();
    http.expectOne('/api/field-entries/e1/options').flush({ parties: [], suggestedPartyId: null, locations: [], orders: [], items: [], pots: [], contracts: [],
      articles: [{ key: 'a1', label: 'Pose', lot: 'LOT 1', unit: 'ML', market: 300, done: 0 }] });
    const c = f.componentInstance;
    c.setArticle('a1');
    await settle();
    http.expectOne('/api/field-entries/e1/check').flush([{ code: 'SITE_OVER', mode: 'REASON', label: 'Plus que le bordereau', text: '« Pose » : 3 000 ML faits en tout, pour 300 au bordereau.' }]);
    f.detectChanges();
    expect(f.nativeElement.textContent).toContain('3 000 ML faits en tout');
    expect(c.mayGoOn()).toBeFalse();
    c.goOn.set('Vérifié avec le chef');
    c.accept();
    expect(http.expectOne('/api/field-entries/e1/accept').request.body).toEqual(jasmine.objectContaining({ reason: 'Vérifié avec le chef' }));
    c.quantity.set(300);
    await settle();
    http.expectOne('/api/field-entries/e1/check').flush([]);
    expect(c.mayGoOn()).toBeTrue();
  });
});
