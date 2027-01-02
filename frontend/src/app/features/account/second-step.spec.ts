import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { MessageService } from 'primeng/api';
import { squares } from '@app/shared/ui/qr.component';
import { SecondStepComponent } from './second-step.component';

describe('SecondStepComponent (T121)', () => {
  function open(state: object) {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting(), MessageService] });
    const f = TestBed.createComponent(SecondStepComponent), http = TestBed.inject(HttpTestingController), root = f.nativeElement as HTMLElement;
    http.expectOne('/api/me/second-step').flush(state);
    f.detectChanges();
    const button = (label: string) => Array.from(root.querySelectorAll('button')).find(b => b.textContent!.includes(label))!;
    const press = (label: string) => { button(label).click(); f.detectChanges(); };
    const type = (v: string) => { const i = root.querySelector<HTMLInputElement>('input:not([type=checkbox])')!; i.value = v; i.dispatchEvent(new Event('input')); f.detectChanges(); };
    const submit = () => { root.querySelector('form')!.dispatchEvent(new Event('submit')); f.detectChanges(); };
    return { f, http, root, button, press, type, submit };
  }

  it('draws the dark squares only', () => expect(squares(['01', '10'])).toBe('M1 0h1v1h-1zM0 1h1v1h-1z'));

  it('password, image, code, then the paper must be noted before the end', () => {
    const { f, http, root, button, press, type, submit } = open({ on: false, since: null, codesLeft: 0, required: true, deviceDays: 30 });
    let done = false;
    f.componentInstance.done.subscribe(() => (done = true));
    press('Activer');
    type('secret');
    submit();
    http.expectOne('/api/me/second-step/start').flush({ secret: 'ABCDEFGH', address: 'otpauth://totp/x', rows: ['01', '10'] });
    f.detectChanges();
    expect(root.querySelector('hydra-qr path')!.getAttribute('d')).toContain('M1 0');
    expect(root.textContent).toContain('ABCD EFGH');
    type('123456');
    submit();
    http.expectOne('/api/me/second-step/confirm').flush({ codes: ['AAAAA-BBBBB'] });
    f.detectChanges();
    expect(root.textContent).toContain('AAAAA-BBBBB');
    expect(button('Terminer').disabled).toBeTrue();
    root.querySelector<HTMLInputElement>('[type=checkbox]')!.click();
    f.detectChanges();
    press('Terminer');
    expect(done).toBeTrue();
    expect(root.textContent).not.toContain('AAAAA-BBBBB');
  });

  it('warns when no paper code is left', () => {
    const { root } = open({ on: true, since: '2026-12-24T08:00:00Z', codesLeft: 0, required: false, deviceDays: 30 });
    expect(root.querySelector('.warn')!.textContent).toContain('aucun code de secours');
  });

  it('says what the stop does, in words, never a piece of the program (T440)', () => {
    const { root, press } = open({ on: true, since: '2026-12-24T08:00:00Z', codesLeft: 5, required: true, deviceDays: 30 });
    press('Changer de téléphone ou arrêter');
    expect(root.textContent).not.toContain('{{');
    expect(root.textContent).toContain("après l'arrêt");
  });
});
