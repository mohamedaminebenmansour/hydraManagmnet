import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { PayChoiceState, PayMode, PaySettings, firstMode, missingLabel, settingsProblem, toChoice } from '@app/core/models/voucher.model';
import { MessageService } from 'primeng/api';
import { provideRouter } from '@angular/router';
import { PaymentModeFieldsComponent } from './payment-mode-fields.component';
import { PaymentSettingsComponent } from './payment-settings.component';

const mode = (x: Partial<PayMode>): PayMode => ({ id: 'm1', kind: 'ESPECE', label: 'Espèces', proof: 'SIGNED', active: true, fields: [], ...x });
const cheque = mode({ id: 'm2', kind: 'CHEQUE', label: 'Chèque', fields: [
  { key: 'ref', label: 'N° du chèque', type: 'TEXT', required: true, options: [] }] });
const settings = (x: Partial<PaySettings> = {}): PaySettings => ({
  title: 'BON', footer: null, paper: 'A5', hidden: [], fields: [], modes: [mode({}), cheque], version: 0, ...x });

describe('« Bon pour paiement » (V1.9)', () => {
  beforeEach(() => localStorage.clear());

  it('proposes the last mode, then the wanted family, never a hidden mode', () => {
    expect(firstMode(settings(), 'm2', 'ESPECE')?.id).toBe('m2');
    expect(firstMode(settings(), null, 'CHEQUE')?.id).toBe('m2');
    expect(firstMode(settings({ modes: [mode({ active: false }), cheque] }), 'm1', 'ESPECE')?.id).toBe('m2');
  });

  it('says which field is missing and keeps the reference apart', () => {
    expect(toChoice(settings(), cheque, {})?.problem).toContain('N° du chèque');
    const ok = toChoice(settings(), cheque, { ref: ' 123 ' });
    expect(ok?.problem).toBeNull();
    expect(ok?.reference).toBe('123');
    expect(ok?.choice).toEqual({ modeId: 'm2', details: { ref: '123' } });
  });

  it('asks the fields of every bon too', () => {
    const s = settings({ fields: [{ key: 'c-code', label: 'Code', type: 'TEXT', required: true, options: [] }] });
    expect(toChoice(s, mode({}), {})?.problem).toContain('Code');
  });

  it('refuses settings that cannot work', () => {
    expect(settingsProblem(settings())).toBeNull();
    expect(settingsProblem(settings({ modes: [mode({ active: false })] }))).toContain('au moins un');
    expect(settingsProblem(settings({ modes: [mode({}), mode({ id: 'm3', label: ' espèces ' })] }))).toContain('même nom');
    expect(settingsProblem(settings({ fields: [{ key: null, label: 'Liste', type: 'CHOICE', required: false, options: [] }] }))).toContain('choix');
  });

  it('names what a bon misses', () => {
    expect(missingLabel(['SIGNED', 'INVOICE'])).toBe('Bon signé, Facture');
  });

  it('keeps the last mode of an invoice apart from the one of the form', () => {
    TestBed.configureTestingModule({ imports: [PaymentModeFieldsComponent], providers: [provideHttpClient(), provideHttpClientTesting()] });
    const open = (preferred: string | null) => {
      const f = TestBed.createComponent(PaymentModeFieldsComponent);
      f.componentRef.setInput('preferred', preferred);
      f.detectChanges();
      TestBed.inject(HttpTestingController).expectOne('/api/cash/payment-settings').flush(settings());
      return f.componentInstance;
    };
    open(null).pick('m1');
    expect(open('CHEQUE').mode()?.id).toBe('m2');
    expect(open(null).mode()?.id).toBe('m1');
  });

  it('settings: saving is offered only after a real change', async () => {
    TestBed.configureTestingModule({ imports: [PaymentSettingsComponent],
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([]), MessageService] });
    const f = TestBed.createComponent(PaymentSettingsComponent);
    f.detectChanges();
    TestBed.inject(HttpTestingController).expectOne('/api/cash/payment-settings').flush(settings());
    f.detectChanges();
    await f.whenStable();
    expect(f.nativeElement.textContent).not.toContain('{{');          // T440: words, never a piece of the program
    expect(f.componentInstance.dirty()).toBeFalse();
    f.componentInstance.set({ footer: '' });
    expect(f.componentInstance.dirty()).toBeFalse();
    f.componentInstance.set({ title: 'ORDRE DE PAIEMENT' });
    expect(f.componentInstance.dirty()).toBeTrue();
  });

  it('shows the fields of the chosen mode and forgets them for another payment', () => {
    TestBed.configureTestingModule({ imports: [PaymentModeFieldsComponent], providers: [provideHttpClient(), provideHttpClientTesting()] });
    const f = TestBed.createComponent(PaymentModeFieldsComponent);
    let last: PayChoiceState | null = null;
    f.componentInstance.changed.subscribe(c => last = c);
    f.componentRef.setInput('preferred', 'CHEQUE');
    f.componentRef.setInput('resetKey', 'invoice-1');
    f.detectChanges();
    TestBed.inject(HttpTestingController).expectOne('/api/cash/payment-settings').flush(settings());
    f.detectChanges();
    expect(f.nativeElement.textContent).toContain('N° du chèque');
    f.componentInstance.type('ref', '77');
    f.detectChanges();
    expect(last!.reference).toBe('77');
    f.componentRef.setInput('resetKey', 'invoice-2');
    f.detectChanges();
    f.detectChanges();
    expect(last!.reference).toBe('');
  });
});
