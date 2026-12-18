import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { MessageService } from 'primeng/api';
import { dueLook, localDay, payProblem } from '@app/core/models/payable.model';
import { ProjectService } from './project.service';
import { PurchaseService } from './purchase.service';

/** V1.3: what the « À payer » screens rely on. */
describe('payables V1.3', () => {
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting(), MessageService] });
    http = TestBed.inject(HttpTestingController);
  });

  it('reads the invoices from the page the server sends, with what is left', () => {
    let refs: (number | null | undefined)[] = [];
    TestBed.inject(PurchaseService).loadFactures(true, 'p1', 'VALIDATED').subscribe(l => (refs = l.map(f => f.leftToPay)));
    http.expectOne(r => r.url === '/api/factures').flush({ items: [{ id: 'f1', status: 'VALIDATED', leftToPay: 700 }], total: 1 });
    expect(refs).toEqual([700]);
  });

  it('offers « Siège » for money only, not as a chantier', () => {
    const projects = TestBed.inject(ProjectService);
    const server = [{ id: 's', name: 'Siège', kind: 'SIEGE' }, { id: 'c', name: 'PRJ-B', kind: 'CHANTIER' }];
    let chantiers: string[] = [];
    let carriers: string[] = [];
    projects.options().subscribe(l => (chantiers = l.map(p => p.id)));
    http.expectOne('/api/projects/options').flush(server);
    projects.carriers().subscribe(l => (carriers = l.map(p => p.id)));
    http.expectOne('/api/projects/options').flush(server);
    expect(chantiers).toEqual(['c']);
    expect(carriers).toEqual(['s', 'c']);
  });

  it('says in words how urgent a due date is', () => {
    expect(dueLook('LATE').label).toBe('En retard');
    expect(dueLook('WEEK').label).toBe('Sous 7 jours');
    expect(dueLook('NONE').label).toBe('Sans échéance');
  });

  it('refuses a payment above what is left, and accepts exactly what is left', () => {
    expect(payProblem(700, 700, 'pot')).toBeNull();
    expect(payProblem(700.001, 700, 'pot')).toContain('dépasse');
    expect(payProblem(0, 700, 'pot')).toContain('montant');
    expect(payProblem(10, 700, null)).toContain('compte');
  });

  it('keeps the local day just after midnight', () => {
    expect(localDay(new Date(2026, 11, 1, 0, 30))).toBe('2026-12-01');
  });
});
