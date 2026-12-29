import { provideZoneChangeDetection } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { Router, provideRouter } from '@angular/router';
import { MessageService } from 'primeng/api';
import { AuthService } from '@app/core/auth.service';
import { BlFormComponent } from './bl-form.component';

describe('« Nouvelle réception » (T127, T143)', () => {
  let http: HttpTestingController;
  let c: Record<string, any>;
  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideZoneChangeDetection(), provideHttpClient(), provideHttpClientTesting(), provideRouter([]), MessageService,
      { provide: AuthService, useValue: { can: () => true, me: () => null } }] });
    const f = TestBed.createComponent(BlFormComponent);
    http = TestBed.inject(HttpTestingController);
    c = f.componentInstance as unknown as Record<string, any>;
    f.detectChanges();
    http.match(r => r.url.includes('projects')).forEach(r => r.flush([{ id: 'p1', name: 'PRJ-A' }]));
    http.expectOne(r => r.url === '/api/receptions/start').flush({ places: [{ id: 'd1', name: 'Dépôt', central: false }, { id: 'd0', name: 'Magasin', central: true }], holders: [{ id: 's1', name: 'ST-A' }] });
    http.expectOne(r => r.url === '/api/receptions/orders' && r.params.get('projectId') === 'p1').flush([{ id: 'o1', order: 'BC-1', supplierName: 'FOUR-1', expectedAt: null }]);
    http.expectOne(r => r.url === '/api/receptions/left' && r.params.get('orderId') === 'o1').flush([
      { lineId: 'l1', itemId: 'i1', item: 'Tube', uom: 'ML', ordered: 100, left: 40 }, { lineId: 'l2', itemId: 'i2', item: 'Vanne', uom: 'U', ordered: 2, left: 0 }]);
    f.detectChanges();
  });

  it('one chantier, one order, one place: all is chosen and only what is left is proposed', () => {
    expect([c['site'](), c['order'](), c['place']()]).toEqual(['p1', 'o1', 'd1']);
    expect(c['lines']().map((l: any) => l.paper)).toEqual(['40', '']);
  });

  it('a new chantier has no store: the one this delivery makes is chosen, nothing more to press (T200)', async () => {
    c['pickSite']('p2');
    http.expectOne(r => r.url === '/api/receptions/start').flush({ places: [{ id: null, name: 'Dépôt du chantier (créé avec cette livraison)', central: false }, { id: 'd0', name: 'Magasin', central: true }], holders: [] });
    http.expectOne(r => r.url === '/api/receptions/orders').flush([{ id: 'o1', order: 'BC-1', supplierName: 'FOUR-1', expectedAt: null }]);
    http.expectOne(r => r.url === '/api/receptions/left').flush([{ lineId: 'l1', itemId: 'i1', item: 'Tube', uom: 'ML', ordered: 100, left: 40 }]);
    expect(c['place']()).toBe('new');
    c['save']('post');
    const d = await sent(http.expectOne('/api/receptions'));
    expect([d.locationId, d.partyId]).toEqual([null, null]);
  });

  const change = (i: number, p: object) => c['change'](i, { ...c['lines']()[i], ...p });
  const sent = async (req: any) => JSON.parse(await (req.request.body.get('delivery') as Blob).text());

  it('nothing to change: « Recevoir » is one press, and the count stays empty (conforme)', async () => {
    c['save']('post');
    const req = http.expectOne('/api/receptions');
    const d = await sent(req);
    expect(d.lines).toEqual([{ bcLineId: 'l1', itemId: 'i1', uom: 'ML', onPaper: 40, counted: null, refused: 0, reason: null, shares: [] }]);
    expect([d.locationId, d.partyId, d.signer, d.draft]).toEqual(['d1', null, 'US', false]);
  });

  it('says what is wrong before anything is sent', () => {
    const says = (p: object) => { change(0, { paper: '40', counted: '', refused: '', reason: '', shares: {}, toCount: false, ...p }); c['save']('post'); return c['problem'](); };
    expect(says({ paper: '41' })).toContain('il reste 40 ML');
    expect(says({ toCount: true })).toContain('écrivez la quantité comptée');
    expect(says({ refused: '2' })).toContain('dites pourquoi');
    expect(says({ counted: '5', refused: '6' })).toContain('pas plus que ce qui est arrivé');
    expect(says({ shares: { 'h:s1': '41' } })).toContain('vous partagez plus');
    expect(says({ counted: 'dix' })).toContain('pas un nombre');
    http.expectNone('/api/receptions');
  });

  it('more than the order: asked once, then written with « bien compté »; a changed number asks again (T316)', async () => {
    change(0, { paper: '55' });
    c['save']('post');
    expect(c['problem']()).toContain('15 ML de plus que la commande');
    http.expectNone('/api/receptions');
    change(0, { paper: '56' });
    expect(c['asking']()).toBe('');
    c['save']('post');
    http.expectNone('/api/receptions');
    c['counted']();
    const d = await sent(http.expectOne('/api/receptions'));
    expect([d.above, d.lines[0].onPaper]).toEqual([true, 56]);
  });

  it('a line already received can come again: it counts whole as above the order (T316)', async () => {
    change(0, { paper: '' });
    change(1, { more: true, paper: '1' });
    c['save']('post');
    expect(c['problem']()).toContain('« Vanne »');
    c['counted']();
    const d = await sent(http.expectOne('/api/receptions'));
    expect(d.lines.map((l: any) => l.bcLineId)).toEqual(['l2']);
  });

  it('counted, refused and shared: the parts go to their place; pressed twice, it is one delivery; an error keeps the same id', async () => {
    const go = spyOn(TestBed.inject(Router), 'navigate');
    c['share']('h:s1');
    change(0, { counted: '38', refused: '3', reason: 'Cassés', shares: { 'h:s1': '12,5' } });
    c['save']('post');
    c['save']('post');
    const first = http.expectOne('/api/receptions');
    const a = await sent(first);
    expect(a.lines[0]).toEqual(jasmine.objectContaining({ onPaper: 40, counted: 38, refused: 3, reason: 'Cassés', shares: [{ locationId: null, partyId: 's1', quantity: 12.5 }] }));
    first.flush([], { status: 503, statusText: 'x' });
    c['save']('draft');
    const second = http.expectOne('/api/receptions');
    const b = await sent(second);
    expect([b.id, b.draft]).toEqual([a.id, true]);
    second.flush({ id: 'b1' });
    expect(go).toHaveBeenCalledWith(['/stock/receptions', 'b1']);
  });

  it('straight to the subcontractor: he is proposed as the one who signed', async () => {
    c['goesTo']('h:s1');
    c['save']('post');
    const d = await sent(http.expectOne('/api/receptions'));
    expect([d.locationId, d.partyId, d.signer, d.signerPartyId]).toEqual([null, 's1', 'SUB', 's1']);
  });
});
