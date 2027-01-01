import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { MessageService } from 'primeng/api';
import { PaperPanelComponent } from './paper-panel.component';
import { DatedPaper, leftText } from './papers.api';

const ROW: DatedPaper = { id: 'd1', source: 'OWN', targetId: null, projectId: null, project: null, kind: 'INSURANCE', who: 'SOC-A', reference: null, endsOn: '2026-12-20', remindDays: 30, note: null, days: -6,
  state: 'ENDED', canWrite: true, version: 2 };

/** T238: a renewed paper is one new day; a caution is read here and changed on its market. */
describe('Papiers à renouveler', () => {
  const open = (r: DatedPaper) => {
    TestBed.configureTestingModule({ imports: [PaperPanelComponent], providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([]), MessageService] });
    const f = TestBed.createComponent(PaperPanelComponent);
    f.componentInstance.show(r, []);
    f.detectChanges();
    return { f, http: TestBed.inject(HttpTestingController), button: (t: string) => Array.from(document.querySelectorAll('button, a')).find(b => b.textContent?.includes(t)) as HTMLElement | undefined };
  };

  it('says how long is left', () => {
    expect([leftText(-1), leftText(0), leftText(12)]).toEqual(['Fini depuis 1 jour', "Finit aujourd'hui", 'Encore 12 jours']);
  });

  it('renews with the version it read', () => {
    const { http, button } = open(ROW);
    button('Enregistrer')!.click();
    expect(http.expectOne(r => r.method === 'PUT' && r.url === '/api/dated-papers/d1').request.body.version).toBe(2);
  });

  /** T410: the exact name ties the paper to the one who is paid. */
  it('proposes the suppliers and the subcontractors', () => {
    const { f } = open(ROW);
    f.componentInstance.show(ROW, [], ['ST-A', 'FOURNISSEUR-A']);
    f.detectChanges();
    expect(Array.from(document.querySelectorAll('#dp-names option')).map(o => (o as HTMLOptionElement).value)).toEqual(['ST-A', 'FOURNISSEUR-A']);
  });

  it('a caution opens its market', () => {
    const { button } = open({ ...ROW, source: 'CAUTION', kind: 'CAUTION', targetId: 'm1', canWrite: false });
    expect(button('Enregistrer')).toBeUndefined();
    expect(button('Ouvrir le marché')).toBeDefined();
  });
});
