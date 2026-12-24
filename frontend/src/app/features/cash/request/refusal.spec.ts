import { TestBed } from '@angular/core/testing';
import { Refusal, RefusalComponent } from '@app/shared/refusal.component';

/** T141 (docs/modules/field/refus.md): two presses, and the phone says the reason in the language of the person. */
describe('Refuser avec une raison (T141)', () => {
  function open(to: 'entry' | 'money') {
    const f = TestBed.createComponent(RefusalComponent), el: HTMLElement = f.nativeElement, sent: Refusal[] = [];
    f.componentRef.setInput('to', to);
    f.componentInstance.refused.subscribe(r => sent.push(r));
    f.detectChanges();
    const button = (label: string) => Array.from(el.querySelectorAll('button')).find(b => b.textContent!.includes(label));
    const press = (label: string) => { button(label)!.click(); f.detectChanges(); };
    return { f, el, sent, button, press };
  }

  it('proposes the reasons that fit, and sends the one that was pressed', () => {
    const p = open('money');
    expect(p.button('Mauvais article')).toBeUndefined();
    p.press('Confirmer le refus');
    expect(p.sent).withContext('without a reason nothing leaves').toEqual([]);
    p.press('Envoyez d\'abord vos tickets');
    p.press('Confirmer le refus');
    expect(p.sent).toEqual([{ code: 'TICKETS_FIRST', reason: null, voice: null }]);
  });

  it('accepts words alone, and a reason pressed twice is taken back', () => {
    const p = open('entry');
    p.press('Photo illisible');
    p.press('Photo illisible');
    const field = p.el.querySelector('input')!;
    field.value = ' la date manque ';
    field.dispatchEvent(new Event('input'));
    p.f.detectChanges();
    p.press('Confirmer le refus');
    expect(p.sent).toEqual([{ code: null, reason: 'la date manque', voice: null }]);
  });
});
