import { TestBed } from '@angular/core/testing';
import { NumberInputComponent } from './number-input.component';
import { decimalText, readDecimal } from './number-text';

/** Types like a person, key by key in the real browser, with the page drawn again after each key: setting `value` in one go hides the fault. */
function keys(root: HTMLElement, id: string, text: string, draw: () => void): HTMLInputElement {
  document.body.appendChild(root);
  const box = root.querySelector('#' + id) as HTMLInputElement;
  box.focus();
  for (const k of text) { document.execCommand('insertText', false, k); draw(); }
  return box;
}

describe('The box for a number (T312)', () => {
  it('reads what people type, and refuses what it would have to round', () => {
    for (const t of ['1250,5', '1 250,5', '1\u202f250,5', '1.250,5', '1250.5', '1,250.5']) expect(readDecimal(t)).withContext(t).toBe(1250.5);
    expect([readDecimal(''), readDecimal(',5'), readDecimal('2.'), readDecimal('0,123456', 6)]).toEqual([null, 0.5, 2, 0.123456]);
    for (const t of ['12,3456', 'douze', '-5', '1,2,3', '.']) expect(readDecimal(t)).withContext(t).toBeUndefined();
    expect([readDecimal('-5,5', 3, true), readDecimal('-', 3, true)]).toEqual([-5.5, undefined]);
    expect([decimalText(1250.5), decimalText(3), decimalText(null)]).toEqual(['1\u00a0250,5', '3', '']);
  });

  it('writes the number the French way when the person leaves, says what is wrong, and follows the page', () => {
    const f = TestBed.createComponent(NumberInputComponent);
    f.componentRef.setInput('inputId', 'n');
    f.detectChanges();
    const box = keys(f.nativeElement, 'n', '1250.5', () => f.detectChanges());
    expect(box.value).toBe('1250.5');
    box.dispatchEvent(new Event('blur')); f.detectChanges();
    expect([box.value, f.componentInstance.value()]).toEqual(['1\u00a0250,5', 1250.5]);
    box.value = '12,3456'; box.dispatchEvent(new Event('input')); f.detectChanges();
    expect([box.value, f.componentInstance.value()]).withContext('the text stays, to be corrected').toEqual(['12,3456', null]);
    expect(f.nativeElement.textContent).toContain('3 chiffres au plus après la virgule');
    f.componentRef.setInput('value', 80); f.detectChanges();
    expect(box.value).toBe('80');
    expect(box.getAttribute('aria-invalid')).toBeNull();
    f.nativeElement.remove();
  });
});
