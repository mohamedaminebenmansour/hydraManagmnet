import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed, discardPeriodicTasks, fakeAsync, tick } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { MessageService } from 'primeng/api';
import { AuthService } from '@app/core/auth.service';
import { Facture } from '@app/core/models/stock.model';
import { InvoiceFormComponent } from './invoice-form.component';
import { SubQuestion, SubSituation, firstAnswer } from './sub-answer.api';
import { SubInvoiceCardComponent } from './sub-invoice-card.component';

const situation = (o: Partial<SubSituation>): SubSituation => ({ id: 'a1', number: 1, periodEnd: '2026-11-30', opening: false, amount: 1190, invoice: null, proposed: true, ...o });
const question = (o: Partial<SubQuestion> = {}): SubQuestion => ({ contractId: 'c1', contract: 'ST-1', answer: null, chosen: [], chosenAmount: null, gap: null, points: [],
  situations: [situation({}), situation({ id: 'a2', number: 2, amount: 500, proposed: false })], ...o });

describe('T155: « Pour quelle situation ? »', () => {
  let http: HttpTestingController;
  beforeEach(() => {
    TestBed.configureTestingModule({ imports: [InvoiceFormComponent, SubInvoiceCardComponent], providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([]), MessageService,
      { provide: AuthService, useValue: { can: () => true, me: () => null } }] });
    http = TestBed.inject(HttpTestingController);
  });
  const text = (f: ComponentFixture<unknown>) => (f.nativeElement.textContent as string).replace(/\s+/g, ' ');
  const row = (f: ComponentFixture<unknown>, words: string) =>
    [...f.nativeElement.querySelectorAll('app-sub-answer label')].find((l: HTMLElement) => l.textContent!.includes(words)).querySelector('input') as HTMLInputElement;
  const press = (f: ComponentFixture<unknown>, words: string) =>
    ([...f.nativeElement.querySelectorAll('button')].find((b: HTMLButtonElement) => b.textContent!.includes(words)) as HTMLButtonElement).click();
  const write = (f: ComponentFixture<unknown>, id: string, value: string) => {
    const el = f.nativeElement.querySelector('#' + id) as HTMLInputElement;
    el.value = value; el.dispatchEvent(new Event('input', { bubbles: true })); f.detectChanges();
  };

  it('proposes the situation of the same amount, « pas encore validée » when there is none, and keeps what was answered', () => {
    expect(firstAnswer(question())).toEqual({ situations: ['a1'], other: false });
    expect(firstAnswer(question({ situations: [] }))).toEqual({ situations: [], other: false });
    expect(firstAnswer(question({ answer: 'OTHER' }))).toEqual({ situations: [], other: true });
    expect(firstAnswer(question({ answer: 'SITUATION', chosen: ['a2'] }))).toEqual({ situations: ['a2'], other: false });
  });

  it('the form asks only for a subcontractor of this chantier, sends the answer, and does not undo what a person chose', fakeAsync(() => {
    const f = TestBed.createComponent(InvoiceFormComponent);
    f.componentRef.setInput('from', { entry: { id: 'e1', projectId: 'p1', projectName: 'PRJ-A', partyName: 'ST-1', paperRef: 'FA-9' }, supplierId: 's1' });
    f.detectChanges();
    http.match(r => r.url === '/api/parties').forEach(r => r.flush([{ id: 's1', name: 'ST-1', type: 'SUBCONTRACTOR', active: true }]));
    f.detectChanges(); tick(400);
    http.match(r => r.url === '/api/subcontracts/invoice-question').at(-1)!.flush(question());
    f.detectChanges();
    expect(row(f, 'Situation n°1').checked).withContext('proposed').toBeTrue();
    row(f, 'Situation n°1').click(); f.detectChanges();
    row(f, 'Situation n°2').click(); f.detectChanges();
    write(f, 'f-ht', '500'); write(f, 'f-tva', '95'); tick(400);
    http.match(r => r.url === '/api/subcontracts/invoice-question').at(-1)!.flush(question());
    f.detectChanges();
    expect(row(f, 'Situation n°2').checked).withContext('the answer of the person stays').toBeTrue();
    expect(row(f, 'Situation n°1').checked).toBeFalse();
    expect(text(f)).toContain('95,000 TND de plus que la situation choisie');
    press(f, 'Créer la facture'); tick(400);
    expect(http.expectOne('/api/field-entries/e1/accept').request.body.paper.invoice.sub).toEqual({ situations: ['a2'], other: false });
    discardPeriodicTasks();
  }));

  const card = (q: SubQuestion) => {
    const f = TestBed.createComponent(SubInvoiceCardComponent);
    f.componentRef.setInput('invoice', { id: 'f1', status: 'DRAFT', amountTtc: 1190 } as Facture);
    f.detectChanges();
    http.expectOne('/api/subcontracts/invoices/f1').flush(q);
    f.detectChanges();
    return f;
  };

  it('an ordinary supplier is asked nothing', () => {
    expect(card(question({ contractId: null, situations: [] })).nativeElement.querySelector('section')).toBeNull();
  });

  it('a situation already invoiced cannot be ticked; the answer is saved, then said in one line', () => {
    const f = card(question({ situations: [situation({ proposed: false, invoice: { id: 'f0', reference: 'FA-1', status: 'VALIDATED', amount: 1190 } }), situation({ id: 'a2', number: 2 })] }));
    expect(row(f, 'déjà sur la facture FA-1').disabled).toBeTrue();
    press(f, 'Enregistrer');
    const sent = http.expectOne('/api/subcontracts/invoices/f1');
    expect(sent.request.body).toEqual({ situations: ['a2'], other: false });
    sent.flush(question({ answer: 'SITUATION', chosen: ['a2'], chosenAmount: 1190, situations: [situation({ id: 'a2', number: 2 })] }));
    f.detectChanges();
    expect(text(f)).toContain('Situation n°2');
    expect(text(f)).toContain('voir le compte ST-1');
  });

  it('a refusal is said on the card, and nothing is lost', () => {
    const f = card(question());
    press(f, 'Enregistrer');
    http.expectOne('/api/subcontracts/invoices/f1').flush({ code: 'SITUATION_INVOICED', message: 'Cette situation a déjà une facture.' }, { status: 409, statusText: 'Conflict' });
    f.detectChanges();
    expect(text(f)).toContain('Cette situation a déjà une facture.');
    expect(row(f, 'Situation n°1').checked).toBeTrue();
  });
});
