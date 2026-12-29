import { Component, signal } from '@angular/core';
import { Location } from '@angular/common';
import { TestBed } from '@angular/core/testing';
import { provideLocationMocks } from '@angular/common/testing';
import { Router, provideRouter, withRouterConfig } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { backGuard } from '../forms/typing';
import { PanelComponent } from './panel.component';

@Component({ template: 'Liste' })
class ListStub {}

@Component({
  imports: [PanelComponent],
  template: `<hydra-panel title="Note" [(open)]="open"><textarea id="t"></textarea><input id="q" type="search" /></hydra-panel>`,
})
class PageStub { readonly open = signal(true); }

describe('A form asks before it loses text (T317)', () => {
  let h: RouterTestingHarness;
  const el = () => document.querySelector('app-page, ng-component hydra-panel')!.closest('ng-component') as HTMLElement;
  const type = (id: string, words: string) => { const b = el().querySelector<HTMLInputElement>('#' + id)!; b.value = words; b.dispatchEvent(new Event('input', { bubbles: true })); h.detectChanges(); };
  const press = (label: string) => { Array.from(el().querySelectorAll('button')).find(b => b.textContent!.includes(label))!.click(); h.detectChanges(); };
  const back = async () => { TestBed.inject(Location).back(); await h.fixture.whenStable(); await new Promise(ok => setTimeout(ok)); h.detectChanges(); };

  beforeEach(async () => {
    TestBed.configureTestingModule({ providers: [provideLocationMocks(), provideRouter([{ path: 'liste', component: ListStub }, { path: 'page', component: PageStub, canDeactivate: [backGuard] }], withRouterConfig({ canceledNavigationResolution: 'computed' }))] });
    TestBed.inject(Router).setUpLocationChangeListener();
    h = await RouterTestingHarness.create('/liste');
    await h.navigateByUrl('/page');
    h.detectChanges();
  });

  it('« Fermer » asks when a word was typed, without `dirty`; a search is not a word', () => {
    type('q', 'tube');
    type('t', 'Pluie à midi');
    press('Fermer');
    expect(el().textContent).toContain('Fermer sans enregistrer ?');
    press('Continuer à écrire');
    type('t', '');
    press('Fermer');
    expect(el().querySelector('textarea')).withContext('empty again: closed at once').toBeNull();
  });

  it('« back » of the phone asks and keeps the page; then it goes', async () => {
    type('t', 'Pluie à midi');
    await back();
    expect(el().querySelector('textarea')!.value).toBe('Pluie à midi');
    expect(el().textContent).toContain('Fermer sans enregistrer ?');
    press('Fermer sans enregistrer');
    await back();
    expect(TestBed.inject(Location).path()).toBe('/liste');
  });
});
