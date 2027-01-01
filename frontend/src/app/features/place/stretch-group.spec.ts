import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { MessageService } from 'primeng/api';
import { StretchGroupComponent } from './stretch-group.component';
import { SimpleStretch } from './stretch.api';

const item = (n: number): SimpleStretch => ({ entryId: 'e' + n, line: 'Conduite A', step: 'Pose', where: `de P${n} à P${n + 1}`, metres: 10 * n, at: '2026-03-09T08:00:00Z', who: 'Chef A', photos: ['/p' + n], team: 'OURS', teamName: null,
  parts: [{ articleId: 'a1', label: '4.1 — Conduite DE 160', unit: 'ml', measure: 'PIPE', said: 10 * n, planned: 10 * n, quantity: 10 * n }] });

describe('Accepter plusieurs morceaux simples (T436)', () => {
  let show: (img: Element) => void;
  const real = window.IntersectionObserver;
  beforeEach(() => {
    window.IntersectionObserver = class { constructor(say: (all: { target: Element; isIntersecting: boolean }[]) => void) { show = t => say([{ target: t, isIntersecting: true }]); } observe(): void { } unobserve(): void { } disconnect(): void { } } as unknown as typeof IntersectionObserver;
    jasmine.clock().install();
  });
  afterEach(() => { window.IntersectionObserver = real; jasmine.clock().uninstall(); });

  const start = () => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([]), MessageService] });
    const f = TestBed.createComponent(StretchGroupComponent), el = f.nativeElement as HTMLElement;
    f.componentRef.setInput('items', [item(1), item(2)]); f.detectChanges();
    const button = () => Array.from(el.querySelectorAll('button')).find(b => b.textContent!.includes('Accepter'))!;
    const see = (n: number) => { show(el.querySelectorAll('img')[n]); jasmine.clock().tick(700); f.detectChanges(); };
    return { f, el, http: TestBed.inject(HttpTestingController), button, see };
  };

  it('waits until each photo was on the screen, then sends the figures that were shown', () => {
    const { el, http, button, see } = start();
    see(0);
    expect(el.textContent).toContain('Regardez encore une photo.');
    button().click();
    http.expectNone('/api/places/stretches/group');
    see(1);
    button().click();
    expect(http.expectOne('/api/places/stretches/group').request.body.seen).toEqual([1, 2].map(n => ({ entryId: 'e' + n, team: 'OURS', lines: [{ articleId: 'a1', measure: 'PIPE', quantity: 10 * n }] })));
  });

  it('one left out does not go, and its photo is not asked for', () => {
    const { f, el, http, button, see } = start();
    see(0);
    el.querySelectorAll<HTMLInputElement>('input[type=checkbox]')[1].click(); f.detectChanges();
    expect(button().textContent).toContain('Accepter ce morceau');
    button().click();
    expect(http.expectOne('/api/places/stretches/group').request.body.seen.map((s: { entryId: string }) => s.entryId)).toEqual(['e1']);
  });

  it('a photo that does not open leaves its stretch apart', () => {
    const { f, el, button } = start();
    el.querySelectorAll('img')[1].dispatchEvent(new Event('error')); f.detectChanges();
    expect(button().textContent).toContain('Accepter ce morceau');
  });
});
