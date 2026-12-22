import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideZoneChangeDetection } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { MessageService } from 'primeng/api';
import { routes } from '@app/app.routes';
import { CASH_MANIFEST } from '../cash.manifest';
import { BatchDetail, BatchLine, Change } from './batch.api';
import { BatchLinesComponent } from './batch-lines.component';
import { CashBatchComponent } from './batch.component';
import { afterRefill, day, lateLook, lineProblem, newLineErrors, rowState, sinceText, stateLook } from './batch-words';

const flat = (s: string) => s.replace(/[\s\u00a0\u202f]+/g, ' ').trim();
const paths = routes.flatMap(r => r.children ?? []).map(r => r.path ?? '');
const exists = (to: string) => paths.some(p => new RegExp('^/' + p.replace(/:\w+/g, '[^/]+') + '$').test(to));

/** Invented figures (PRJ-A, CHEF-1): a box of 1 000 TND with three tickets of the week. */
const line = (o: Partial<BatchLine> = {}): BatchLine => ({
  id: 'l1', entryId: 'e1', typed: false, date: '2027-01-04', label: 'Gasoil 20 L', partyName: null, nature: 'CARBURANT', amount: 45,
  retained: true, retainedAmount: 45, counted: 45, reason: null, photoId: 'd1', mediaId: 'm1', author: 'CHEF-1', marks: [], movementId: null,
  movementNumber: null, ...o,
});
const detail = (o: Partial<BatchDetail> = {}): BatchDetail => ({
  head: { id: 'b1', kind: 'BOX', number: null, status: 'DRAFT', potId: 'p1', potName: 'Caisse PRJ-A', holderName: 'CHEF-1', projectId: 'pr1',
    projectName: 'PRJ-A', partyId: null, partyName: null, tickets: 3, ticketTotal: 245, retained: 2, refill: 'NONE', refillAmount: null,
    createdOn: '2027-01-08', validatedAt: null, validatedBy: null },
  holderId: 'u1', balance: 755, floatAmount: 1000, cap: 500, openAdvance: null,
  lines: [line(), line({ id: 'l2', entryId: 'e2', label: 'Cadenas', nature: 'DIVERS', amount: 120, retainedAmount: 100, counted: 100,
    reason: 'Prix du magasin : 100' }), line({ id: 'l3', entryId: 'e3', label: 'Repas', amount: 80, retained: false, retainedAmount: null,
    counted: null, reason: 'Pas pour le chantier' })],
  ticketTotal: 245, retainedTotal: 145, refusedTotal: 100, aboveCap: 1,
  checks: [{ code: 'LINES', ok: true, text: '3 tickets dans le relevé.' }, { code: 'PERSON', ok: true, text: 'Une deuxième personne valide.' }],
  files: [], refillFromPotId: 'p0', sources: [{ potId: 'p0', name: 'Caisse siège', type: 'COMPANY' }], refillMovementId: null, selfPostLimit: 1000,
  canEdit: true, canValidate: true, canSendRefill: false, natures: ['CARBURANT', 'DIVERS'], ...o,
});

describe('Relevés de caisse: words and checks (T25)', () => {
  it('names each state with a word, one column for the relevé then its refill (DS-07)', () => {
    expect(stateLook(rowState('DRAFT', 'NONE')).label).toBe('En préparation');
    expect(stateLook(rowState('VALIDATED', 'TO_SEND')).label).toBe('Recharge à envoyer');
    expect(stateLook(rowState('VALIDATED', 'RECEIVED')).label).toBe('Recharge reçue');
    expect(stateLook(rowState('VALIDATED', 'NONE')).label).toBe('Validé');
    expect(lateLook(true, 50).label).toBe('En retard');
    expect(lateLook(false, 0).label).toBe('Soldée');
    expect(day('2027-01-08')).toBe('08/01/2027');
    expect(sinceText('2027-01-08', 0)).toBe("08/01/2027 · aujourd'hui");
  });

  it('asks the reason of a refusal or a lower amount, the amount and the nature of a retained ticket (CB3)', () => {
    expect(lineProblem(line())).toBeNull();
    expect(lineProblem(line({ retained: false, reason: null }))).toContain('Dites pourquoi');
    expect(lineProblem(line({ counted: null }))).toContain('Lisez le montant');
    expect(lineProblem(line({ nature: null }))).toContain('nature');
    expect(lineProblem(line({ retainedAmount: 40 }))).toContain('réduit');
  });

  it('checks a typed ticket as the server does (CB2): date, label, amount under the cap', () => {
    const ok = { date: '2027-01-04', label: 'Cadenas', partyName: null, nature: null, amount: 20 };
    expect(newLineErrors(ok, '2027-01-08', 500)).toEqual({});
    expect(Object.keys(newLineErrors({ ...ok, date: '2027-02-01' }, '2027-01-08', 500))).toEqual(['date']);
    expect(newLineErrors({ ...ok, amount: 600 }, '2027-01-08', 500)['amount']).toContain('bon pour paiement');
    expect(Object.keys(newLineErrors({ ...ok, label: ' ', amount: null }, '2027-01-08', 500))).toEqual(['label', 'amount']);
  });

  it('asks the delivery note of materials only, and sends it with the whole decision (BL7)', () => {
    TestBed.configureTestingModule({ imports: [BatchLinesComponent], providers: [provideRouter([])] });
    const f = TestBed.createComponent(BatchLinesComponent);
    f.componentRef.setInput('lines', [line(), line({ id: 'l2', label: 'Sable', nature: 'MATERIEL', deliveryRefs: 'BL 45' })]);
    f.componentRef.setInput('edit', true);
    f.componentRef.setInput('deliveries', { l2: ['Bon de livraison BL 45 : déjà payé.'] });
    const sent: Change[] = [];
    f.componentInstance.changed.subscribe(c => sent.push(c.change));
    f.detectChanges();
    const el = f.nativeElement as HTMLElement;
    const fields = el.querySelectorAll<HTMLInputElement>('input.bl');
    expect(fields.length).withContext('not for fuel').toBe(1);
    expect(el.textContent).toContain('déjà payé');
    fields[0].value = ' BL 46 ';
    fields[0].dispatchEvent(new Event('change'));
    expect(sent[0]).toEqual({ retained: true, retainedAmount: 45, nature: 'MATERIEL', reason: null, deliveryRefs: 'BL 46' });
  });

  it('says where the box stands after the refill (CB7)', () => {
    expect(flat(afterRefill(1000, 1000))).toBe('Après la recharge, la caisse revient à son fonds fixe : 1 000,000 TND.');
    expect(flat(afterRefill(950, 1000))).toContain('(−50,000)');
  });

  it('every link opens a page that exists, in the « Argent » tabs', () => {
    for (const to of ['/tresorerie/releves', '/tresorerie/releves/b1', '/tresorerie/avances', '/terrain/e1', '/tresorerie/operations/m1']) {
      expect(exists(to)).withContext(to).toBeTrue();
    }
    expect(CASH_MANIFEST.menu.find(e => e.path === '/tresorerie/releves')?.tab?.place).toBe('argent');
    expect(CASH_MANIFEST.menu.find(e => e.path === '/tresorerie/avances')?.tab?.place).toBe('argent');
  });
});

describe('Relevé page (T25)', () => {
  it('shows the figures, the notice of the tickets above the cap, every ticket with its decision and the checks', () => {
    TestBed.configureTestingModule({
      imports: [CashBatchComponent],
      providers: [provideZoneChangeDetection(), provideRouter([]), provideHttpClient(), provideHttpClientTesting(), MessageService],
    });
    const f = TestBed.createComponent(CashBatchComponent);
    const http = TestBed.inject(HttpTestingController);
    f.detectChanges();
    http.expectOne(r => r.url.startsWith('/api/cash/batches/')).flush(detail());
    f.detectChanges();
    const el: HTMLElement = f.nativeElement;
    expect(flat(el.querySelector('h1')!.textContent!)).toBe('Relevé en préparation · Caisse PRJ-A');
    expect(flat(el.querySelector('.figures .main')!.textContent!)).toContain('145,000');
    expect(flat(el.querySelector('.figures')!.textContent!)).toContain('fonds fixe 1 000,000');
    expect(flat(el.querySelector('.notice')!.textContent!)).toContain('1 ticket du terrain dépasse le plafond de 500,000 TND');
    const rows = Array.from(el.querySelectorAll('app-batch-lines .row:not(.head)'));
    expect(rows.length).toBe(3);
    expect(rows[2].classList).toContain('off');
    expect((rows[1].querySelector('input[id^="rr-"]') as HTMLInputElement).value).toBe('Prix du magasin : 100');
    expect(el.querySelectorAll('.checks li').length).toBe(2);
    expect(el.textContent).toContain('Valider le relevé');
    expect(el.textContent).toContain('Ajouter un ticket');
  });
});
