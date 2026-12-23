import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { HistoryItem, HistoryPage, HistorySave } from '@app/core/services/history.service';
import { HistoryComponent } from './history.component';

/** T83: « Historique » at the bottom of a page. Names and amounts are invented. */
describe('HistoryComponent', () => {
  let http: HttpTestingController;
  let fixture: ComponentFixture<HistoryComponent>;

  const change = (target: string): HistoryItem => ({ action: 'Modification', target, changes: [{ field: 'Échéance', before: null, after: '15/01/2027' }] });
  const save = (items: HistoryItem[], more = 0): HistorySave => ({ at: '23/12/2026 09:07', userName: 'MO-A', origin: 'Écran', reason: null, items, more });
  const text = () => (fixture.nativeElement as HTMLElement).textContent!.replace(/\s+/g, ' ');
  const press = (label: string) => {
    const b = Array.from((fixture.nativeElement as HTMLElement).querySelectorAll('button')).find(x => x.textContent!.includes(label))!;
    b.click(); fixture.detectChanges();
  };
  const answer = (page: number, body: HistoryPage) => {
    http.expectOne(r => r.url === '/api/history/INVOICE' && r.params.get('id') === 'f1' && r.params.get('page') === String(page)).flush(body);
    fixture.detectChanges();
  };

  beforeEach(() => {
    TestBed.configureTestingModule({ imports: [HistoryComponent], providers: [provideHttpClient(), provideHttpClientTesting()] });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(HistoryComponent);
    fixture.componentRef.setInput('kind', 'INVOICE');
    fixture.componentRef.setInput('id', 'f1');
    fixture.detectChanges();
  });
  afterEach(() => http.verify());

  it('asks nothing before it is opened, then shows before and after', () => {
    http.expectNone(() => true);
    press('Historique');
    answer(0, { saves: [save([change('Facture')])], hasMore: false });
    expect(text()).toContain('MO-A23/12/2026 09:07');
    expect(text()).toContain('Modification · Facture');
    expect(text()).toContain('Échéance15/01/2027');
    expect(text()).not.toContain('vide');
  });

  it('says « vide » when a value was removed', () => {
    press('Historique');
    answer(0, { saves: [save([{ action: 'Modification', target: 'Facture', changes: [{ field: 'Notes', before: 'Texte', after: null }] }])], hasMore: false });
    expect(text()).toContain('NotesTextevide');
  });

  it('shows five lines of a save, then the others', () => {
    press('Historique');
    answer(0, { saves: [save(Array.from({ length: 30 }, (_, i) => change('Ligne : L' + i)), 10)], hasMore: false });
    expect(text()).not.toContain('L5');
    press('Voir les 35 autres lignes');
    expect(text()).toContain('L29');
    expect(text()).toContain('Et 10 autres lignes dans le même enregistrement.');
  });

  it('adds the older changes below', () => {
    press('Historique');
    answer(0, { saves: [save([change('Facture')])], hasMore: true });
    press('Voir les changements plus anciens');
    answer(1, { saves: [save([change('Ligne : Ciment')])], hasMore: false });
    expect(text()).toContain('Facture');
    expect(text()).toContain('Ligne : Ciment');
    expect(text()).not.toContain('plus anciens');
  });

  it('is read again after a save on the page, only when it is open', () => {
    fixture.componentRef.setInput('mark', 1); fixture.detectChanges();
    http.expectNone(() => true);
    press('Historique');
    answer(0, { saves: [], hasMore: false });
    expect(text()).toContain('Aucun changement enregistré');
    fixture.componentRef.setInput('mark', 2); fixture.detectChanges();
    answer(0, { saves: [save([change('Facture')])], hasMore: false });
    expect(text()).toContain('Facture');
  });

  it('says when it could not be read, and tries again', () => {
    press('Historique');
    http.expectOne(() => true).flush('', { status: 500, statusText: 'x' }); fixture.detectChanges();
    expect(text()).toContain("Impossible de charger l'historique.");
    press('Réessayer');
    answer(0, { saves: [], hasMore: false });
  });
});
