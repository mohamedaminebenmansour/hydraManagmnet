import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { MessageService } from 'primeng/api';
import { StartMarkComponent } from './start-mark.component';
import { StartingBalance } from './starting-balance.api';

/** T118 (docs/modules/platform/soldes-de-depart.md): the mark beside a balance, and how a person takes it away. */
describe('Solde de départ non vérifié (T118)', () => {
  const balance = (over: Partial<StartingBalance> = {}): StartingBalance => ({ kind: 'SUB', refId: 'r1', version: 2, target: 'c1', name: 'ST-1 · CT-1', project: 'PRJ-A', asOf: '2026-11-30',
    facts: [{ label: 'Déjà payé', amount: 20000 }], typedBy: 'A', typedAt: '2026-12-01T10:00:00Z', checked: false, proof: null, checkedBy: null, checkedAt: null, mayCheck: true, mayUndo: false, ...over });

  function mark(target: string | null, items: StartingBalance[], unchecked = 1) {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([]), MessageService] });
    const http = TestBed.inject(HttpTestingController), f = TestBed.createComponent(StartMarkComponent);
    f.componentRef.setInput('target', target);
    f.detectChanges();
    http.expectOne(r => r.url === '/api/starting-balances' && r.params.get('target') === target).flush({ items, total: items.length, page: 0, size: 50, all: 3, unchecked });
    f.detectChanges();
    return { f, http, el: f.nativeElement as HTMLElement };
  }

  it('sends the version that was read and the paper, then reads again', () => {
    const { f, http, el } = mark('c1', [balance()]);
    expect(el.textContent).toContain('non vérifié');
    el.querySelector<HTMLButtonElement>('p button')!.click();
    f.detectChanges();
    const input = el.querySelector<HTMLInputElement>('#start-proof')!;
    input.value = ' Attachement n°4 ';
    input.dispatchEvent(new Event('input'));
    f.detectChanges();
    Array.from(el.querySelectorAll('button')).find(b => b.textContent!.includes('Les montants sont justes'))!.click();
    const sent = http.expectOne('/api/starting-balances/SUB/r1/check');
    expect(sent.request.body).toEqual({ version: 2, proof: 'Attachement n°4' });
    sent.flush(null);
    http.expectOne(r => r.url === '/api/starting-balances').flush({ items: [balance({ checked: true, checkedBy: 'B', checkedAt: '2026-12-02T10:00:00Z', mayCheck: false })], total: 1, page: 0, size: 50, all: 3, unchecked: 0 });
    f.detectChanges();
    expect(el.textContent).toContain('vérifié par B');
  });

  it('who typed it is told that another person verifies it', () => {
    const { f, el } = mark('c1', [balance({ mayCheck: false })]);
    el.querySelector<HTMLButtonElement>('p button')!.click();
    f.detectChanges();
    expect(el.textContent).toContain('Une autre personne');
    expect(el.querySelector('#start-proof')).toBeNull();
  });

  it('on the page of the money: one line, and nothing when all is verified', () => {
    expect(mark(null, [balance()], 3).el.textContent).toContain('3 soldes de départ');
    TestBed.resetTestingModule();
    expect(mark(null, [], 0).el.textContent!.trim()).toBe('');
  });
});
