import { TestBed } from '@angular/core/testing';
import { MessageService } from 'primeng/api';
import { of, throwError } from 'rxjs';
import { ContractFactsComponent } from './contract-facts.component';
import { Fact, FactKind, FactLine, FactPage, FactRequest, FactRow, FactsApi, requestOf, rowOf } from './facts.api';

/** T177 (contrat-faits.md): what is typed is what is sent, and the page says what waits. */
const fact = (kind: FactKind, more: Partial<Fact> = {}): Fact => ({ id: 'f-' + kind, kind, nothing: false, day: null, number: null, share: null, choice: null, levels: null, page: null, typedBy: 'Bureau Un',
  readBy: null, readAt: null, samePerson: false, amendment: null, ...more });
const line = (kind: FactKind, label: string, now: Fact | null, more: Partial<FactLine> = {}): FactLine => ({ kind, label, money: false, now, said: now ? 'dit' : null, waits: false, coming: null, before: [], ...more });
const page = (more: Partial<FactPage> = {}): FactPage => ({ facts: [line('DAYS', 'Délai', fact('DAYS', { number: 40 })), line('PAY', 'Paiement', fact('PAY', { choice: 'ATTACHMENT', number: 30 }), { money: true, waits: true }), line('NOTICE', 'Préavis', null)],
  signed: true, scan: true, needsOrder: false, orderOn: null, days: null, late: null, added: [], early: [], pay: null, points: [], canWrite: true, canValidate: true, rev: 'r1', ...more });

describe('T177: the answers of a contract', () => {
  const row = (kind: FactKind, more: Partial<FactRow>): FactRow => ({ ...rowOf(line(kind, 'Ligne', null)), answer: 'VALUE', ...more });

  it('reads an answer and sends the same back', () => {
    const late = rowOf(line('LATE', 'Retard', fact('LATE', { choice: 'LEVELS', levels: '10 j : 2 % · 20 j : 4,5 %', page: '6' })));
    expect(requestOf(late)).toEqual({ kind: 'LATE', answer: 'VALUE', day: null, number: null, share: null, choice: ['LEVELS'], levels: [{ from: 10, rate: 2 }, { from: 20, rate: 4.5 }], page: '6' });
    expect(requestOf(row('PAY', { choice: ['CLIENT'], number: '15', share: '80' }))).toEqual(jasmine.objectContaining({ number: 15, share: 80, choice: ['CLIENT'] }) as unknown as FactRequest);
    expect(requestOf(row('PAY', { choice: ['ATTACHMENT'], number: '15', share: '80' }))).toEqual(jasmine.objectContaining({ share: null }) as unknown as FactRequest);
    expect(requestOf(row('NOTICE', { answer: 'NOTHING' }))).toEqual(jasmine.objectContaining({ answer: 'NOTHING', number: null }) as unknown as FactRequest);
  });

  it('says what is missing', () => {
    expect(requestOf(row('DAYS', {}))).toContain('écrivez un nombre');
    expect(requestOf(row('START', { choice: ['DAY'] }))).toContain('indiquez le jour');
    expect(requestOf(row('LATE', { choice: ['LEVELS'], levels: [{ from: '10', rate: '' }] }))).toContain('chaque palier');
    expect(requestOf(row('ACCEPTS', {}))).toContain('choisissez');
  });
});

describe('T177: « Ce que dit le contrat »', () => {
  function open(p: FactPage, more: Partial<Record<keyof FactsApi, unknown>> = {}) {
    const api = { read: jasmine.createSpy().and.returnValue(of(p)), save: jasmine.createSpy().and.returnValue(of(undefined)), seen: jasmine.createSpy().and.returnValue(of(undefined)), correct: jasmine.createSpy().and.returnValue(of(undefined)), late: jasmine.createSpy().and.returnValue(of(undefined)), ...more }, say = { add: jasmine.createSpy() };
    TestBed.configureTestingModule({ providers: [{ provide: FactsApi, useValue: api }, { provide: MessageService, useValue: say }] });
    const f = TestBed.createComponent(ContractFactsComponent);
    f.componentRef.setInput('contract', 'c1');
    f.detectChanges();
    const el = f.nativeElement as HTMLElement, press = (label: string) => { (Array.from(el.querySelectorAll('button')).find(b => b.textContent!.includes(label)) as HTMLButtonElement).click(); f.detectChanges(); };
    return { api, say, el, press, f };
  }

  it('a money answer waits for a second person; one touch reads it', () => {
    const { api, el, press } = open(page());
    expect(el.textContent).toContain('À relire');
    expect(el.textContent).not.toContain('Préavis');
    press('Voir les 1');
    expect(el.textContent).toContain('Pas encore répondu');
    press("C'est bien ça");
    expect(api.seen).toHaveBeenCalledWith('c1', ['f-PAY'], null, 'r1');
  });

  it('no paper, no right: nothing to press', () => {
    expect(open(page({ scan: false })).el.textContent).not.toContain("C'est bien ça");
    TestBed.resetTestingModule();
    const { el } = open(page({ canWrite: false, canValidate: false }));
    expect(el.textContent).not.toMatch(/C'est bien ça|Corriger|Avenant|Compléter/);
  });

  it('asks the reason only when the company wants one', () => {
    const { el, press } = open(page(), { seen: jasmine.createSpy().and.returnValue(throwError(() => ({ status: 409, error: { code: 'CONTROL_REASON_NEEDED', message: 'Écrivez pourquoi.' } }))) });
    expect(el.querySelector('#cf-self')).toBeNull();
    press("C'est bien ça");
    expect(el.querySelector('#cf-self')).not.toBeNull();
  });

  it('sends only the lines that were touched', () => {
    const { api, el, press, f } = open(page({ signed: false }));
    press('Recopier le contrat');
    const n = el.querySelector('#f-NOTICE') as HTMLInputElement;
    n.value = '10';
    n.dispatchEvent(new Event('input'));
    f.detectChanges();
    press('Enregistrer');
    expect(api.save).toHaveBeenCalledWith('c1', [jasmine.objectContaining({ kind: 'NOTICE', number: 10 })], 'r1');
  });

  it('a late amount is proposed, never taken', () => {
    const { api, el, press } = open(page({ late: { amount: 400, words: '20 jours de retard', open: true, proposed: false } }));
    expect(el.textContent).toContain("Rien n'est déduit tant qu'une personne n'a pas décidé");
    press('Proposer cette déduction');
    expect(api.late).toHaveBeenCalledWith('c1');
  });
});
