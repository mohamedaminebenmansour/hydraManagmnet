import { TestBed } from '@angular/core/testing';
import { GridColumn, GridComponent } from './grid.component';
import { cleared, emptyQuery, isFiltered, outsideParams } from './list-query';

describe('hydra-grid', () => {
  const columns: GridColumn[] = [{ key: 'name', label: 'Tiers' }, { key: 'left', label: 'Reste', kind: 'money' }];
  const rows = [{ name: 'ST-1', left: 0.1 }, { name: 'ST-2', left: 0.2 }, { name: 'ST-3', left: 1250.5 }];

  function grid(inputs: Record<string, unknown>) {
    const f = TestBed.createComponent(GridComponent);
    f.componentRef.setInput('columns', columns);
    f.componentRef.setInput('rows', rows);
    f.componentRef.setInput('total', 3);
    for (const [k, v] of Object.entries(inputs)) f.componentRef.setInput(k, v);
    f.detectChanges();
    return f;
  }
  const text = (f: { nativeElement: HTMLElement }) => (f.nativeElement.querySelector('tfoot')?.textContent ?? '').replace(/\s+/g, ' ');

  it('shows the total of the filtered rows given by the server, like the footer of Excel', () => {
    const f = grid({ totals: { left: 1250.8 } });
    expect(text(f)).toContain('Total des 3 lignes filtrées');
    expect(text(f)).toContain('1 250,800');
  });

  it('sums the chosen rows in millimes, says « Sélection », and forgets them when the rows change', () => {
    const f = grid({ selectable: true });
    const boxes = () => f.nativeElement.querySelectorAll('tbody input[type=checkbox]') as NodeListOf<HTMLInputElement>;
    boxes()[0].click(); boxes()[1].click(); f.detectChanges();
    expect(text(f)).toContain('Sélection : 2 lignes');
    expect(text(f)).toContain('0,300');                     // not 0,30000000000000004
    f.componentRef.setInput('rows', [...rows]); f.detectChanges();
    expect(f.nativeElement.querySelector('tfoot')).toBeNull();
  });

  it('a door opens something about the row without opening the row, and is plain words when there is nothing to open', () => {
    const f = grid({ columns: [...columns, { key: 'proof', label: 'Preuve', kind: 'door' }], rows: [{ name: 'A', left: 1, proof: { label: 'Voir la preuve', open: true, note: 'Il manque : la photo' } },
      { name: 'B', left: 2, proof: { label: 'Pas de papier : avant HYDRA', open: false } }, { name: 'C', left: 3, proof: null }] });
    const seen: string[] = [], rowsSeen: unknown[] = [];
    f.componentInstance.door.subscribe(r => seen.push(String(r['name'])));
    f.componentInstance.rowClick.subscribe(r => rowsSeen.push(r));
    const cells = [...f.nativeElement.querySelectorAll('td.door')] as HTMLElement[];
    expect(cells.map(c => !!c.querySelector('button'))).toEqual([true, false, false]);
    expect(cells[1].textContent).toContain('Pas de papier');
    cells[0].querySelector('button')!.click();
    expect(seen).toEqual(['A']);
    expect(rowsSeen).toEqual([]);
  });

  it('offers « Effacer les filtres » when an empty list comes from a filter', () => {
    const f = grid({ rows: [], filtered: true });
    let asked = false;
    f.componentInstance.clearFilters.subscribe(() => (asked = true));
    const b = [...f.nativeElement.querySelectorAll('button')].find(x => (x as HTMLElement).textContent?.includes('Effacer les filtres')) as HTMLButtonElement;
    b.click();
    expect(asked).toBeTrue();
    const q = { ...emptyQuery('-date'), q: 'ciment', f: { status: ['LATE'] }, page: 3 };
    expect(isFiltered(q)).toBeTrue();
    expect(cleared(q)).toEqual({ ...q, q: '', f: {}, page: 0 });
    expect(isFiltered(emptyQuery())).toBeFalse();
  });

  it('an empty filtered list says how many lines exist without the filters', () => {
    const q = { ...emptyQuery(), f: { status: ['DRAFT'] } };
    expect(outsideParams(q, 0)).toEqual({ page: '0', size: '1' });
    expect(outsideParams(q, 4)).toBeNull();
    expect(outsideParams(emptyQuery(), 0)).toBeNull();
    const f = grid({ rows: [], filtered: true, outside: 3 });
    expect(f.nativeElement.textContent).toContain('3 lignes existent sans ces filtres');
    expect(f.nativeElement.querySelector('button').textContent).toContain('Tout afficher');
    f.componentRef.setInput('outside', 0); f.detectChanges();
    expect(f.nativeElement.textContent).not.toContain('sans ces filtres');
  });
});
