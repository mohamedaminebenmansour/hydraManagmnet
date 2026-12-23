import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideZoneChangeDetection } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { MessageService } from 'primeng/api';
import { AuthService } from '@app/core/auth.service';
import { PartyService } from '@app/core/services/party.service';
import { PickOption } from '@app/shared/forms/pick.component';
import { SupplierPickComponent, dueDay } from './supplier-pick.component';

/** T92: the supplier of an order or an invoice, created on the spot. Invented data only. */
describe('Fournisseur rapide (T92)', () => {
  const start = (creates: boolean, inputs: Record<string, unknown> = {}) => {
    TestBed.configureTestingModule({ providers: [provideZoneChangeDetection(), provideHttpClient(), provideHttpClientTesting(), MessageService, { provide: AuthService, useValue: { can: () => false } }] });
    const http = TestBed.inject(HttpTestingController);
    TestBed.inject(PartyService).loadParties().subscribe();
    http.expectOne(r => r.url === '/api/parties').flush([{ id: 's1', name: 'ST-1', type: 'SUPPLIER' }, { id: 's2', name: 'ST-2', type: 'SUPPLIER', blockedReason: 'Tubes non conformes' }, { id: 'c1', name: 'MO-A', type: 'OTHER' }]);
    const f = TestBed.createComponent(SupplierPickComponent);
    f.componentRef.setInput('inputId', 's');
    for (const [k, v] of Object.entries(inputs)) f.componentRef.setInput(k, v);
    f.detectChanges();
    http.expectOne('/api/parties/rights').flush({ creates, manages: false });
    f.detectChanges();
    const picked: (PickOption | null)[] = [];
    f.componentInstance.picked.subscribe(o => picked.push(o));
    const el = f.nativeElement as HTMLElement;
    const type = (id: string, text: string) => { const i = el.querySelector<HTMLInputElement>(id)!; i.value = text; i.dispatchEvent(new Event('input')); f.detectChanges(); };
    const press = (label: string) => { Array.from(el.querySelectorAll('button')).find(b => b.textContent!.trim() === label)!.click(); f.detectChanges(); };
    return { f, el, http, picked, type, press };
  };

  it('the name typed is the name created, and it is chosen', () => {
    const { f, el, http, picked, type, press } = start(true);
    type('#s', 'ST-9');
    expect(el.querySelector('.add')!.textContent).toContain('Nouveau fournisseur : « ST-9 »');
    el.querySelector<HTMLInputElement>('#s')!.dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter' }));
    f.detectChanges();
    press('Créer et choisir');
    http.expectOne(r => r.url === '/api/parties/duplicates/check').flush([]);
    const post = http.expectOne('/api/parties');
    expect(post.request.body.name).toBe('ST-9');
    post.flush({ id: 's9', name: 'ST-9', type: 'SUPPLIER' });
    expect(picked).toEqual([{ id: 's9', label: 'ST-9' }]);
  });

  it('the same company is proposed: one click chooses it', () => {
    const { el, http, picked, f, press } = start(true);
    el.querySelector<HTMLElement>('.add')!.click();
    f.detectChanges();
    const n = el.querySelector<HTMLInputElement>('#s-name')!; n.value = 'Sté ST-1'; n.dispatchEvent(new Event('input')); f.detectChanges();
    press('Créer et choisir');
    http.expectOne(r => r.url === '/api/parties/duplicates/check').flush([{ id: 's1', name: 'ST-1', type: 'SUPPLIER', reason: 'Même nom' }]);
    f.detectChanges();
    press('Choisir celui-ci');
    http.expectNone('/api/parties');
    expect(picked).toEqual([{ id: 's1', label: 'ST-1' }]);
  });

  it('keeps the name in the box when it was typed whole', () => {
    const { f, el, type } = start(false);
    f.componentInstance.picked.subscribe(o => f.componentRef.setInput('value', o?.id ?? null));
    type('#s', 'ST-1');
    el.querySelector<HTMLElement>('.opt')!.click();
    f.detectChanges();
    expect(el.querySelector<HTMLInputElement>('#s')!.value).toBe('ST-1');
  });

  it('without the right nothing offers to create, and a client is not in the list', () => {
    const { el } = start(false);
    expect(el.querySelector('.add')).toBeNull();
    expect(el.textContent).not.toContain('MO-A');
  });

  it('says why a supplier is blocked, and asks the tax id on an invoice only', () => {
    const { el, f, http, press, type } = start(true, { value: 's2' });
    expect(el.querySelector('.note')!.textContent).toContain('Tubes non conformes');
    expect(el.textContent).not.toContain('Il manque son matricule');
    f.componentRef.setInput('asksTaxId', true);
    f.detectChanges();
    type('.line input', '1234567/A/A/M/000');
    press('Ajouter');
    http.expectOne('/api/parties/s2/complete').flush({ id: 's2', name: 'ST-2', type: 'SUPPLIER', taxId: '1234567/A/A/M/000' });
    f.detectChanges();
    expect(el.textContent).not.toContain('Il manque son matricule');
  });

  it('counts the usual delay', () => {
    expect(dueDay('2026-12-23', { paymentDays: 30, paymentEndOfMonth: false })).toBe('2027-01-22');
    expect(dueDay('2026-12-23', { paymentDays: 30, paymentEndOfMonth: true })).toBe('2027-01-31');
    expect(dueDay('2027-01-31', { paymentDays: 28, paymentEndOfMonth: true })).toBe('2027-02-28');
    expect(dueDay('2026-12-23', undefined)).toBe('');
  });
});
