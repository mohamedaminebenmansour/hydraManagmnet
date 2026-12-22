import { TestBed } from '@angular/core/testing';
import { FilterBarComponent, FilterDef } from './filter-bar.component';
import { GridColumn, GridComponent, cardOf } from './grid.component';
import { ListQuery, emptyQuery } from './list-query';

/** T70: one line of filters, and cards of four lines on a phone. */
describe('One line of filters (T70)', () => {
  const status = (kind: 'multi' | 'select', n = 3): FilterDef => ({ key: 'status', label: 'État', icon: 'pi-tag', kind,
    options: Array.from({ length: n }, (_, i) => ({ value: 'S' + i, label: 'État ' + i })) });
  const site: FilterDef = { key: 'projectId', label: 'Chantier', icon: 'pi-briefcase', kind: 'select', options: [{ value: 'p1', label: 'PRJ-A' }, { value: 'p2', label: 'PRJ-B' }] };

  function bar(filters: FilterDef[], f: Record<string, string[]> = {}, counts = {}) {
    localStorage.removeItem('hydra.views.t70');
    const fx = TestBed.createComponent(FilterBarComponent);
    const set = (k: string, v: unknown) => fx.componentRef.setInput(k, v);
    set('listKey', 't70'); set('query', { ...emptyQuery(), f, page: 3 }); set('filters', filters); set('counts', counts); set('total', 12);
    const sent: ListQuery[] = [];
    fx.componentInstance.queryChange.subscribe(q => { sent.push(q); fx.componentRef.setInput('query', q); fx.detectChanges(); });
    fx.detectChanges();
    const el = fx.nativeElement as HTMLElement;
    const states = () => Array.from(el.querySelectorAll<HTMLButtonElement>('.states button'));
    const more = () => el.querySelector<HTMLButtonElement>('.more')!;
    return { fx, el, sent, states, more, names: () => states().map(b => b.textContent!.replace(/\s+/g, ' ').trim()) };
  }

  it('the states are buttons; one choice for « select », several for « multi », the same again removes it', () => {
    const one = bar([status('select'), site]);
    expect(one.names()).toEqual(['Tout', 'État 0', 'État 1', 'État 2']);
    one.states()[1].click(); one.states()[2].click();
    expect(one.sent.map(q => [q.f['status'], q.page])).toEqual([[['S0'], 0], [['S1'], 0]]);
    one.states()[2].click();
    expect(one.states()[0].getAttribute('aria-pressed')).toBe('true');
    const many = bar([status('multi')]);
    many.states()[1].click(); many.states()[2].click();
    expect(many.sent.at(-1)!.f['status']).toEqual(['S0', 'S1']);
    many.states()[0].click();
    expect(many.sent.at(-1)!.f['status'] ?? []).toEqual([]);
  });

  it('with counts, a state without a line is not shown, unless it is chosen', () => {
    expect(bar([status('select')], {}, { status: { S1: 4 } }).names()).toEqual(['Tout', 'État 1 4']);
    expect(bar([status('select')], { status: ['S2'] }, { status: { S1: 4 } }).names()).toEqual(['Tout', 'État 1 4', 'État 2 0']);
  });

  it('too many states go with the others under « Filtres », which counts what is chosen there', () => {
    const b = bar([status('select', 9), site], { projectId: ['p1'] });
    expect(b.states()).toEqual([]);
    expect(b.more().textContent!.replace(/\s+/g, ' ').trim()).toBe('Filtres 1');
    expect(b.el.querySelector('dialog')).withContext('made only when asked').toBeNull();
    b.more().click(); b.fx.detectChanges();
    const lists = Array.from(b.el.querySelectorAll('select'));
    expect(lists.map(s => s.value)).toEqual(['', 'p1']);
    lists[1].value = 'p2'; lists[1].dispatchEvent(new Event('change'));
    expect(b.sent.at(-1)!.f['projectId']).toEqual(['p2']);
    const see = Array.from(b.el.querySelectorAll('dialog footer button')).at(-1) as HTMLButtonElement;
    expect(see.textContent).toContain('Voir 12 lignes');
    see.click(); b.fx.detectChanges();
    expect(b.el.querySelector('dialog')!.open).toBeFalse();
  });

  it('each active filter is a label with its own cross', () => {
    const b = bar([status('select'), site], { status: ['S1'], projectId: ['p2'] });
    const cross = Array.from(b.el.querySelectorAll<HTMLButtonElement>('.chip button'));
    expect(cross.map(c => c.getAttribute('aria-label'))).toEqual(['Retirer le filtre État : État 1', 'Retirer le filtre Chantier : PRJ-B']);
    cross[1].click();
    expect(b.sent.at(-1)!.f['projectId'] ?? []).toEqual([]);
    expect(b.sent.at(-1)!.f['status']).toEqual(['S1']);
  });
});

describe('Cards on a phone (T70)', () => {
  const payables: GridColumn[] = [{ key: 'dueDate', label: 'Échéance', kind: 'date' }, { key: 'dueBand', label: 'Délai', kind: 'status' }, { key: 'supplierName', label: 'Fournisseur' },
    { key: 'reference', label: 'N° facture', kind: 'mono' }, { key: 'projectName', label: 'Chantier' }, { key: 'netToPay', label: 'Net', kind: 'money' }, { key: 'leftToPay', label: 'Reste', kind: 'money' }];

  it('name and amount, state and date, site; the amount is the last one, unless the list says another', () => {
    expect(cardOf(payables)).toEqual({ dueBand: 'state', leftToPay: 'amount', dueDate: 'date', supplierName: 'title', projectName: 'place' });
    expect(cardOf(payables.map(c => (c.key === 'netToPay' ? { ...c, card: 'amount' as const } : c)))['netToPay']).toBe('amount');
    expect(Object.keys(cardOf([{ key: 'number', label: 'N°', kind: 'mono' }]))).toEqual(['number']);
  });

  it('« Tout voir » opens the rest of the card without opening the row; new rows close it', () => {
    const f = TestBed.createComponent(GridComponent);
    let opened = 0;
    f.componentInstance.rowClick.subscribe(() => opened++);
    f.componentRef.setInput('columns', payables);
    f.componentRef.setInput('rows', [{ supplierName: 'ST-1' }]);
    f.detectChanges();
    const see = () => f.nativeElement.querySelector('.see button') as HTMLButtonElement;
    see().click(); f.detectChanges();
    expect(see().getAttribute('aria-expanded')).toBe('true');
    expect(opened).toBe(0);
    f.componentRef.setInput('rows', [{ supplierName: 'ST-2' }]); f.detectChanges();
    expect(see().getAttribute('aria-expanded')).toBe('false');
    f.componentRef.setInput('columns', payables.slice(0, 3)); f.detectChanges();
    expect(see()).withContext('nothing more to see').toBeNull();
  });
});
