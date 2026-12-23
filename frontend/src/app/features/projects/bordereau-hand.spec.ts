import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideZoneChangeDetection } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { MessageService } from 'primeng/api';
import { BordereauLine } from '@app/core/models/bordereau.model';
import { BordereauHandComponent } from './bordereau-hand.component';

/** T91: articles added, stopped and priced by hand. Invented data only. */
describe('Articles à la main (T91)', () => {
  const base = '/api/projects/p1/bordereau';
  const change = { amount: 50000, before: null, initial: 50000, percent: 0, limit: 20, over: false, provisional: 0, provisionalAmount: 0, added: 0, removed: 0, changed: 0 };
  const uses = { used: false, billed: 0, laid: 0, expenses: 0, contracts: 0 };
  const mark = { lineId: 'l1', articleId: 'a1', provisional: false, stoppedOn: null, stopReason: null, uses };
  const page = (o = {}) => ({ versionId: 'v1', status: 'ACTIVE', draftId: null, draftLabel: null, marks: [mark], change,
    sections: [{ path: ['Série 100'], articles: 2, nextNo: '103' }, { path: ['Série 200'], articles: 1, nextNo: '202' }], ...o });
  const line = { id: 'l1', versionId: 'v1', sectionPath: ['Série 100'], articleNo: '101', sortOrder: 1, designation: 'Pose PEHD', unit: 'ML', quantity: 1000, unitPrice: 20 } as BordereauLine;
  let fixture: ComponentFixture<BordereauHandComponent>;
  let http: HttpTestingController;
  let moved: string[];

  const start = (answer: object | null, canWrite = true) => {
    TestBed.configureTestingModule({ providers: [provideZoneChangeDetection(), provideHttpClient(), provideHttpClientTesting(), provideRouter([]), MessageService] });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(BordereauHandComponent);
    moved = [];
    fixture.componentInstance.moved.subscribe(v => moved.push(v));
    fixture.componentRef.setInput('projectId', 'p1');
    fixture.componentRef.setInput('versionId', answer ? 'v1' : null);
    fixture.componentRef.setInput('canWrite', canWrite);
    fixture.detectChanges();
    if (answer) http.expectOne(`${base}/versions/v1/hand`).flush(answer);
    fixture.detectChanges();
  };
  const text = () => (document.body.textContent ?? '').replace(/[\s\u00a0\u202f]+/g, ' ');
  const button = (label: string) => Array.from(document.querySelectorAll('button')).find(b => b.textContent!.trim() === label);
  const press = (label: string) => { button(label)!.click(); fixture.detectChanges(); };
  const type = (id: string, value: string) => {
    const box = document.querySelector<HTMLInputElement>(`[id^="${id}"]`)!;
    box.value = value;
    box.dispatchEvent(new Event('input'));
    fixture.detectChanges();
  };
  afterEach(() => { fixture.destroy(); http.verify(); });

  it('adds an article in the clicked series, with the number proposed', () => {
    start(page());
    fixture.componentInstance.add('Série 200');
    fixture.detectChanges();
    expect(document.querySelector<HTMLInputElement>('[id^="art-no-"]')!.value).toBe('202');
    expect(text()).toContain('Le bordereau actif ne change pas : HYDRA en prépare une copie en brouillon.');
    press('Ajouter au brouillon');
    expect(text()).toContain('Complétez les champs signalés.');
    type('art-name-', 'Rocher'); type('art-unit-', 'm3'); type('art-qty-', '1 250,5'); type('art-price-', '60');
    expect(text()).toContain('75 030,000 TND HT');
    press('Ajouter au brouillon');
    const sent = http.expectOne(`${base}/hand/add`);
    expect(sent.request.body).toEqual({ versionId: 'v1', section: ['Série 200'], reason: 'FORGOTTEN', provisional: false,
      lines: [{ articleNo: '202', designation: 'Rocher', unit: 'm3', quantity: 1250.5, unitPrice: 60 }] });
    sent.flush({ versionId: 'v2', label: 'Modification', prepared: true, lineIds: ['x'] });
    expect(moved).toEqual(['v2']);
  });

  it('puts the lines pasted from Excel in the form, to check before saving', () => {
    start(page());
    press('Ajouter un article');
    press('Coller depuis Excel');
    type('art-paste', '103\tVanne\tu\t2\t');
    press('Lire ces lignes');
    http.expectOne(`${base}/hand/read`).flush([{ articleNo: '103', designation: 'Vanne', unit: 'u', quantity: 2, unitPrice: null, problem: 'Il manque le prix.' }]);
    fixture.detectChanges();
    expect(document.querySelector<HTMLInputElement>('[id^="art-name-"]')!.value).toBe('Vanne');
    expect(text()).toContain('1 article lu, 1 à compléter.');
    expect(text()).toContain('Écrivez le prix.');
  });

  it('offers « Arrêter » for a used article and « Retirer » for one never used', () => {
    start(page({ marks: [{ ...mark, uses: { ...uses, used: true, billed: 600 } }] }));
    fixture.componentInstance.openLine(line);
    fixture.detectChanges();
    expect(text()).toContain('Déjà utilisé : 600 ML décomptés.');
    expect(button('Retirer du bordereau')).toBeUndefined();
    type('art-stop', 'Supprimé par le client');
    press("Arrêter l'article");
    const sent = http.expectOne(`${base}/articles/a1/stop`);
    expect(sent.request.body).toEqual({ reason: 'Supprimé par le client' });
    sent.flush(null);
    http.expectOne(`${base}/versions/v1/hand`).flush(page());
    fixture.detectChanges();
    fixture.componentInstance.openLine(line);
    fixture.detectChanges();
    expect(button('Retirer du bordereau')).toBeDefined();
  });

  it('says what the draft changes, and when an avenant is needed', () => {
    start(page({ status: 'DRAFT', change: { ...change, amount: 61000, before: 50000, percent: 22, over: true, added: 2, removed: 1, provisional: 1, provisionalAmount: 6000 } }));
    expect(text()).toContain('Ce brouillon : 2 articles ajoutés, 1 article retiré. Marché 50 000,000 → 61 000,000 TND HT. +22 % par rapport au montant initial : un avenant est à signer avec le client. 1 prix provisoire hors du marché : 6 000,000 TND HT.');
  });

  it('shows no button to who only reads, and one to start without any bordereau', () => {
    start(page(), false);
    expect(button('Ajouter un article')).toBeUndefined();
    fixture.destroy();
    TestBed.resetTestingModule();
    start(null);
    press('Ajouter un article');
    expect(text()).toContain('Ce chantier n\'a pas encore de bordereau');
  });
});
