import { Component, DOCUMENT, inject } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { FormsModule } from '@angular/forms';
import { InputNumberModule } from 'primeng/inputnumber';
import { dotIsAComma } from './decimal-dot';

@Component({ imports: [FormsModule, InputNumberModule], template: '<p-inputnumber locale="fr-FR" [(ngModel)]="value" [maxFractionDigits]="3" />' })
class FieldComponent {
  value: number | null = null;
  constructor() { dotIsAComma(inject(DOCUMENT)); }
}

/** T120: 12.5 typed for 12,5 must never become 125. */
describe('A dot in a number field', () => {
  const type = (text: string) => {
    const f = TestBed.createComponent(FieldComponent);
    document.body.appendChild(f.nativeElement);
    f.detectChanges();
    const input = f.nativeElement.querySelector('input') as HTMLInputElement;
    input.focus();
    for (const key of text) {
      const code = key.charCodeAt(0);
      input.dispatchEvent(new KeyboardEvent('keypress', { key, keyCode: code, charCode: code, bubbles: true, cancelable: true } as KeyboardEventInit));
    }
    f.detectChanges();
    const out = [f.componentInstance.value, input.value.replace(/\s/g, ' ')];
    f.nativeElement.remove();
    return out;
  };

  it('is a comma, and thousands are written the French way', () => {
    expect(type('12.5')).toEqual([12.5, '12,5']);
    expect(type('12,5')).toEqual([12.5, '12,5']);
    expect(type('30000')).toEqual([30000, '30 000']);
  });
});
