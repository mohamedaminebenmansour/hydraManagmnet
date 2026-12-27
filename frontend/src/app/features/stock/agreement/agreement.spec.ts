import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { MessageService } from 'primeng/api';
import { Agreement } from './agreement.api';
import { AgreementPanelComponent } from './agreement-panel.component';

const ROW: Agreement = { id: 'a1', projectId: 'p1', project: 'PRJ-A', itemId: 'i1', item: 'Vanne DN100', brand: 'Marque X', reference: null, sentOn: '2026-12-01', state: 'WAITING', answeredOn: null, note: null,
  days: 12, canWrite: true, version: 3 };

/** T237: the answer of the client in one press; who only reads has no button. */
describe('Agréments', () => {
  const open = (r: Agreement) => {
    TestBed.configureTestingModule({ imports: [AgreementPanelComponent], providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([]), MessageService] });
    const f = TestBed.createComponent(AgreementPanelComponent);
    f.componentInstance.show(r);
    f.detectChanges();
    return { f, http: TestBed.inject(HttpTestingController), button: (t: string) => Array.from(document.querySelectorAll('button')).find(b => b.textContent?.includes(t)) };
  };

  it('keeps the answer and proposes the day', () => {
    const { f, http, button } = open(ROW);
    button('Accepté')!.click();
    f.detectChanges();
    button('Enregistrer')!.click();
    const r = http.expectOne('/api/material-approvals/a1');
    expect(r.request.body.answer).toBe('ACCEPTED');
    expect(r.request.body.answeredOn).toMatch(/^\d{4}-\d\d-\d\d$/);
    expect(r.request.body.version).toBe(3);
  });

  it('shows no button to who only reads', () => {
    const { button } = open({ ...ROW, canWrite: false });
    expect(button('Enregistrer')).toBeUndefined();
    expect(button('Retirer')).toBeUndefined();
  });
});
