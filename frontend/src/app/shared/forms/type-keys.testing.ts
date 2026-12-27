/** Types in a box like a person, key by key. A box that handles the key itself (PrimeNG) stops it; else the browser writes it. For tests only. */
export function typeKeys(box: HTMLInputElement, text: string, draw: () => void): void {
  box.focus();
  box.select();
  for (const key of text) {
    const code = key.charCodeAt(0);
    const goesOn = box.dispatchEvent(new KeyboardEvent('keypress', { key, keyCode: code, charCode: code, which: code, bubbles: true, cancelable: true } as KeyboardEventInit));
    if (goesOn) document.execCommand('insertText', false, key);
    draw();
  }
  box.dispatchEvent(new Event('blur'));
  draw();
}
