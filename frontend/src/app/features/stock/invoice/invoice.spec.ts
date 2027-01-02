import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed, discardPeriodicTasks, fakeAsync, flush, tick } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { MessageService } from 'primeng/api';
import { AuthService } from '@app/core/auth.service';
import { Facture } from '@app/core/models/stock.model';
import { InvoiceFormComponent } from './invoice-form.component';
import { freeLine, linesOf, overReceived, sumOf } from './invoice-line';
import { InvoiceMatchComponent } from './invoice-match.component';
import { LineState, Match } from './match.api';

const line = (o: Partial<LineState>): LineState => ({ bcLineId: 'l1', bcId: 'o1', order: 'BC-1', supplierName: 'ST-1', projectName: 'PRJ-A', itemName: 'Ciment', uom: 'sac',
  ordered: 20, received: 10, invoiced: 0, toInvoice: 10, unitPrice: 10, toInvoiceValue: 100, state: 'MISSING_FACTURE', ...o });
const ORDER = { id: 'o1', number: 'BC-1', reference: null, projectId: 'p1', projectName: 'PRJ-A', supplierPartyId: 's1', supplierName: 'Fournisseur A', status: 'CONFIRMED' };

describe('T23: lines of an invoice', () => {
  it('received and not invoiced is written in; not received stays empty; invoiced in full is left out', () => {
    const lines = linesOf([line({}), line({ bcLineId: 'l2', received: 0, toInvoice: 0 }), line({ bcLineId: 'l3', received: 20, invoiced: 20, toInvoice: 0 })]);
    expect(lines.map(l => l.qty)).toEqual([10, null]);
    expect(sumOf(lines)).toBe(100);
    expect(overReceived({ ...lines[0], qty: 12 })).toBe(2);
  });

  it('no sum while a price is missing: a partial sum would look like a gap', () => {
    expect(sumOf([{ ...freeLine(), description: 'Grue', qty: 1 }])).toBeNull();
    expect(sumOf([])).toBeNull();
  });
});

describe('T23: screens of an invoice', () => {
  let http: HttpTestingController;
  beforeEach(() => {
    TestBed.configureTestingModule({ imports: [InvoiceFormComponent, InvoiceMatchComponent], providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([]), MessageService,
      { provide: AuthService, useValue: { can: () => true, me: () => null } }] });
    http = TestBed.inject(HttpTestingController);
  });
  const button = (f: ComponentFixture<unknown>, text: string) =>
    [...f.nativeElement.querySelectorAll('button')].find((b: HTMLButtonElement) => b.textContent!.includes(text)) as HTMLButtonElement;
  const write = (f: ComponentFixture<unknown>, id: string, value: string) => {
    const el = f.nativeElement.querySelector('#' + id) as HTMLInputElement;
    el.value = value; el.dispatchEvent(new Event('input', { bubbles: true })); f.detectChanges();
  };

  const form = () => {
    const f = TestBed.createComponent(InvoiceFormComponent);
    f.detectChanges();
    http.expectOne('/api/projects/options').flush([{ id: 'p1', name: 'PRJ-A' }]);
    http.match(r => r.url === '/api/parties').forEach(r => r.flush([{ id: 's1', name: 'Fournisseur A', type: 'SUPPLIER', active: true }]));
    f.detectChanges();
    return f;
  };
  const chooseOrder = (f: ComponentFixture<unknown>) => {
    (f.nativeElement.querySelector('#f-order') as HTMLInputElement).click();
    tick(250);
    http.expectOne(r => r.url === '/api/purchase-orders/search').flush({ items: [ORDER], total: 1, page: 0, size: 20, statusCounts: {} });
    f.detectChanges();
    (f.nativeElement.querySelector('#f-order-0') as HTMLElement).click();
    http.expectOne(r => r.url === '/api/factures/to-invoice').flush([line({})]);
    f.detectChanges();
  };

  it('T148: from a photographed paper, the number and the supplier are there, and the server writes the invoice and its link together', fakeAsync(() => {
    const f = TestBed.createComponent(InvoiceFormComponent);
    let done = '';
    f.componentInstance.done.subscribe(id => done = id);
    f.componentRef.setInput('from', { entry: { id: 'e1', projectId: 'p1', projectName: 'PRJ-A', partyName: 'fournisseur a', paperRef: 'FA-9' }, supplierId: 's1' });
    f.detectChanges();
    http.match(r => r.url === '/api/parties').forEach(r => r.flush([{ id: 's1', name: 'Fournisseur A', type: 'SUPPLIER', active: true }]));
    f.detectChanges();
    expect((f.nativeElement.querySelector('#f-ref') as HTMLInputElement).value).toBe('FA-9');
    expect((f.nativeElement.querySelector('#f-supplier') as HTMLInputElement).value).toBe('Fournisseur A');
    expect(f.nativeElement.querySelector('#f-file')).withContext('the photo is already there').toBeNull();
    write(f, 'f-ht', '100'); write(f, 'f-tva', '19');
    button(f, 'Créer la facture').click(); tick(400);
    const sent = http.expectOne('/api/field-entries/e1/accept');
    expect(sent.request.body.paper.invoice).toEqual(jasmine.objectContaining({ projectId: 'p1', supplierPartyId: 's1', reference: 'FA-9', amountTtc: 119, documentId: null }));
    sent.flush({ code: 'FACTURE_DUPLICATE', message: 'Déjà saisie.', existingId: 'f0' }, { status: 409, statusText: 'Conflict' });
    f.detectChanges(); tick(400);
    button(f, 'Joindre ce papier').click(); tick(400);
    const join = http.expectOne('/api/field-entries/e1/accept');
    expect(join.request.body).toEqual({ paper: { factureId: 'f0' } });
    join.flush({ entry: { factureId: 'f0' }, media: [] });
    expect(done).toBe('f0');
    discardPeriodicTasks();
  }));

  it('one choice, the order, fills the supplier, the chantier and the lines; the total stays to copy from the paper', fakeAsync(() => {
    const f = form();
    chooseOrder(f);
    expect((f.nativeElement.querySelector('#f-supplier') as HTMLInputElement).value).toBe('Fournisseur A');
    expect((f.nativeElement.querySelector('#f-site') as HTMLInputElement).value).toBe('PRJ-A');
    expect((f.nativeElement.querySelector('#l-qty-0') as HTMLInputElement).value).toBe('10');
    expect((f.nativeElement.querySelector('#f-ht') as HTMLInputElement).value).toBe('');

    button(f, 'Enregistrer la facture').click(); tick(); f.detectChanges();
    expect(f.nativeElement.textContent).toContain('Recopiez le numéro');
    http.expectNone('/api/factures');

    write(f, 'f-ref', 'FA-1'); write(f, 'f-ht', '100'); write(f, 'f-tva', '19');
    expect(f.nativeElement.textContent).toContain('Les lignes font le total HT.');
    button(f, 'Enregistrer la facture').click(); tick();
    const sent = http.expectOne('/api/factures').request.body;
    expect(sent.lines).toEqual([{ bcLineId: 'l1', description: 'Ciment', qty: 10, uom: 'sac', unitPrice: 10 }]);
    expect([sent.bcId, sent.supplierPartyId, sent.amountTtc]).toEqual(['o1', 's1', 119]);
    flush();
  }));

  it('the invoice is saved first, then its paper joins it; a paper that fails loses nothing (T437)', fakeAsync(() => {
    const f = form(), paper = new File(['x'], 'facture.jpg', { type: 'image/jpeg' });
    let done = '';
    f.componentInstance.done.subscribe(id => done = id);
    chooseOrder(f);
    write(f, 'f-ref', 'FA-1'); write(f, 'f-ht', '100'); write(f, 'f-tva', '19');
    (f.componentInstance as unknown as { file: { set(x: File): void } }).file.set(paper);
    button(f, 'Enregistrer la facture').click(); tick();
    http.expectOne('/api/factures').flush({ id: 'f7' }); tick();
    const sent = http.expectOne('/api/factures/f7/file');
    expect((sent.request.body as FormData).get('file')).toBeTruthy();
    expect(done).toBe('');
    sent.flush({ message: 'Fichier trop lourd.' }, { status: 413, statusText: 'Too large' }); tick();
    expect(done).withContext('its page opens, the paper can be joined there').toBe('f7');
    flush();
  }));

  it('more than received is said while typing, and another chantier drops the order', fakeAsync(() => {
    const f = form();
    chooseOrder(f);
    write(f, 'l-qty-0', '12');
    expect(f.nativeElement.textContent).toContain('2 sac de plus que ce qui a été reçu');
    (f.nativeElement.querySelector('#f-site') as HTMLElement).parentElement!.querySelector<HTMLElement>('.side')!.click();
    f.detectChanges();
    expect(f.nativeElement.querySelector('#l-qty-0')).toBeNull();
    flush();
  }));

  it('an invoice already entered opens with one click', fakeAsync(() => {
    const f = form();
    chooseOrder(f);
    write(f, 'f-ref', 'FA-1'); write(f, 'f-ht', '100');
    button(f, 'Enregistrer la facture').click(); tick();
    http.expectOne('/api/factures').flush({ message: 'Cette facture existe déjà', existingId: 'f9' }, { status: 409, statusText: 'x' });
    tick(); f.detectChanges();
    expect((f.nativeElement.querySelector('.refused a') as HTMLAnchorElement).getAttribute('href')).toBe('/stock/factures/f9');
    flush();
  }));

  const MATCH: Match = { needs: 'REASON', gaps: [], reason: null, acceptedBy: null, acceptedAt: null, lines: [{ gaps: [{ code: 'QTY', text: 'Facturé 12, reçu 10 : 2 en trop.', soft: false }],
    line: { id: 'x', description: 'Ciment', uom: 'sac', qty: 12, unitPrice: 10, amount: 120, linked: true, orderUom: 'sac', ordered: 20, received: 10, here: 12, before: 0, orderPrice: 10 } }] };
  const compare = (m: Match) => {
    const f = TestBed.createComponent(InvoiceMatchComponent);
    f.componentRef.setInput('invoice', { id: 'f1', status: 'DRAFT' } as Facture);
    f.componentRef.setInput('mayValidate', true);
    f.detectChanges();
    http.expectOne('/api/factures/f1/match').flush(m);
    f.detectChanges();
    return f;
  };

  it('a gap asks for a reason, and sends it', () => {
    const f = compare(MATCH);
    expect(f.nativeElement.textContent).toContain('1 écart');
    button(f, 'Valider avec cet écart').click(); f.detectChanges();
    http.expectNone('/api/factures/f1/validate');
    expect(f.nativeElement.textContent).toContain('Expliquez en quelques mots.');
    write(f, 'm-why', 'Reste livré demain');
    button(f, 'Valider avec cet écart').click();
    expect(http.expectOne('/api/factures/f1/validate').request.body).toEqual({ reason: 'Reste livré demain' });
  });

  const POINT = { code: 'INVOICE_CLOSED_MONTH', label: 'Facture d\'un mois clôturé', text: 'La facture est datée du 15/11/2026, et ce mois est clôturé.' };
  const AGREES: Match = { ...MATCH, needs: 'NOTHING', lines: [{ ...MATCH.lines[0], gaps: [] }] };

  it('T124: a closed month is said; the mode of the company decides', () => {
    const warned = compare({ ...AGREES, points: [{ ...POINT, mode: 'WARN' }] });
    expect(warned.nativeElement.textContent).toContain('ce mois est clôturé');
    button(warned, 'Valider la facture').click();
    expect(http.expectOne('/api/factures/f1/validate').request.body).toEqual({ reason: null });

    const asked = compare({ ...MATCH, points: [{ ...POINT, mode: 'REASON' }] });
    expect(asked.nativeElement.querySelectorAll('textarea, #m-why').length).withContext('one reason for both').toBe(1);
    button(asked, 'Valider avec cet écart').click(); asked.detectChanges();
    http.expectNone('/api/factures/f1/validate');
    expect(asked.nativeElement.textContent).toContain('Expliquez en quelques mots.');
    write(asked, 'cp-reason', 'Reçue en retard');
    button(asked, 'Valider avec cet écart').click();
    expect(http.expectOne('/api/factures/f1/validate').request.body).toEqual({ reason: 'Reçue en retard' });

    const stopped = compare({ ...AGREES, points: [{ ...POINT, mode: 'BLOCK' }] });
    expect(button(stopped, 'Valider')).toBeUndefined();
    expect(stopped.nativeElement.textContent).toContain('Validation bloquée');
  });

  it('T124: the closed month is said while the invoice is typed', fakeAsync(() => {
    const f = form();
    chooseOrder(f);
    tick(300);
    const asked = http.expectOne(r => r.url === '/api/factures/month-check');
    expect(asked.request.params.get('projectId')).toBe('p1');
    asked.flush([{ ...POINT, mode: 'WARN' }]);
    f.detectChanges();
    expect(f.nativeElement.querySelector('[role=status].wait').textContent).toContain('ce mois est clôturé');
    flush();
  }));

  it('no gap: one click; blocked: no button', () => {
    const ok = compare({ ...MATCH, needs: 'NOTHING', lines: [{ ...MATCH.lines[0], gaps: [] }] });
    expect(ok.nativeElement.querySelector('#m-why')).toBeNull();
    button(ok, 'Valider la facture').click();
    expect(http.expectOne('/api/factures/f1/validate').request.body).toEqual({ reason: null });
    const no = compare({ ...MATCH, needs: 'BLOCKED' });
    expect(button(no, 'Valider')).toBeUndefined();
    expect(no.nativeElement.textContent).toContain('Validation bloquée');
  });
});
