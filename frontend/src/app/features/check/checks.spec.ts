import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideZoneChangeDetection } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { NoopAnimationsModule } from '@angular/platform-browser/animations';
import { provideRouter } from '@angular/router';
import { MessageService } from 'primeng/api';
import { AuthService } from '@app/core/auth.service';
import { PERM } from '@app/core/permissions';
import { CheckLine, CheckSummary } from './check.api';
import { ChecksComponent } from './checks.component';

const summary = (o: Partial<CheckSummary>): CheckSummary => ({ code: 'ST_PAID', question: 'Sous-traitants ?', sideA: 'Travail', sideB: 'Payé', rule: 'Payé ≤ travail', checked: 4,
  gaps: 0, gapTotal: 0, noProof: 0, accepted: 0, olderGaps: 0, leftOut: null, followedBy: null, ...o });
const LINE: CheckLine = { key: 'p1:45', label: 'Livraison BL-0045', who: 'FRN-1', projectName: 'PRJ-A', amountA: 800, amountB: 1150, gap: 350, state: 'GAP', since: '2026-12-20' };

describe('« Deux preuves » (T38)', () => {
  const setup = (summaries: CheckSummary[], ...perms: string[]) => {
    TestBed.configureTestingModule({
      imports: [ChecksComponent, NoopAnimationsModule],
      providers: [provideZoneChangeDetection(), provideHttpClient(), provideHttpClientTesting(), provideRouter([]), MessageService,
        { provide: AuthService, useValue: { can: (p: string) => perms.includes(p), me: () => null } }],
    });
    const f = TestBed.createComponent(ChecksComponent), http = TestBed.inject(HttpTestingController);
    f.detectChanges();
    http.expectOne(r => r.url === '/api/checks').flush(summaries);
    f.detectChanges();
    const text = () => (f.nativeElement as HTMLElement).textContent!.replace(/\s+/g, ' ');
    return { f, http, text };
  };
  const page = (items: CheckLine[]) => ({ items, total: items.length, gapTotal: 350, gaps: items.length, noProof: 0, accepted: 0, ok: 0, page: 0, size: 50 });

  it('opens on the control that has a gap, and says how many lines the others looked at', () => {
    const { f, http, text } = setup([summary({}), summary({ code: 'DOUBLE_PAY', question: 'Livraison ?', gaps: 1, gapTotal: 350 })], PERM.CASH_READ);
    http.expectOne(r => r.url === '/api/checks/DOUBLE_PAY').flush(page([LINE]));
    f.detectChanges();
    expect(text()).toContain("D'accord");
    expect(text()).toContain('4 lignes regardées');
    expect(text()).toContain('1 écart, 350,000');
    expect(f.nativeElement.querySelector('[aria-pressed="true"]').textContent).toContain('Livraison ?');
  });

  it('nothing looked at is not shown as an agreement, and older gaps are said', () => {
    const { http, text } = setup([summary({ checked: 0, olderGaps: 2 })], PERM.CASH_READ);
    http.expectOne(r => r.url === '/api/checks/ST_PAID').flush(page([]));
    expect(text()).toContain('Rien à contrôler');
    expect(text()).not.toContain("D'accord");
    expect(text()).toContain('2 écarts plus anciens');
  });

  it('shows both proofs, without a link to an invoice this person may not open', () => {
    const { f, http } = setup([summary({ code: 'DOUBLE_PAY', gaps: 1 })], PERM.CASH_READ);
    http.expectOne(r => r.url === '/api/checks/DOUBLE_PAY').flush(page([LINE]));
    f.detectChanges();
    (f.nativeElement.querySelector('tbody tr') as HTMLElement).click();
    http.expectOne(r => r.url === '/api/checks/DOUBLE_PAY/line' && r.params.get('key') === 'p1:45').flush({ line: LINE, sideA: 'Factures', sideB: 'Paiements', rule: 'R',
      proofsA: [{ label: 'Facture FA-45', detail: null, date: '2026-12-10', amount: 800, link: '/stock/factures/f1' }],
      proofsB: [{ label: 'OP-1', detail: 'Bon BL-0045', date: '2026-12-12', amount: 800, link: '/tresorerie/operations/m1' }],
      decision: null, decisionHolds: false, mayDecide: false, whyNot: null });
    f.detectChanges();
    const panel = document.querySelector('dialog')!;
    expect(panel.textContent).toContain('Facture FA-45');
    expect(Array.from(panel.querySelectorAll('a')).map(a => a.getAttribute('href'))).toEqual(['/tresorerie/operations/m1']);
  });

  it('accepts a gap only with a reason, and sends the gap that was read', () => {
    const { f, http } = setup([summary({ code: 'DOUBLE_PAY', gaps: 1 })], PERM.CASH_READ);
    http.expectOne(r => r.url === '/api/checks/DOUBLE_PAY').flush(page([LINE]));
    f.detectChanges();
    (f.nativeElement.querySelector('tbody tr') as HTMLElement).click();
    http.expectOne(r => r.url === '/api/checks/DOUBLE_PAY/line').flush({ line: LINE, sideA: 'Factures', sideB: 'Paiements', rule: 'R', proofsA: [], proofsB: [],
      decision: null, decisionHolds: false, mayDecide: true, whyNot: null });
    f.detectChanges();
    const button = Array.from(document.querySelectorAll('button')).find(b => b.textContent!.includes("Accepter l'écart"))!;
    button.click();
    f.detectChanges();
    expect(document.body.textContent).toContain('Écrivez pourquoi, en quelques mots.');
    http.expectNone(r => r.method === 'POST');
    const why = document.querySelector<HTMLTextAreaElement>('#ck-why')!;
    why.value = 'Transport ajouté';
    why.dispatchEvent(new Event('input'));
    f.detectChanges();
    button.click();
    const post = http.expectOne('/api/checks/DOUBLE_PAY/decisions');
    expect(post.request.body).toEqual({ key: 'p1:45', gap: 350, reason: 'Transport ajouté' });
    post.flush(null, { status: 204, statusText: 'No Content' });
    http.expectOne(r => r.url === '/api/checks');              // the counts are read again
  });
});
