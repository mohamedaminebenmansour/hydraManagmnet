import { TestBed } from '@angular/core/testing';
import { AskComponent } from './ask.component';
import { AskService } from './ask.service';

/** T49: one window for every question, and one blue for our pieces and those of PrimeNG. */
describe('A question before an action (T49)', () => {
  function open() {
    const f = TestBed.createComponent(AskComponent);
    const el = f.nativeElement as HTMLElement;
    const show = (yes: string) => { const a = TestBed.inject(AskService).ask({ title: 'Archiver ?', text: 'Il reste dans l\'historique.', yes }); f.detectChanges(); return a; };
    const press = (label: string) => { Array.from(el.querySelectorAll('button')).find(b => b.textContent!.includes(label))!.click(); f.detectChanges(); };
    return { f, el, show, press, dialog: () => el.querySelector('dialog')! };
  }

  it('says yes only when the button of the action is pressed', async () => {
    const { el, show, press, dialog } = open();
    const yes = show('Oui, archiver');
    expect(dialog().open).toBeTrue();
    expect(el.textContent).toContain('Il reste dans l\'historique.');
    press('Oui, archiver');
    expect(await yes).toBeTrue();
    expect(dialog().open).toBeFalse();

    const no = show('Oui, archiver');
    press('Annuler');
    expect(await no).toBeFalse();
  });

  it('Échap, and another question, mean no', async () => {
    const { f, show, dialog } = open();
    const first = show('Oui');
    dialog().dispatchEvent(new Event('cancel', { cancelable: true }));
    f.detectChanges();
    expect(await first).toBeFalse();

    const second = show('Oui');
    const third = show('Retirer');
    expect(await second).toBeFalse();
    expect(dialog().open).toBeTrue();
    TestBed.inject(AskService).reply(false);
    expect(await third).toBeFalse();
  });

  it('the blue is written once: the shades follow it', () => {
    const css = getComputedStyle(document.documentElement);
    const v = (name: string) => css.getPropertyValue(name).trim();
    expect(v('--hy-brand')).toMatch(/^#[0-9a-f]{6}$/i);
    for (const step of ['50', '100', '200', '300', '400', '500', '600', '800', '900', '950']) expect(v('--hy-brand-' + step)).withContext(step).not.toBe('');
  });
});
