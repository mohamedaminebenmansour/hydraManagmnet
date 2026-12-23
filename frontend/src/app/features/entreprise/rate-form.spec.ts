import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { MessageService } from 'primeng/api';
import { RateChange, RateTarget, rateOn } from '@app/core/services/tax-rate.service';
import { RateFormComponent } from './rate-form.component';

const target = (o: Partial<RateTarget>): RateTarget => ({ id: 'a', market: true, label: 'M-1', project: 'PRJ-B', now: 19, from: '2027-01-01', after: null, usual: true, ...o });

/** T85 (docs/modules/platform/taux-dates.md): the rate of a day, and the panel that shows what a new rate touches. */
describe('Taux datés', () => {
  it('takes the last change on or before the day, else the rate of the record', () => {
    const c: RateChange[] = [{ kind: 'VAT', rate: 20, from: '2027-01-01' }, { kind: 'VAT', rate: 21, from: '2028-01-01' }, { kind: 'CLIENT_RS', rate: 1, from: '2026-01-01' }];
    expect(rateOn(c, 'VAT', '2026-12-31', 19)).toBe(19);
    expect(rateOn(c, 'VAT', '2027-01-01', 19)).toBe(20);
    expect(rateOn(c, 'VAT', '2028-06-01', 19)).toBe(21);
    expect(rateOn(undefined, 'VAT', '2028-06-01', 19)).toBe(19);
  });

  it('ticks only the usual ones, and sends exactly what is ticked', async () => {
    TestBed.configureTestingModule({ imports: [RateFormComponent], providers: [provideHttpClient(), provideHttpClientTesting(), MessageService] });
    const f = TestBed.createComponent(RateFormComponent), http = TestBed.inject(HttpTestingController);
    // eslint-disable-next-line @typescript-eslint/no-explicit-any
    const c = f.componentInstance as any;
    c.show();
    c.rate.set('20');
    c.from.set('2027-01-01');
    c.reason.set('LF 2027, art. 12');
    c.changed();
    await new Promise(r => setTimeout(r, 350));
    http.expectOne(r => r.url === '/api/tax-rates/targets' && r.params.get('from') === '2027-01-01').flush([target({}), target({ id: 'b', now: 0, usual: false })]);
    expect([...c.chosen()]).toEqual(['a']);
    c.setGeneral(false);
    expect(c.chosen().size).toBe(0);
    c.tick('b');
    c.save();
    const sent = http.expectOne('/api/tax-rates');
    expect(sent.request.body).toEqual({ kind: 'VAT', rate: 20, from: '2027-01-01', general: false, reason: 'LF 2027, art. 12', records: ['b'] });
    sent.flush({ id: 'x' });
    http.verify();
  });

  it('does not save before the list was shown', () => {
    TestBed.configureTestingModule({ imports: [RateFormComponent], providers: [provideHttpClient(), provideHttpClientTesting(), MessageService] });
    // eslint-disable-next-line @typescript-eslint/no-explicit-any
    const c = TestBed.createComponent(RateFormComponent).componentInstance as any;
    c.show();
    c.rate.set('20');
    c.from.set('2027-01-01');
    c.reason.set('LF 2027');
    c.save();
    TestBed.inject(HttpTestingController).expectNone('/api/tax-rates');
    expect(c.busy()).toBe(false);
  });
});
