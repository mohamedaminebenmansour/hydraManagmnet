import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { ContractReadyComponent } from './contract-ready.component';
import { ReadyPage } from './subcontract.api';

/** T42 (docs/modules/period/ce-qui-manque.md MB3, MB4): what is missing before a subcontractor works. */
describe('Avant de commencer (T42)', () => {
  const GUARANTEE = { code: 'GUARANTEE', text: 'Personne n\'a dit s\'il y a une garantie.', doing: 'Répondre' };
  let f: ComponentFixture<ContractReadyComponent>, http: HttpTestingController;
  const flat = () => (f.nativeElement as HTMLElement).textContent!.replace(/[\s\u00a0\u202f]+/g, ' ').trim();
  function open(p: Partial<ReadyPage>): void {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    http = TestBed.inject(HttpTestingController);
    f = TestBed.createComponent(ContractReadyComponent);
    f.componentRef.setInput('contract', 'c1');
    f.detectChanges();
    http.expectOne('/api/subcontracts/c1/proofs/ready').flush({ sentence: null, started: false, over: false, missing: [], ...p });
    f.detectChanges();
  }

  it('says when he starts, what is missing, and opens the place that corrects it', () => {
    open({ sentence: 'Il commence le vendredi 8 janvier, dans 13 jours.', missing: [GUARANTEE] });
    expect(flat()).toContain('Avant de commencer, il manque 1 choseIl commence le vendredi 8 janvier, dans 13 jours.');
    let asked = '';
    f.componentInstance.fix.subscribe(c => (asked = c));
    (f.nativeElement as HTMLElement).querySelector('button')!.click();
    expect(asked).toBe('GUARANTEE');
  });

  it('he works already: the words change', () => {
    open({ started: true, sentence: 'Le travail a commencé.', missing: [GUARANTEE, GUARANTEE] });
    expect(flat()).toContain('Il travaille déjà, il manque encore 2 choses');
  });

  it('everything is there: one line before the work, nothing after it', () => {
    open({});
    expect(flat()).toBe('Tout est là pour commencer.');
  });

  it('nothing is shown when he works and nothing is missing, or when his work is received', () => {
    open({ started: true });
    expect(flat()).toBe('');
  });

  it('is read again when the contract changes, and hides when it cannot be read', () => {
    open({ missing: [GUARANTEE] });
    f.componentRef.setInput('version', 2);
    f.detectChanges();
    http.expectOne('/api/subcontracts/c1/proofs/ready').flush(null, { status: 500, statusText: 'x' });
    f.detectChanges();
    expect(flat()).toBe('');
  });
});
