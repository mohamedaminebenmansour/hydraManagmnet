import { Component, signal } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { ButtonComponent } from './button.component';
import { EmptyComponent } from './empty.component';
import { ErrorComponent } from './error.component';
import { ListRowComponent } from './list-row.component';
import { MoneyComponent, moneyText } from './money.component';
import { PageComponent } from './page.component';
import { PanelComponent } from './panel.component';
import { StatusComponent } from './status.component';
import { TabsComponent } from './tabs.component';

/** FV-08: each shared component, seen as the person sees it. */
@Component({
  imports: [ButtonComponent, EmptyComponent, ErrorComponent, ListRowComponent, MoneyComponent, PageComponent, PanelComponent,
    StatusComponent, TabsComponent],
  template: `
    <hydra-page title="Factures" sub="À payer"><hydra-button action id="b" kind="main" icon="pay" label="Payer" [busy]="busy()" (press)="hit('pay')" /></hydra-page>
    <hydra-button id="link" label="Voir" link="/stock" />
    <hydra-status tone="wait" label="Chez le gérant" />
    <hydra-money id="m" [value]="amount()" />
    <hydra-list-row icon="pay" title="À payer" detail="1 en retard" [count]="0" (press)="hit('row')" />
    <hydra-empty text="Aucune facture." action="Ajouter" (press)="hit('empty')" />
    <hydra-error text="Impossible de charger." (retry)="hit('retry')" />
    <hydra-tabs label="Pages" [tabs]="[{ label: 'Stock', link: '/stock' }]" [more]="[{ label: 'Bons', link: '/bons' }]" />
    <hydra-panel title="Opération" [(open)]="open" [dirty]="dirty()"><input id="in" /></hydra-panel>
  `,
})
class HostComponent {
  busy = signal(false);
  amount = signal<number | null>(1250.5);
  open = signal(false);
  dirty = signal(false);
  hits: string[] = [];
  hit(name: string): void { this.hits.push(name); }
}

describe('Shared components (T18)', () => {
  let f: ComponentFixture<HostComponent>;
  const el = <T extends HTMLElement = HTMLElement>(s: string) => f.nativeElement.querySelector(s) as T;
  const text = (s: string) => el(s).textContent!.replace(/\s+/g, ' ').trim();

  beforeEach(async () => {
    await TestBed.configureTestingModule({ imports: [HostComponent], providers: [provideRouter([])] }).compileComponents();
    f = TestBed.createComponent(HostComponent);
    f.detectChanges();
  });

  it('button: one click acts once; busy blocks the double click', () => {
    el('#b button').click();
    f.componentInstance.busy.set(true);
    f.detectChanges();
    el('#b button').click();
    expect(f.componentInstance.hits).toEqual(['pay']);
    expect(el<HTMLButtonElement>('#b button').disabled).toBeTrue();
  });

  it('button with an address is a real link', () => expect(el('#link a').getAttribute('href')).toBe('/stock'));

  it('status: icon and word, not only a colour', () => {
    expect(text('hydra-status')).toBe('Chez le gérant');
    expect(el('hydra-status i').className).toContain('pi-clock');
  });

  it('money: three decimals, a sign when negative, never 0 for an unknown amount', () => {
    expect(moneyText(1234567.5).replace(/\s/g, ' ')).toBe('1 234 567,500');
    expect(moneyText(-2)).toBe('−2,000');
    expect(moneyText(2, true)).toBe('+2,000');
    expect(moneyText(0, true)).toBe('0,000');
    expect(moneyText(null)).toBe('—');
    f.componentInstance.amount.set(null);
    f.detectChanges();
    expect(text('#m')).toBe('—');
  });

  it('row: shows a count of 0, and opens', () => {
    expect(text('hydra-list-row .n')).toBe('0');
    el('hydra-list-row button').click();
    expect(f.componentInstance.hits).toEqual(['row']);
  });

  it('empty and error say what to do; the error is announced', () => {
    el('hydra-empty button').click();
    el('hydra-error button').click();
    expect(f.componentInstance.hits).toEqual(['empty', 'retry']);
    expect(el('hydra-error [role=alert]')).toBeTruthy();
  });

  it('page: title, sentence, action', () => {
    expect(text('hydra-page h1')).toBe('Factures');
    expect(el('hydra-page header #b')).toBeTruthy();
  });

  it('tabs: « Plus » closes when the person clicks elsewhere, and with Échap', () => {
    const more = el<HTMLDetailsElement>('hydra-tabs details');
    more.open = true;
    el('h1').click();
    expect(more.open).toBeFalse();
    more.open = true;
    more.querySelector('a')!.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true }));
    expect(more.open).toBeFalse();
  });

  it('panel: closes with Échap, but asks first when something was typed', () => {
    const c = f.componentInstance;
    const escape = () => { el('dialog').dispatchEvent(new Event('cancel', { cancelable: true })); f.detectChanges(); };
    c.open.set(true);
    f.detectChanges();
    expect(el<HTMLDialogElement>('dialog').open).toBeTrue();
    escape();
    expect(c.open()).toBeFalse();
    expect(el<HTMLDialogElement>('dialog').open).toBeFalse();

    c.dirty.set(true);
    c.open.set(true);
    f.detectChanges();
    escape();
    expect(c.open()).toBeTrue();
    expect(text('dialog')).toContain('Fermer sans enregistrer ?');
    el('dialog .danger').click();
    f.detectChanges();
    expect(c.open()).toBeFalse();
  });
});
