import { Component } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { BarComponent } from './bar.component';
import { LoadingComponent } from './loading.component';
import { PeekComponent } from './peek.component';

@Component({ imports: [PeekComponent], template: `<hydra-peek label="Détail" (opened)="asked = asked + 1">Payé 5</hydra-peek>` })
class WithPeek { asked = 0; }

/** T138 step 2: the detail card, the bar and the shape of what is coming. */
describe('Detail, bar, loading (T138)', () => {
  const pause = (ms: number) => new Promise(r => setTimeout(r, ms));

  it('the detail opens with a press, Échap closes only it, and its content is asked for when it opens', async () => {
    const f = TestBed.createComponent(WithPeek);
    f.detectChanges();
    const el = f.nativeElement as HTMLElement, word = el.querySelector('button')!, card = el.querySelector('[popover]')!;
    const outside = jasmine.createSpy('outside');
    el.addEventListener('keydown', outside);
    expect(f.componentInstance.asked).toBe(0);
    word.click();
    await pause(50); f.detectChanges();
    expect(card.matches(':popover-open')).toBeTrue();
    expect(f.componentInstance.asked).toBe(1);
    expect(word.getAttribute('aria-expanded')).toBe('true');
    const { left, right, top } = card.getBoundingClientRect();
    expect(left >= 0 && right <= innerWidth && top >= 0).withContext('inside the screen').toBeTrue();
    word.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true, cancelable: true }));
    await pause(50); f.detectChanges();
    expect(card.matches(':popover-open')).toBeFalse();
    expect(outside).not.toHaveBeenCalled();
  });

  it('the bar says every part in words; nothing, or less than nothing, has no width', () => {
    const f = TestBed.createComponent(BarComponent);
    f.componentRef.setInput('label', 'Facture');
    f.componentRef.setInput('parts', [{ label: 'Payé', value: 0, tone: 'done' }, { label: 'En validation', value: -2, tone: 'doing' }, { label: 'Reste', value: 8, tone: 'left' }]);
    f.detectChanges();
    const el = f.nativeElement as HTMLElement;
    expect(el.querySelectorAll('.track span').length).toBe(1);
    expect(Array.from(el.querySelectorAll('dt')).map(d => d.textContent)).toEqual(['Payé', 'En validation', 'Reste']);
  });

  it('the shape says « Chargement… » once', () => {
    const f = TestBed.createComponent(LoadingComponent);
    f.componentRef.setInput('lines', 2);
    f.detectChanges();
    expect(f.nativeElement.querySelectorAll('.row').length).toBe(2);
    expect(f.nativeElement.querySelector('[role=status]').textContent).toBe('Chargement…');
  });
});
