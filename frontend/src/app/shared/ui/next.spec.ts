import { TestBed } from '@angular/core/testing';
import { NextComponent, NextFirstComponent, NextLine } from './next.component';

const LINES: NextLine[] = [
  { level: 'INFO', icon: 'approve', text: 'À approuver par : Service' },
  { level: 'WARN', icon: 'document', text: 'Sans facture.', loss: 1 },
  { level: 'WARN', icon: 'money', text: 'Espèces : au-dessus de la limite.', loss: 1 },
  { level: 'WARN', icon: 'late', text: 'Même bénéficiaire et même montant.', loss: 3 },
  { level: 'DANGER', icon: 'money', text: 'Avance trop grande.', loss: 2 },
];

describe('« Ce qui va se passer » (T453)', () => {
  const texts = (el: HTMLElement) => Array.from(el.querySelectorAll('li')).map(l => l.textContent!.replace(/\s+/g, ' ').trim());

  it('the warning that loses the most money is first, the others wait behind one button', () => {
    const f = TestBed.createComponent(NextComponent);
    f.componentRef.setInput('lines', LINES);
    f.detectChanges();
    expect(texts(f.nativeElement)).toEqual(['Attention. Même bénéficiaire et même montant.', 'Voir 3 autres points à vérifier', 'À approuver par : Service']);
    f.nativeElement.querySelector('button').click();
    f.detectChanges();
    expect(texts(f.nativeElement).slice(0, 4)).toEqual(['Attention. Même bénéficiaire et même montant.', 'Attention. Avance trop grande.', 'À vérifier. Sans facture.', 'À vérifier. Espèces : au-dessus de la limite.']);
    f.destroy();
  });

  it('what is refused is always shown, before any warning', () => {
    const f = TestBed.createComponent(NextComponent);
    f.componentRef.setInput('lines', [...LINES, { level: 'BLOCK', icon: 'month', text: 'Mois clôturé.' }]);
    f.detectChanges();
    expect(texts(f.nativeElement).slice(0, 2)).toEqual(['Impossible. Mois clôturé.', 'Attention. Même bénéficiaire et même montant.']);
    f.destroy();
  });

  it('on a phone only money is said under the amount, never a paper', () => {
    const f = TestBed.createComponent(NextFirstComponent);
    f.componentRef.setInput('lines', LINES.slice(0, 3));
    f.detectChanges();
    expect(f.nativeElement.textContent.trim()).toBe('');
    f.componentRef.setInput('lines', LINES);
    f.detectChanges();
    expect(f.nativeElement.textContent).toContain('Même bénéficiaire');
    f.destroy();
  });
});
