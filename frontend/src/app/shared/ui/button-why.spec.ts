import { TestBed } from '@angular/core/testing';
import { ButtonComponent } from './button.component';

describe('A grey button says why (T356)', () => {
  it('in words under it, read aloud with it; never while it works or sends', () => {
    const f = TestBed.createComponent(ButtonComponent), el = f.nativeElement as HTMLElement;
    const set = (inputs: Record<string, unknown>) => { for (const [k, v] of Object.entries(inputs)) f.componentRef.setInput(k, v); f.detectChanges(); };
    set({ label: 'Envoyer', why: 'Ajoutez la photo du bon.', disabled: true });
    const words = el.querySelector('small')!;
    expect(words.textContent).toBe('Ajoutez la photo du bon.');
    expect(el.querySelector('button')!.getAttribute('aria-describedby')).toBe(words.id);
    set({ busy: true });
    expect(el.querySelector('small')).toBeNull();
    set({ busy: false, disabled: false });
    expect(el.querySelector('small')).toBeNull();
    expect(el.querySelector('button')!.hasAttribute('aria-describedby')).toBeFalse();
  });
});
