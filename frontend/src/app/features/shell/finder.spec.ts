import { provideZonelessChangeDetection } from '@angular/core';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { AuthService } from '@app/core/auth.service';
import { forgetPages, recentPages, rememberPage, titleOf } from '@app/core/recent-pages';
import { PageFinderComponent } from './page-finder.component';

const wait = (ms: number) => new Promise(done => setTimeout(done, ms));

describe('T242 and T243: one box finds the record, and shows the last pages', () => {
  afterEach(() => forgetPages());

  async function open() {
    TestBed.configureTestingModule({ providers: [provideZonelessChangeDetection(), provideRouter([]), provideHttpClient(), provideHttpClientTesting(), { provide: AuthService, useValue: { me: () => ({ id: 'u1' }) } }] });
    const f = TestBed.createComponent(PageFinderComponent), el = f.nativeElement as HTMLElement, http = TestBed.inject(HttpTestingController);
    f.componentRef.setInput('places', []);
    await f.whenStable();
    el.querySelector<HTMLButtonElement>('.seek')!.click();
    await f.whenStable();
    const type = async (t: string) => { const i = el.querySelector('input')!; i.value = t; i.dispatchEvent(new Event('input')); await f.whenStable(); await wait(280); await f.whenStable(); };
    return { f, el, http, type, rows: () => Array.from(el.querySelectorAll('[role=option]')).map(r => r.textContent!.trim()) };
  }

  it('types a number, finds the payment, and « Entrée » opens it', async () => {
    const { f, el, http, type, rows } = await open();
    const go = spyOn(TestBed.inject(Router), 'navigateByUrl').and.resolveTo(true);
    await type('7');
    http.expectNone(r => r.url === '/api/find');
    await type('7788');
    http.expectOne('/api/find?q=7788').flush([{ kind: 'Opération', label: 'OP-12', detail: 'FRN-1, réf. CHQ-7788', path: '/tresorerie/operations/9' }]);
    await f.whenStable();
    expect(rows()).toEqual(['OP-12Opération, FRN-1, réf. CHQ-7788']);
    el.querySelector('input')!.dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter' }));
    expect(go).toHaveBeenCalledOnceWith('/tresorerie/operations/9');
  });

  it('says plainly when nothing is found, and when the server does not answer', async () => {
    const { f, el, http, type } = await open();
    await type('zzz');
    http.expectOne('/api/find?q=zzz').flush([]);
    await f.whenStable();
    expect(el.textContent).toContain('ou vous n\'y avez pas accès');
    await type('zzzz');
    http.expectOne('/api/find?q=zzzz').flush('', { status: 500, statusText: 'x' });
    await f.whenStable();
    expect(el.textContent).toContain('ne répond pas');
  });

  it('before a word: the last pages of this person on this device, never those of another one', async () => {
    rememberPage('u2', { label: 'Autre', detail: '', path: '/autre' });
    for (let i = 1; i < 9; i++) rememberPage('u1', { label: 'Facture ' + i, detail: 'Factures', path: '/stock/factures/' + i });
    rememberPage('u1', { label: 'Facture 5', detail: 'Factures', path: '/stock/factures/5' });
    const { rows } = await open();
    expect(rows().length).toBe(6);
    expect(rows()[0]).toContain('Facture 5');
    expect(rows().join()).not.toContain('Autre');
    forgetPages();
    expect(recentPages('u1')).toEqual([]);
  });

  it('an address of another site is never opened from what is kept, and the title is read without its Arabic word', () => {
    localStorage.setItem('hydra.vues.u1', JSON.stringify([{ label: 'x', detail: '', path: '//ailleurs' }, { label: 'y', detail: '', path: 'https://ailleurs' }]));
    expect(recentPages('u1')).toEqual([]);
    const box = document.createElement('div');
    box.innerHTML = '<h1>Fiche du jour<hydra-ar>mot</hydra-ar></h1>';
    expect(titleOf(box)).toBe('Fiche du jour');
  });
});
