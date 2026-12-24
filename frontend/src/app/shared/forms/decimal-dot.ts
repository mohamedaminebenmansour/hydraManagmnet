/**
 * T120: the number fields of PrimeNG read only the comma as decimal sign and drop a dot in silence: 12.5 became 125. Here a dot typed in one of them is a comma,
 * as in `hydra-money-input`. Called once, by the application.
 */
export function dotIsAComma(document: Document): void {
  document.addEventListener('keypress', e => {
    const field = e.target as HTMLElement | null;
    if (e.key !== '.' || !field?.closest?.('p-inputnumber, p-inputNumber')) return;
    e.preventDefault();
    e.stopImmediatePropagation();
    field.dispatchEvent(new KeyboardEvent('keypress', { key: ',', code: 'Comma', keyCode: 44, charCode: 44, which: 44, bubbles: true, cancelable: true } as KeyboardEventInit));
  }, { capture: true });
}
