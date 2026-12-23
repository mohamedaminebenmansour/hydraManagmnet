import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideZoneChangeDetection } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { MessageService } from 'primeng/api';
import { BordereauArticlesComponent } from './bordereau-articles.component';

/** T87: « Articles à confirmer ». Invented data only. */
describe('Articles à confirmer (T87)', () => {
  const url = '/api/projects/p1/bordereau/versions/v2/articles';
  const line = { lineId: 'l1', articleId: 'n1', section: 'LOT 1', articleNo: '1.1', designation: 'Tuyau PEHD DN 200', unit: 'ML', quantity: 1000, unitPrice: 80, state: 'TO_CONFIRM',
    rule: 'Même numéro dans la même section, autre nom', sure: false, proposed: ['a1'], was: null };
  const old = { articleId: 'a1', section: 'LOT 1', articleNo: '1.1', designation: 'Tuyau PEHD DN200', unit: 'ML', quantity: 1000, unitPrice: 80,
    uses: { used: true, billed: 400, laid: 0, expenses: 1, contracts: 0 } };
  const match = (o = {}) => ({ versionId: 'v2', status: 'DRAFT', lines: [line], missing: [old], toConfirm: 1, blocking: 1, ...o });
  let fixture: ComponentFixture<BordereauArticlesComponent>;
  let http: HttpTestingController;

  const start = (answer: object, canWrite = true) => {
    TestBed.configureTestingModule({ providers: [provideZoneChangeDetection(), provideHttpClient(), provideHttpClientTesting(), MessageService] });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(BordereauArticlesComponent);
    fixture.componentRef.setInput('projectId', 'p1');
    fixture.componentRef.setInput('versionId', 'v2');
    fixture.componentRef.setInput('canWrite', canWrite);
    fixture.detectChanges();
    http.expectOne(url).flush(answer);
    fixture.detectChanges();
  };
  const text = () => (document.body.textContent ?? '').replace(/[\s\u00a0\u202f]+/g, ' ');
  const press = (label: string) => {
    Array.from(document.querySelectorAll('button')).find(b => b.textContent!.trim() === label)!.click();
    fixture.detectChanges();
  };
  afterEach(() => { fixture.destroy(); http.verify(); });

  it('says nothing when there is nothing to say', () => {
    start(match({ lines: [], missing: [], toConfirm: 0, blocking: 0 }));
    expect((fixture.nativeElement as HTMLElement).querySelector('.bar')).toBeNull();
  });

  it('shows the rule and what is recorded, and sends « le même »', () => {
    start(match());
    expect(text()).toContain('1 article ressemble à un ancien article : est-ce le même ? Répondez avant d\'activer.');
    press('Répondre');
    expect(text()).toContain('Même numéro dans la même section, autre nom');
    expect(text()).toContain('400 ML décomptés, 1 dépense');
    press('Le même article');
    const sent = http.expectOne(r => r.method === 'PUT' && r.url === url);
    expect(sent.request.body).toEqual([{ lineId: 'l1', articleId: 'a1' }]);
    sent.flush(match({ lines: [{ ...line, state: 'LINKED', was: '1.1 — Tuyau PEHD DN200', proposed: [] }], missing: [], toConfirm: 0, blocking: 0 }));
    fixture.detectChanges();
    expect(text()).toContain('Rien à confirmer.');
    expect(text()).toContain('Le même article que « 1.1 — Tuyau PEHD DN200 »');
  });

  it('« un autre article » is an answer too', () => {
    start(match());
    press('Répondre');
    press('Un autre article');
    const sent = http.expectOne(r => r.method === 'PUT');
    expect(sent.request.body).toEqual([{ lineId: 'l1', articleId: null }]);
    sent.flush(match({ lines: [{ ...line, state: 'SEPARATE', proposed: [] }], toConfirm: 0, blocking: 0 }));
    fixture.detectChanges();
    expect(text()).toContain('1 article déjà utilisé n\'est plus dans cette version. Il reste compté.');
  });

  it('who only reads sees the question, without buttons to answer', () => {
    start(match(), false);
    press('Voir');
    expect(text()).toContain('Même numéro dans la même section, autre nom');
    expect(text()).not.toContain('Un autre article');
  });
});
