import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { MessageService } from 'primeng/api';
import { ControlPoint } from '@app/core/services/control.service';
import { ControlsComponent } from '@app/features/entreprise/controls.component';
import { TestsComponent } from '@app/features/market/tests.component';
import { ControlPointsComponent, mayGoOn } from './control-points.component';

const point = (mode: ControlPoint['mode'], text = mode): ControlPoint => ({ code: 'X', mode, label: 'X', text });

describe('the checks before an action', () => {
  beforeEach(() => TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting(), MessageService] }));

  it('a warning never stops, a reason must be written, a block stops', () => {
    expect(mayGoOn([], '')).toBeTrue();
    expect(mayGoOn([point('WARN')], '')).toBeTrue();
    expect(mayGoOn([point('REASON')], '  a ')).toBeFalse();
    expect(mayGoOn([point('REASON')], 'accord oral')).toBeTrue();
    expect(mayGoOn([point('REASON'), point('BLOCK')], 'accord oral')).toBeFalse();
  });

  it('T442: a second person asks for a reason, comes after a block and before a reason', () => {
    expect(mayGoOn([point('SECOND')], '')).toBeFalse();
    expect(mayGoOn([point('SECOND')], 'le client a demandé')).toBeTrue();
    const f = TestBed.createComponent(ControlPointsComponent);
    f.componentRef.setInput('points', [point('WARN'), point('REASON'), point('SECOND')]);
    f.detectChanges();
    const el: HTMLElement = f.nativeElement;
    expect(Array.from(el.querySelectorAll('li')).map(l => l.className)).toEqual(['second', 'reason', 'warn']);
    expect(el.querySelector('textarea')).not.toBeNull();
  });

  it('T338: one press gives the amount that was meant', () => {
    const f = TestBed.createComponent(ControlPointsComponent);
    let meant = 0;
    f.componentInstance.correct.subscribe(v => meant = v);
    f.componentRef.setInput('points', [{ ...point('WARN'), instead: 20 }, point('WARN')]);
    f.detectChanges();
    const buttons = f.nativeElement.querySelectorAll('button');
    expect(buttons.length).toBe(1);
    expect(buttons[0].textContent).toContain('Oui, 20 TND');
    buttons[0].click();
    expect(meant).toBe(20);
  });

  it('what blocks comes first, and no reason is asked when nothing can go on', () => {
    const f = TestBed.createComponent(ControlPointsComponent);
    f.componentRef.setInput('points', [point('WARN'), point('REASON'), point('BLOCK')]);
    f.detectChanges();
    const el: HTMLElement = f.nativeElement;
    expect(Array.from(el.querySelectorAll('li')).map(l => l.className)).toEqual(['block', 'reason', 'warn']);
    expect(el.querySelector('textarea')).toBeNull();
    f.componentRef.setInput('points', [point('REASON')]);
    f.detectChanges();
    expect(el.querySelector('textarea')).not.toBeNull();
  });

  it('the settings page sends the whole rule, with the amount as a number', () => {
    const f = TestBed.createComponent(ControlsComponent), http = TestBed.inject(HttpTestingController);
    f.detectChanges();
    const control = { code: 'ORDER_APPROVER', group: 'ORDER', label: 'Visa', help: '', mode: 'WARN', fromAmount: 1000, limitLabel: null, limitUnit: null, limit: null, changed: false };
    http.expectOne('/api/controls').flush({ controls: [control], tests: [], clauses: [], orderNumber: { pattern: 'BC-{ANNEE}-{NUMERO}', example: 'BC-2026-0001', choices: [] } });
    http.expectOne(r => r.url === '/api/controls/passes').flush({ items: [], total: 0 });
    f.detectChanges();
    const amount = f.nativeElement.querySelector('.control input') as HTMLInputElement;
    amount.value = '2 500,5';
    amount.dispatchEvent(new Event('change'));
    expect(http.expectOne('/api/controls/ORDER_APPROVER').request.body).toEqual({ mode: 'WARN', fromAmount: 2500.5, limit: null });
  });

  it('a proposed test is not shown as needed, and « Tout accepter » sends only the proposals', () => {
    const f = TestBed.createComponent(TestsComponent), http = TestBed.inject(HttpTestingController);
    f.componentRef.setInput('project', 'p1'); f.componentRef.setInput('today', '2026-12-23');
    f.detectChanges();
    http.expectOne(r => r.url === '/api/quality/tests').flush({
      tests: [{ id: 't1', label: 'Étanchéité', words: null, stopped: false }, { id: 't2', label: 'Béton', words: null, stopped: false }],
      articles: [{ id: 'a1', articleNo: '1', designation: 'Conduite', unit: 'ml', quantity: 500, needs: [{ testId: 't1', state: 'PROPOSED' }, { testId: 't2', state: 'NEEDED' }] }],
      reports: [{ id: 'r1', articleId: 'a1', article: 'Conduite', unit: 'ml', testId: 't2', test: 'Béton', testedOn: '2026-12-01', conform: true, quantity: 200, reference: null, note: null, documentId: null, by: null }],
      canWrite: true });
    f.detectChanges();
    const text: string = f.nativeElement.textContent;
    expect(text).toContain('Étanchéité : proposé');
    expect(text).toContain('Béton : PV pour 200 ml');
    (Array.from(f.nativeElement.querySelectorAll('button')) as HTMLButtonElement[]).find(b => b.textContent!.includes('Tout accepter'))!.click();
    expect(http.expectOne(r => r.method === 'PUT').request.body).toEqual([{ articleId: 'a1', testId: 't1', needed: true }]);
  });
});
