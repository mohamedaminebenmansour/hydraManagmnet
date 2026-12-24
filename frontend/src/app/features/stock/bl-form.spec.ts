import { provideZoneChangeDetection } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { Router, provideRouter } from '@angular/router';
import { MessageService } from 'primeng/api';
import { AuthService } from '@app/core/auth.service';
import { BlFormComponent } from './bl-form.component';

describe('« Nouvelle réception » (T127)', () => {
  let http: HttpTestingController;
  let c: Record<string, any>;
  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideZoneChangeDetection(), provideHttpClient(), provideHttpClientTesting(), provideRouter([]), MessageService,
      { provide: AuthService, useValue: { can: () => true, me: () => null } }] });
    const f = TestBed.createComponent(BlFormComponent);
    http = TestBed.inject(HttpTestingController);
    c = f.componentInstance as unknown as Record<string, any>;
    f.detectChanges();
    http.match(r => r.url.includes('locations')).forEach(r => r.flush([{ id: 'd1', name: 'Dépôt', type: 'SITE', projectId: 'p1', active: true }]));
    http.match(r => r.url.includes('projects')).forEach(r => r.flush([{ id: 'p1', name: 'PRJ-A' }]));
    http.expectOne(r => r.url === '/api/receptions/orders' && r.params.get('projectId') === 'p1').flush([{ id: 'o1', order: 'BC-1', supplierName: 'FOUR-1', expectedAt: null }]);
    http.expectOne(r => r.url === '/api/receptions/left' && r.params.get('orderId') === 'o1').flush([
      { lineId: 'l1', itemId: 'i1', item: 'Tube', uom: 'ML', ordered: 100, left: 40 }, { lineId: 'l2', itemId: 'i2', item: 'Vanne', uom: 'U', ordered: 2, left: 0 }]);
    f.detectChanges();
  });

  it('one chantier, one order, one place: all is chosen and only what is left is proposed', () => {
    expect([c['site'](), c['order'](), c['place']()]).toEqual(['p1', 'o1', 'd1']);
    expect(c['lines']().map((l: any) => l.typed)).toEqual(['40', '']);
  });

  it('more than what is left is said before anything is sent', () => {
    c['type'](0, '41');
    c['save']('post');
    http.expectNone('/api/bons-livraison');
    expect(c['problem']()).toContain('il reste 40 ML');
  });

  it('« Recevoir » puts it in the stock in one press; « Garder en brouillon » does not', () => {
    spyOn(TestBed.inject(Router), 'navigate');
    c['type'](0, '12,5');
    c['save']('post');
    c['save']('post');
    const made = http.expectOne('/api/bons-livraison');
    expect(made.request.body.lines).toEqual([{ bcLineId: 'l1', itemId: 'i1', qtyReceived: 12.5, uom: 'ML' }]);
    made.flush({ id: 'b1' });
    http.expectOne('/api/bons-livraison/b1/post').flush({ id: 'b1' });
    c['save']('draft');
    http.expectOne('/api/bons-livraison').flush({ id: 'b2' });
    http.expectNone('/api/bons-livraison/b2/post');
  });
});
