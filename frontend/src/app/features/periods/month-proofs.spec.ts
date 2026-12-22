import { TestBed } from '@angular/core/testing';
import { MonthProofsComponent } from './month-proofs.component';

/** T38 S3 (DC7): the picture says how many gaps were left open, and their total. */
describe('MonthProofsComponent', () => {
  const show = (open: number) => {
    const f = TestBed.createComponent(MonthProofsComponent);
    f.componentRef.setInput('rows', [{ code: 'A', question: 'Question A', lines: 3, open, accepted: 1, gap: open * 1000 }]);
    f.detectChanges();
    return (f.nativeElement as HTMLElement).textContent!.replace(/\s/g, ' ');
  };

  it('says what was open, with its amount', () => {
    expect(show(2)).toContain('2 écarts étaient encore ouverts');
    expect(show(2)).toContain('2 000,000');
  });

  it('says so when nothing was open', () => {
    expect(show(0)).toContain('Aucun écart ouvert');
    expect(show(0)).toContain('chaque écart était accepté avec un motif');
  });
});
