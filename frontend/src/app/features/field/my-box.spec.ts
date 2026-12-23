import { provideZoneChangeDetection } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';
import { MessageService } from 'primeng/api';
import { AuthService } from '@app/core/auth.service';
import { MyBox, MyBoxLine } from './my-box.api';
import { lineWords } from './my-box-card.component';
import { MyBoxComponent } from './my-box.component';

const box = (x: Partial<MyBox> = {}): MyBox => ({ id: 'b1', name: 'Caisse PRJ-B', siteName: 'PRJ-B', left: 770, waiting: 80, toReceive: 0, countFirst: false,
  lastCountAt: null, ...x });
const line = (x: Partial<MyBoxLine> = {}): MyBoxLine => ({ id: 'm1', date: '2026-12-12', who: null, label: 'Gasoil', amount: -80, transfer: false, onTheWay: false,
  entryId: null, ...x });

describe('« Ma caisse » (T68)', () => {
  let f: ComponentFixture<MyBoxComponent>;
  let http: HttpTestingController;
  const text = () => (f.nativeElement as HTMLElement).textContent!.replace(/\s+/g, ' ');

  function open(perms: string[], boxes: MyBox[]): void {
    TestBed.configureTestingModule({ providers: [provideZoneChangeDetection(), provideRouter([]), provideHttpClient(), provideHttpClientTesting(), MessageService,
      { provide: AuthService, useValue: { can: (p: string) => perms.includes(p) } }] });
    f = TestBed.createComponent(MyBoxComponent);
    http = TestBed.inject(HttpTestingController);
    http.expectOne('/api/my-cash-boxes').flush(boxes);
    f.detectChanges();
  }
  const answer = (items: MyBoxLine[], total = items.length, page = 0) => {
    http.expectOne(r => r.url === '/api/my-cash-boxes/b1/lines' && r.params.get('page') === String(page)).flush({ items, total, page, size: 20, countFirst: false });
    f.detectChanges();
  };

  it('says what is left, each line with its sign, and opens my ticket', () => {
    open(['FIELD_CREATE'], [box()]);
    answer([line({ entryId: 'e1' }), line({ id: 'm2', transfer: true, label: null, amount: 1000 })]);
    expect(text()).toContain('770,000');
    expect(text()).toContain('−80,000');
    expect(text()).toContain('+1\u00a0000,000'.replace(/\s/g, ' '));
    const links = Array.from(f.nativeElement.querySelectorAll('a') as NodeListOf<HTMLAnchorElement>).map(a => a.getAttribute('href'));
    expect(links).toEqual(['/terrain?nouveau=CASH', '/terrain/e1']);
  });

  it('a box to count first shows no amount and asks no line; the holder counts here, or on the cash page when he may read it (T95)', () => {
    const hidden = box({ countFirst: true, left: null, waiting: null, toReceive: null });
    open(['FIELD_CREATE'], [hidden]);
    http.expectNone(r => r.url.includes('/lines'));
    expect(text()).toContain('À compter d\'abord');
    expect(text()).not.toMatch(/\d,\d{3}/);
    expect(text()).toContain('Compter ma caisse');
    expect(f.nativeElement.querySelector('app-my-box-card a')).toBeNull();
    TestBed.resetTestingModule();
    open(['FIELD_CREATE', 'CASH_READ'], [hidden]);
    expect(f.nativeElement.querySelector('app-my-box-card a').getAttribute('href')).toBe('/tresorerie/caisses/b1?compter=1');
  });

  it('receives what was sent, all or a part, and asks the box again (T95)', () => {
    open(['FIELD_CREATE'], [box({ toReceive: 300 })]);
    answer([]);
    const todo = () => http.expectOne('/api/my-cash-boxes/b1/todo').flush({ arrivals: [{ id: 'a1', sentOn: '2026-12-20', amount: 300 }], toSign: [], gaps: [] });
    const press = (label: string) => {
      (Array.from(f.nativeElement.querySelectorAll('button')) as HTMLButtonElement[]).find(b => b.textContent!.includes(label))!.click();
      f.detectChanges();
    };
    todo();
    f.detectChanges();
    expect(text()).toContain('300,000');
    press('Il en manque');
    press('Confirmer ce montant');
    http.expectNone(r => r.method === 'POST');
    press('Annuler');
    press('J\'ai tout reçu');
    const sent = http.expectOne('/api/my-cash-boxes/b1/arrivals/a1/receive');
    expect(sent.request.body).toEqual({ receivedAmount: null, note: null });
    sent.flush(null);
    http.expectOne('/api/my-cash-boxes').flush([box({ left: 1070 })]);
    f.detectChanges();
    http.expectOne('/api/my-cash-boxes/b1/todo').flush({ arrivals: [], toSign: [], gaps: [] });
    answer([]);
    expect(text()).toContain('1 070,000');
    expect(text()).not.toContain('À faire');
  });

  it('goes to the older lines by page, and says a failure', () => {
    open(['FIELD_CREATE'], [box()]);
    answer(Array.from({ length: 20 }, (_, i) => line({ id: 'm' + i })), 21);
    const older = Array.from(f.nativeElement.querySelectorAll('nav button') as NodeListOf<HTMLButtonElement>)[1];
    older.click();
    answer([line({ id: 'last' })], 21, 1);
    expect(text()).toContain('21 à 21 sur 21');
    (f.nativeElement.querySelector('nav button') as HTMLButtonElement).click();
    http.expectOne(r => r.url.includes('/lines')).flush('', { status: 500, statusText: 'x' });
    f.detectChanges();
    expect(text()).toContain('Impossible de charger les lignes');
  });

  it('no box is said, not an empty page', () => {
    open(['FIELD_CREATE'], []);
    expect(text()).toContain('Aucune caisse n\'est à votre nom');
  });

  it('never names the other account of a transfer', () => {
    expect(lineWords(line({ transfer: true, label: 'Depuis Banque X', amount: 500 }))).toEqual({ title: 'Argent reçu', detail: '' });
    expect(lineWords(line({ who: 'Fournisseur ST-1' }))).toEqual({ title: 'Fournisseur ST-1', detail: 'Gasoil' });
    expect(lineWords(line({ label: null }))).toEqual({ title: 'Dépense', detail: '' });
  });
});
