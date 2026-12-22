import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { MessageService } from 'primeng/api';
import { sourceLink } from '../dashboard/dashboard-words';
import { PaymentSourceComponent } from './payment-source.component';
import { PaymentSource } from './source.api';
import { leftText, sourceLook } from './source-words';

const view = (o: Partial<PaymentSource>): PaymentSource => ({ source: 'NONE', reason: null, reasonBy: null, reasonOn: null, paper: null, canFix: true, ...o });

describe('The source of a payment (T57)', () => {
  let http: HttpTestingController;
  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting(), MessageService] });
    http = TestBed.inject(HttpTestingController);
  });
  afterEach(() => http.verify());

  function open(v: PaymentSource) {
    const f = TestBed.createComponent(PaymentSourceComponent);
    f.componentRef.setInput('movementId', 'm1');
    f.detectChanges();
    http.expectOne('/api/cash/movements/m1/source').flush(v);
    f.detectChanges();
    const el = f.nativeElement as HTMLElement;
    const press = (label: string) => { Array.from(el.querySelectorAll('button')).find(b => b.textContent!.includes(label))!.click(); f.detectChanges(); };
    return { f, el, press };
  }

  it('says the source in one word, and asks nothing when there is one', () => {
    expect(sourceLook('SUBCONTRACT')).toEqual({ label: 'Compte du sous-traitant', tone: 'ok' });
    const { el } = open(view({ source: 'INVOICE', canFix: false }));
    expect(el.textContent).toContain('Facture');
    expect(el.querySelector('button')).toBeNull();
  });

  it('shows nothing when nothing has to be justified', () => {
    expect(open(view({ source: null, canFix: false })).el.textContent!.trim()).toBe('');
  });

  it('keeps a usual reason in one click, and refuses an empty one', () => {
    const { f, el, press } = open(view({}));
    let saved = 0;
    f.componentInstance.saved.subscribe(() => saved++);
    press('Ajouter un document ou une raison');
    press('Enregistrer');
    expect(el.textContent).toContain("dites pourquoi il n'y en a pas");
    press('Frais de banque');
    press('Enregistrer');
    const call = http.expectOne('/api/cash/movements/m1/source/reason');
    expect(call.request.body).toEqual({ reason: 'Frais de banque' });
    call.flush(view({ source: 'REASON', reason: 'Frais de banque', reasonBy: 'MO-A', reasonOn: '2026-12-20' }));
    f.detectChanges();
    expect(saved).toBe(1);
    expect(el.textContent).toContain('« Frais de banque »');
    expect(el.textContent).toContain('le 20/12/2026');
    expect(el.textContent).toContain('Ajouter le document');
  });

  it('says what is left, and opens exactly those payments', () => {
    const s = { percent: 70, before: null, sourced: 7000, explained: 2000, missing: 1000, count: 1 };
    expect(leftText(s)).toBe("1 paiement n'a ni document ni raison");
    expect(leftText({ ...s, count: 0 })).toBe('Le reste a une raison écrite.');
    expect(leftText({ ...s, count: 0, explained: 0 })).toBe('Tout a un document.');
    expect(sourceLink('2026-12-01', '2026-12-20').params).toEqual({ view: 'LINES', period: 'DATES', from: '2026-12-01', to: '2026-12-20', todo: 'source' });
  });
});
