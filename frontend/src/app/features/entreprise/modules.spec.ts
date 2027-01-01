import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { MessageService } from 'primeng/api';
import { AskService } from '@app/shared/ui/ask.service';
import { ModulesComponent } from './modules.component';

/** T411: what the company uses. */
describe('what the company uses', () => {
  const line = (code: string, more: object = {}) => ({ code, label: code === 'STOCK' ? 'Stock' : 'Essais', holds: 'Ce que c\'est.', loses: 'Ce qui se perd.', enabled: true, waits: 0, changedBy: null, changedAt: null, ...more });
  const show = (answer: object[] | null) => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([]), MessageService] });
    const f = TestBed.createComponent(ModulesComponent), http = TestBed.inject(HttpTestingController), el = f.nativeElement as HTMLElement, asker = TestBed.inject(AskService);
    f.detectChanges();
    const first = http.expectOne('/api/modules');
    if (answer) first.flush(answer); else first.flush({}, { status: 500, statusText: 'x' });
    f.detectChanges();
    return { f, http, el, asker, press: (label: string) => { Array.from(el.querySelectorAll('button')).find(b => b.textContent!.includes(label))!.click(); f.detectChanges(); } };
  };

  it('says what is lost and what waits before it puts a part aside, then reads the menu again', async () => {
    const { f, http, el, asker, press } = show([line('STOCK', { waits: 3 }), line('QUALITY')]);
    expect(el.textContent).toContain('2 sur 2 utilisés');
    press('Mettre de côté');
    http.expectNone({ method: 'PUT' });
    expect(asker.question()!.text).toContain('Ce qui se perd. 3 lignes attendent encore');
    asker.reply(true);
    await f.whenStable();
    const put = http.expectOne({ method: 'PUT', url: '/api/modules/STOCK' });
    expect(put.request.body).toEqual({ enabled: false });
    put.flush([line('STOCK', { enabled: false, changedBy: 'Gérant A', changedAt: '2027-01-01T10:00:00Z' }), line('QUALITY')]);
    http.expectOne('/api/auth/me').flush({ permissions: [] });
    f.detectChanges();
    expect(el.textContent).toContain('1 sur 2 utilisés');
    expect(el.textContent).toContain('Mis de côté par Gérant A');
  });

  it('« Annuler » changes nothing; « Remettre » asks nothing', async () => {
    const { f, http, asker, press } = show([line('STOCK'), line('QUALITY', { enabled: false })]);
    press('Mettre de côté');
    asker.reply(false);
    await f.whenStable();
    http.expectNone({ method: 'PUT' });
    press('Remettre');
    expect(http.expectOne({ method: 'PUT', url: '/api/modules/QUALITY' }).request.body).toEqual({ enabled: true });
  });

  it('says that it could not read', () => { expect(show(null).el.textContent).toContain('Impossible de lire'); });
});
