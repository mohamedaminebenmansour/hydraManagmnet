import { TestBed } from '@angular/core/testing';
import { FilterBarComponent, FilterDef } from './filter-bar.component';
import { emptyQuery } from './list-query';

describe('FilterBarComponent', () => {
  const status: FilterDef = { key: 'status', label: 'Statut', icon: 'pi-tag', kind: 'multi',
    options: [{ value: 'DRAFT', label: 'Brouillon' }, { value: 'CLOSED', label: 'Clôturé' }] };

  function bar(chosen: string[]) {
    const fixture = TestBed.createComponent(FilterBarComponent);
    const set = (k: string, v: unknown) => fixture.componentRef.setInput(k, v);
    set('listKey', 'test');
    set('query', { ...emptyQuery('-date'), f: chosen.length ? { status: chosen } : {} });
    set('filters', [status]);
    set('counts', { status: { DRAFT: 2 } });
    set('total', 2);
    return fixture;
  }

  it('gives the same lists at every refresh (a new one each time froze the page, T11)', () => {
    for (const chosen of [[], ['DRAFT']]) {
      const c = bar(chosen).componentInstance;
      expect(c.values('status')).toEqual(chosen);
      expect(c.values('status')).toBe(c.values('status'));
      expect(c.optionsWithCount(status)).toBe(c.optionsWithCount(status));
    }
  });

  it('counts each choice and shows it', async () => {
    const fixture = bar(['DRAFT']);
    fixture.detectChanges();
    await fixture.whenStable();
    expect(fixture.componentInstance.optionsWithCount(status).map(o => o.label)).toEqual(['Brouillon (2)', 'Clôturé (0)']);
    expect((fixture.nativeElement as HTMLElement).textContent).toContain('Brouillon');
  });
});
