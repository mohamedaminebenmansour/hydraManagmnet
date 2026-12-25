import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { MessageService } from 'primeng/api';
import { LawPapersComponent } from './law-papers.component';
import { LawPapers, WageSituation } from './papers.api';

/** T166 (docs/modules/subcontract/papiers-du-sous-traitant.md): guarantee and « ses ouvriers sont payés ». */
describe('Papiers du sous-traitant (T166)', () => {
  const situation = (number: number, o: Partial<WageSituation> = {}): WageSituation => ({ id: 's' + number, number, to: '2026-11-30', answer: null, documentId: null, by: null, at: null, version: 0, ...o });
  const PAGE: LawPapers = { guarantee: { answer: null, amount: null, until: null, ended: false, documentId: null, by: null, at: null, version: 0 }, situations: [situation(1)], canWrite: true };
  let f: ComponentFixture<LawPapersComponent>, http: HttpTestingController;
  const el = () => f.nativeElement as HTMLElement;
  const flat = () => el().textContent!.replace(/[\s\u00a0\u202f]+/g, ' ');
  const button = (label: string) => Array.from(el().querySelectorAll('button')).find(b => b.textContent!.trim().includes(label));
  const press = (label: string) => { button(label)!.click(); f.detectChanges(); };

  function open(p: Partial<LawPapers> = {}): void {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting(), MessageService] });
    http = TestBed.inject(HttpTestingController);
    f = TestBed.createComponent(LawPapersComponent);
    f.componentRef.setInput('contract', 'c1');
    f.detectChanges();
    http.expectOne('/api/subcontracts/c1/papers').flush({ ...PAGE, ...p });
    f.detectChanges();
  }

  it('one press answers for a situation; the same press again takes the answer back', () => {
    open({ situations: [situation(2), situation(1, { answer: 'YES', version: 3, by: 'A', at: '2026-12-01T10:00:00Z' })] });
    expect(flat()).toContain('Personne n\'a répondu');
    button('Payés')!.click();
    expect(http.expectOne('/api/subcontracts/attachments/s2/workers-paid').request.body).toEqual({ answer: 'YES', version: 0 });
    // eslint-disable-next-line @typescript-eslint/no-explicit-any
    (f.componentInstance as any).say(situation(1, { answer: 'YES', version: 3 }), 'YES');
    expect(http.expectOne('/api/subcontracts/attachments/s1/workers-paid').request.body).toEqual({ answer: null, version: 3 });
  });

  it('the guarantee keeps its amount and its end only when it is received; a wrong amount is not sent', () => {
    open();
    const radios = Array.from(el().querySelectorAll<HTMLInputElement>('input[type=radio]'));
    radios[0].click(); f.detectChanges();
    const amount = el().querySelector<HTMLInputElement>('#lp-amount')!;
    const type = (v: string) => { amount.value = v; amount.dispatchEvent(new Event('input')); f.detectChanges(); };
    type('x');
    press('Enregistrer la garantie');
    http.expectNone(r => r.method === 'PUT');
    type('6000,500');
    press('Enregistrer la garantie');
    const put = http.expectOne(r => r.method === 'PUT');
    expect(put.request.body).toEqual({ answer: 'GIVEN', amount: 6000.5, until: null, version: 0 });
  });

  it('who only reads sees the answers without a button; old situations wait behind one press', () => {
    open({ canWrite: false, situations: [7, 6, 5, 4, 3, 2, 1].map(n => situation(n)) });
    expect(button('Payés')).toBeUndefined();
    expect(flat()).toContain('Pas dit');
    expect(flat()).not.toContain('Situation n° 2');
    press('Voir les 2 plus anciennes');
    expect(flat()).toContain('Situation n° 1');
  });

  it('asks the questions and never says what the law wants', () => {
    open();
    expect(flat()).toContain('Questions à poser à votre avocat');
    expect(flat()).toContain('n\'affirme rien');
    expect(flat()).not.toMatch(/obligatoire|la loi|20 %|décret/i);
  });
});
