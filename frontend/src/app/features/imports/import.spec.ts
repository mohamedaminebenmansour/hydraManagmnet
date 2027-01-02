import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideZoneChangeDetection } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { ActivatedRoute, provideRouter } from '@angular/router';
import { FileInputComponent } from '@app/shared/forms/file-input.component';
import { By } from '@angular/platform-browser';
import { AskService } from '@app/shared/ui/ask.service';
import { ImportPageComponent } from './import-page.component';
import { ImportRow, ListKind, amountShown, ignoredText, shownState } from './import-words';

/** T82: a list from Excel. Invented names only. */
describe('Liste depuis Excel (T82)', () => {
  let fixture: ComponentFixture<ImportPageComponent>;
  let http: HttpTestingController;
  const row = (line: number, name: string, state: ImportRow['state'], note: string | null = null): ImportRow => ({ line, values: { name, type: 'SUPPLIER' }, state, note });
  const rows = [row(2, 'Beta', 'NEW'), row(3, 'Alpha', 'SIMILAR', 'Ressemble à « Alpha Sud ».'), row(4, 'Gamma', 'EXISTS', 'Déjà.'), row(5, '', 'ERROR', 'Le nom est vide.')];

  const start = (list: ListKind = 'parties') => {
    TestBed.configureTestingModule({ providers: [provideZoneChangeDetection(), provideRouter([]), provideHttpClient(), provideHttpClientTesting(),
      { provide: ActivatedRoute, useValue: { snapshot: { data: { list } } } }] });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(ImportPageComponent);
    fixture.detectChanges();
  };
  const choose = () => {
    fixture.debugElement.query(By.directive(FileInputComponent)).componentInstance.file.set(new File(['x'], 'liste.xlsx'));
    fixture.detectChanges();
  };
  const el = () => fixture.nativeElement as HTMLElement;
  const text = () => el().textContent!.replace(/\s+/g, ' ');
  const button = (label: string) => Array.from(el().querySelectorAll('button')).find(b => b.textContent!.trim().startsWith(label))!;
  const press = (label: string) => { button(label).click(); fixture.detectChanges(); };
  afterEach(() => TestBed.inject(HttpTestingController, null, { optional: true })?.verify());

  it('shows every line, waits for the answers, then creates', () => {
    start();
    choose();
    const sent = http.expectOne('/api/imports/parties/preview');
    expect((sent.request.body as FormData).get('type')).toBe('SUPPLIER');
    sent.flush({ columns: { 'Raison sociale': 'Nom' }, ignored: ['Solde', 'RIB'], rows });
    fixture.detectChanges();
    expect(text()).toContain('Raison sociale (Nom)');
    expect(text()).toContain('Colonnes non reprises : « Solde ».');
    expect(text()).toContain('1 ligne à vérifier');
    expect(text()).toContain('Le nom est vide.');
    expect(button('Créer 1 tiers').disabled).toBeTrue();
    expect(fixture.componentInstance.dirty()).toBeFalse();
    press('Créer quand même');
    expect(fixture.componentInstance.dirty()).withContext('answers are not lost without asking').toBeTrue();
    press('Créer 2 tiers');
    const run = http.expectOne('/api/imports/parties');
    expect(run.request.body.lines.map((l: { create: unknown }) => l.create)).toEqual([null, true, null, null]);
    expect(run.request.body.fileName).toBe('liste.xlsx');
    run.flush({ created: 2, already: 1, leftOut: 1 });
    fixture.detectChanges();
    expect(text()).toContain('2 tiers créés');
    expect(text()).toContain('1 ligne reste à corriger');
    expect(fixture.componentInstance.dirty()).toBeFalse();
  });

  it('a refused file says why, and a refused creation says that nothing was created', () => {
    start('items');
    choose();
    http.expectOne('/api/imports/items/preview').flush({ message: 'HYDRA ne trouve pas la ligne des titres.' }, { status: 400, statusText: 'Bad' });
    fixture.detectChanges();
    expect(text()).toContain('HYDRA ne trouve pas la ligne des titres.');
    choose();
    http.expectOne('/api/imports/items/preview').flush({ columns: {}, ignored: [], rows: [row(2, 'Tube DN110', 'NEW')] });
    fixture.detectChanges();
    press('Créer 1 article');
    http.expectOne('/api/imports/items').flush({ message: 'Ce code existe.' }, { status: 409, statusText: 'No' });
    fixture.detectChanges();
    expect(text()).toContain('Ce code existe. Aucune ligne n\'a été créée.');
  });

  it('words', () => {
    expect(shownState(rows[1], undefined)).toBe('SIMILAR');
    expect(shownState(rows[1], false)).toBe('SAME');
    expect(shownState(rows[0], false)).toBe('NEW');
    expect(ignoredText([])).toBe('');
    expect(ignoredText(['RIB'])).toContain('deuxième personne');
  });

  it('takes an import back with one button, and says what was already used (T455)', async () => {
    start('subs');
    expect(text()).toContain('Les chantiers existent déjà dans HYDRA');
    press('Voir ce qui est déjà importé');
    const old = { id: 'i1', fileName: 'st.xlsx', name: 'ST-A', lines: 2, by: 'G. Un', at: '2026-12-30T08:00:00Z', undoneBy: null, undoneAt: null };
    http.expectOne('/api/imports/subs/done').flush([old]);
    fixture.detectChanges();
    expect(text()).toContain('2 contrats · st.xlsx');
    press('Annuler cet import');
    const asker = TestBed.inject(AskService);
    expect(asker.question()!.text).toContain('Si une seule ligne a déjà servi, rien ne change.');
    asker.reply(true);
    await Promise.resolve(); await Promise.resolve();
    http.expectOne('/api/imports/subs/done/i1/undo').flush({ message: 'Cet import ne s\'annule plus : « ST-A · PRJ-A » a déjà un paiement.' }, { status: 409, statusText: 'x' });
    fixture.detectChanges();
    expect(text()).toContain('« ST-A · PRJ-A » a déjà un paiement');
  });

  it('shows an amount of the file so that it can be read, and leaves what is not sure', () => {
    expect(amountShown('100000').replace(/\s/g, ' ')).toBe('100 000,000');
    expect(amountShown('1 250,500').replace(/\s/g, ' ')).toBe('1 250,500');
    expect(amountShown('1.250')).toBe('1.250');
    expect(amountShown('mille')).toBe('mille');
  });
});
