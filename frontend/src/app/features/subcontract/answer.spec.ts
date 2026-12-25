import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { MessageService } from 'primeng/api';
import { StatementAnswer } from './answer.api';
import { StatementAnswerComponent, answerSentence } from './statement-answer.component';

const answer = (over: Partial<StatementAnswer> = {}): StatementAnswer => ({
  state: 'NONE', due: 800, yes: null, disputes: [], canWrite: true, canDecide: true, choices: [{ kind: 'CHARGE', refId: 'c1', code: 'D1', text: 'Fourni par nous : Ciment', amount: 200 }], ...over,
});
const dispute = { id: 'x', kind: 'CHARGE' as const, text: 'Fourni par nous : Ciment', amount: 200, reason: '15 sacs, pas 20', documentId: null, status: 'OPEN' as const, answer: null, by: 'Chef Projet A', at: '2026-12-25T09:00:00Z',
  decidedBy: null, decidedAt: null };

describe('T169 his answer to the statement', () => {
  function start(a: StatementAnswer) {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting(), MessageService] });
    const f = TestBed.createComponent(StatementAnswerComponent), http = TestBed.inject(HttpTestingController);
    f.componentRef.setInput('contract', 'k');
    f.detectChanges();
    http.expectOne('/api/subcontracts/k/answer').flush(a);
    f.detectChanges();
    return { f, http, c: f.componentInstance as unknown as { start(x: string): void; save(): void; problem(): string; pick(id: string): void; words: { set(v: string): void } }, text: () => f.nativeElement.textContent as string };
  }

  it('says where he stands in one sentence', () => {
    expect(answerSentence(answer())).toContain('pas encore répondu');
    expect(answerSentence(answer({ state: 'CHANGED', yes: { on: '2026-12-20', due: 700, documentId: 'd', by: 'A' } }))).toContain('Le compte a changé depuis');
    expect(answerSentence(answer({ state: 'CONTESTED', disputes: [dispute] }))).toContain('Il conteste une ligne');
  });

  it('asks the signed page for a yes, and a line and his words for a no', () => {
    const { c, http } = start(answer());
    c.start('yes');
    c.save();
    expect(c.problem()).toContain('photo du relevé signé');
    c.start('no');
    c.save();
    expect(c.problem()).toContain('Choisissez la ligne');
    c.pick('CHARGE:c1');
    c.save();
    expect(c.problem()).toContain('ce qu\'il dit');
    c.words.set('15 sacs, pas 20');
    c.save();
    http.expectOne('/api/subcontracts/k/answer/no').flush(null);
  });

  it('shows « Décider » only to who may, and says that the line is not deducted meanwhile', () => {
    const seen = start(answer({ state: 'CONTESTED', disputes: [dispute], canDecide: false, canWrite: false }));
    expect(seen.text()).toContain('Pas déduite tant que personne n\'a décidé');
    expect(seen.text()).not.toContain('Décider');
    expect(seen.text()).not.toContain('Il est d\'accord');
  });
});
