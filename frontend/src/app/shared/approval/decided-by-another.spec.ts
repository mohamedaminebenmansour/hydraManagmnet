import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideZoneChangeDetection } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { MessageService } from 'primeng/api';
import { DecisionsComponent } from './decisions.component';

/** T314: two people decide in the same minute. The line of the second one leaves; the sentence of the server stays. */
describe('A decision already made by another person (T314)', () => {
  const line = (step: string) => ({ stepInstanceId: step, instanceId: 'i1', subjectType: 'CASH_MOVEMENT', subjectId: 'm1', who: 'ST-1', amount: 1200, what: null, invoice: null, source: null, projectName: 'PRJ-A',
    askedBy: null, since: null, late: false, stepName: 'Visa', act: 'APPROVE', paper: null, hasPaper: true, looks: [], canApprove: true, bulk: false });
  const page = (items: unknown[]) => ({ total: items.length, late: 0, page: 0, size: 20, items });

  for (const [what, next] of [['the line leaves', []], ['the line is already at its next step', [line('s2')]]] as [string, unknown[]][]) {
    it(`${what}: the sentence of the server is above the list`, () => {
      TestBed.configureTestingModule({ providers: [provideZoneChangeDetection(), provideRouter([]), provideHttpClient(), provideHttpClientTesting(), MessageService] });
      const f = TestBed.createComponent(DecisionsComponent), http = TestBed.inject(HttpTestingController), el = f.nativeElement as HTMLElement;
      const list = () => http.expectOne(r => r.url === '/api/my-actions/decisions');
      f.detectChanges();
      list().flush(page([line('s1')]));
      f.detectChanges();
      Array.from(el.querySelectorAll('button')).find(b => b.textContent!.trim() === 'Valider')!.click();
      http.expectOne({ method: 'POST', url: '/api/processes/i1/steps/s1/complete' })
        .flush({ code: 'STEP_NOT_PENDING', message: 'Cette étape a déjà été traitée par une autre personne.' }, { status: 409, statusText: 'Conflict' });
      list().flush(page(next));
      f.detectChanges();
      expect(el.querySelector('[role=alert]')?.textContent).toContain('ST-1 : Cette étape a déjà été traitée par une autre personne.');
      expect(el.querySelectorAll('hydra-decision-row').length).toBe(next.length);
    });
  }
});
