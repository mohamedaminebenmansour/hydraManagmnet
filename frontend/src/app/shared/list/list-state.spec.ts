import { Component } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { ActivatedRoute, Router, convertToParamMap } from '@angular/router';
import { MessageService } from 'primeng/api';
import { BehaviorSubject, Observable, of, throwError } from 'rxjs';
import { ListPage, ListParams, listState } from './list-state';

let answer: (p: ListParams) => Observable<ListPage<string>>;
const asked: ListParams[] = [];

@Component({ template: '' })
class HostComponent {
  readonly list = listState<string>(['state'], p => { asked.push(p); return answer(p); }, { read: () => throwError(() => new Error('no')), name: 'liste' });
}

describe('listState (T222)', () => {
  const address = new BehaviorSubject(convertToParamMap({}));
  const router = { navigate: jasmine.createSpy('navigate').and.resolveTo(true) };
  const messages = { add: jasmine.createSpy('add') };
  const start = () => TestBed.createComponent(HostComponent).componentInstance.list;

  beforeEach(() => {
    asked.length = 0;
    router.navigate.calls.reset();
    address.next(convertToParamMap({}));
    TestBed.configureTestingModule({ providers: [{ provide: ActivatedRoute, useValue: { queryParamMap: address } }, { provide: Router, useValue: router }, { provide: MessageService, useValue: messages }] });
  });

  it('reads the filters of the address, and reads again when the address changes', () => {
    answer = () => of({ items: ['a', 'b'], total: 7 });
    address.next(convertToParamMap({ state: 'ACTIVE', page: '2', other: 'x' }));
    const list = start();
    expect(asked[0]).toEqual({ state: ['ACTIVE'], page: '2', size: '50' });
    expect(list.items()).toEqual(['a', 'b']);
    expect(list.total()).toBe(7);
    address.next(convertToParamMap({ q: 'tube' }));
    expect(asked[1]).toEqual({ q: 'tube', page: '0', size: '50' });
  });

  it('a page goes in the address and keeps the filters; clear removes them', () => {
    answer = () => of({ items: ['a'], total: 1 });
    address.next(convertToParamMap({ state: 'ACTIVE' }));
    const list = start();
    list.toPage(3);
    expect(router.navigate.calls.mostRecent().args[1]?.queryParams).toEqual({ state: 'ACTIVE', page: '3' });
    list.clear();
    expect(router.navigate.calls.mostRecent().args[1]?.queryParams).toEqual({});
  });

  it('an empty filtered list says how many lines exist without the filters', () => {
    answer = p => of(p['state'] ? { items: [], total: 0 } : { items: ['a'], total: 12 });
    address.next(convertToParamMap({ state: 'INACTIVE' }));
    expect(start().outside()).toBe(12);
  });

  it('a read that fails says it and shows no old line; an Excel that fails says it too', () => {
    answer = () => throwError(() => new Error('down'));
    const list = start();
    expect(list.error()).toBeTrue();
    expect(list.items()).toEqual([]);
    list.excel();
    expect(messages.add).toHaveBeenCalledWith(jasmine.objectContaining({ summary: 'Export impossible' }));
    expect(list.exporting()).toBeFalse();
  });
});
