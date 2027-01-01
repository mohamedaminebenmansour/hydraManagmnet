import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { MessageService } from 'primeng/api';
import { AskService } from '@app/shared/ui/ask.service';
import { PlacePage } from './place.api';
import { RocksComponent } from './rocks.component';

/** T398: a rock begun and not ended, on the page « Avancement ». */
describe('rocks to finish', () => {
  const mark = (more: object = {}) => ({ id: 'm1', lineId: 'l1', line: 'Conduite 1', state: 'OPEN', pk: 68, where: 'entre P1 et P2, à 68 m de P1', at: '2026-12-28T09:00:00Z', who: 'Ali Exemple', photo: '/x', proof: 'Sans position.', mine: false, ...more });
  const show = (rocks: object[], mayPlan = true) => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting(), MessageService, { provide: AskService, useValue: { ask: () => Promise.resolve(true) } }] });
    const f = TestBed.createComponent(RocksComponent);
    f.componentRef.setInput('page', { rocks, mayPlan } as unknown as PlacePage);
    f.detectChanges();
    return { f, el: f.nativeElement as HTMLElement };
  };

  it('says where, who, and that nothing is counted', () => {
    const { el } = show([mark(), mark({ id: 'm2', state: 'ALONE', where: 'à P3' })]);
    expect(el.textContent).toContain('Commence entre P1 et P2, à 68 m de P1');
    expect(el.textContent).toContain('Finit, sans début à P3');
    expect(el.textContent).toContain('Rien n\'est compté');
  });

  it('is taken back by who checks, in one confirmed touch', async () => {
    const { f, el } = show([mark()]);
    let read = 0;
    f.componentInstance.changed.subscribe(() => read++);
    el.querySelector<HTMLButtonElement>('button')!.click();
    await f.whenStable();
    TestBed.inject(HttpTestingController).expectOne({ method: 'DELETE', url: '/api/places/rocks/m1' }).flush(null);
    expect(read).toBe(1);
  });

  it('shows nothing when no rock is open, and no button to who only reads', () => {
    expect(show([]).el.querySelector('section')).toBeNull();
    TestBed.resetTestingModule();
    expect(show([mark()], false).el.querySelector('button')).toBeNull();
  });
});
