import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { MessageService } from 'primeng/api';
import { ContractModelsComponent } from './contract-models.component';
import { ContractTextComponent } from './contract-text.component';
import { ModelsPage, TextChoice, TextModel, TextPage } from './text.api';

/** T179 (docs/modules/subcontract/modele-de-contrat.md): the text of a contract and the models of the company. */
describe('Texte du contrat (T179)', () => {
  const choice = (o: Partial<TextChoice> = {}): TextChoice => ({ id: 'm1', label: 'Pose', version: 1, starting: true, arabic: true, holes: [], left: [], ...o });
  const PAGE: TextPage = { choices: [choice()], setting: { lang: 'FR', counts: 'FR' }, made: [], changed: false, signed: false, draft: true, extra: null, canWrite: true };
  const made = { id: 't1', number: 1, says: 'Fait le samedi 26 décembre par A, avec « Pose », version 1.', lang: 'FR' as const };
  let http: HttpTestingController;
  const flat = (e: Element) => e.textContent!.replace(/[\s\u00a0\u202f]+/g, ' ');
  const button = (e: Element, label: string) => Array.from(e.querySelectorAll('button')).find(b => b.textContent!.trim().includes(label));

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([]), MessageService] });
    http = TestBed.inject(HttpTestingController);
  });

  function open(p: Partial<TextPage> = {}): { f: ComponentFixture<ContractTextComponent>; el: HTMLElement } {
    const f = TestBed.createComponent(ContractTextComponent);
    f.componentRef.setInput('contract', 'c1');
    f.componentRef.setInput('party', 'p1');
    f.detectChanges();
    http.expectOne('/api/subcontracts/c1/text').flush({ ...PAGE, ...p });
    f.detectChanges();
    return { f, el: f.nativeElement as HTMLElement };
  }

  it('says what is missing, where to answer, and what is left out, before the text is made', () => {
    const { el } = open({ choices: [choice({ holes: ['durée', 'retard', 'garantie', 'matricule sous-traitant'], left: ['Avance'] })] });
    expect(flat(el)).toContain('4 réponses manquent');
    expect(flat(el)).toContain('Le contrat : durée, retard');
    expect(flat(el)).toContain('Le sous-traitant : matricule');
    expect(flat(el)).toContain('HYDRA n\'a rien à y écrire : avance.');
    expect(flat(el)).toContain('à faire lire par votre avocat');
    expect(button(el, 'Faire le texte, avec 4 blancs')).toBeTruthy();
  });

  it('two presses send one key, and a refusal keeps what was typed', () => {
    const { f, el } = open();
    const x = el.querySelector<HTMLTextAreaElement>('#tx-extra')!;
    x.value = 'Un gardien'; x.dispatchEvent(new Event('input')); f.detectChanges();
    button(el, 'Faire le texte à imprimer')!.click(); f.detectChanges();
    const one = http.expectOne(r => r.method === 'POST');
    expect(one.request.body).toEqual(jasmine.objectContaining({ modelId: 'm1', lang: 'FR', counts: 'FR', extra: 'Un gardien', last: 0 }));
    one.flush({ code: 'CONTROL_REASON_NEEDED', message: 'Un motif' }, { status: 409, statusText: 'x' }); f.detectChanges();
    expect(el.querySelector('#tx-why')).toBeTruthy();
    expect(el.querySelector<HTMLTextAreaElement>('#tx-extra')!.value).toBe('Un gardien');
    button(el, 'Faire le texte')!.click();
    const two = http.expectOne(r => r.method === 'POST');
    expect(two.request.body.id).toBe(one.request.body.id);
    two.flush({ ...PAGE, made: [made] }); f.detectChanges();
    expect(flat(el)).toContain('imprimez-le, faites-le signer par les deux');
    expect(el.querySelector('a.pdf')!.getAttribute('href')).toBe('/api/subcontracts/c1/text/t1/pdf');
    expect(button(el, 'Refaire le texte')).toBeTruthy();
  });

  it('a change after the text is said; signed: nothing more to make', () => {
    expect(flat(open({ made: [made], changed: true }).el)).toContain('refaites-le avant de signer');
    const { el } = open({ made: [made], signed: true });
    expect(flat(el)).toContain('Ajoutez son scan plus bas');
    expect(button(el, 'Refaire le texte')).toBeUndefined();
  });

  it('models: the version to come is on the button, and a stopped one is proposed again', () => {
    const model: TextModel = { id: 'm1', label: 'Pose', active: true, starting: true, used: 2, figures: ['10 %'],
      now: { id: 'v2', number: 2, title: 'T {contrat}', body: 'Corps', titleAr: null, bodyAr: null, lawyerOn: null, lawyerBy: null, by: null, on: '2026-12-26' } };
    const page: ModelsPage = { models: [model, { ...model, id: 'm2', label: 'Vieux', active: false }], setting: { lang: 'FR', counts: 'FR' }, places: ['{contrat}'], canWrite: true };
    const f = TestBed.createComponent(ContractModelsComponent), el = f.nativeElement as HTMLElement;
    f.detectChanges();
    f.componentInstance.show();
    http.expectOne('/api/contract-models').flush(page); f.detectChanges();
    const root = document.body;
    expect(flat(root)).toContain('Plus proposé');
    button(root, 'Ouvrir')!.click(); f.detectChanges();
    expect(flat(root)).toContain('2 contrats ont été faits');
    expect(flat(root)).toContain('Un nombre est écrit dans le texte : 10 %');
    const b = root.querySelector<HTMLTextAreaElement>('#cm-body')!;
    b.value = 'Corps neuf'; b.dispatchEvent(new Event('input')); f.detectChanges();
    button(root, 'Enregistrer la version 3')!.click();
    expect(http.expectOne('/api/contract-models/m1').request.body).toEqual({ label: 'Pose', title: 'T {contrat}', body: 'Corps neuf', titleAr: null, bodyAr: null, number: 2 });
    expect(el).toBeTruthy();
  });
});
