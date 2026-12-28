import { TestBed } from '@angular/core/testing';
import { LoadingComponent } from './loading.component';

describe('One way to wait (T357)', () => {
  it('three shapes, always a word for who listens', () => {
    const f = TestBed.createComponent(LoadingComponent), el = f.nativeElement as HTMLElement;
    const as = (shape: string) => { f.componentRef.setInput('shape', shape); f.detectChanges(); expect(el.querySelector('[role=status]')!.textContent).toBe('Chargement…'); };
    as('list');
    expect([el.querySelectorAll('.row').length, el.querySelectorAll('.top, .turn').length]).toEqual([4, 0]);
    as('page');
    expect(el.querySelector('.top')).not.toBeNull();
    as('small');
    expect([el.querySelectorAll('.row').length, el.querySelectorAll('.turn').length]).toEqual([0, 1]);
    document.body.append(el);
    expect(getComputedStyle(el).animationDelay).withContext('nothing under one second').toBe('1s');
    el.remove();
  });
});
