import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { CrewImportComponent } from './crew-import.component';
import { guessColumns, peopleOf, readCells } from './crew-paste';

/** T226: people pasted from an Excel. Invented names only. */
describe('Coller une liste d\'Excel (T226)', () => {
  it('finds the two columns by their titles, or by their words', () => {
    const titled = readCells('N°\tNom et prénom\tTéléphone\tFonction\n1\tAli Un\t00000000\tPoseur\n2\tSami Deux\t\tMaçon');
    expect(peopleOf(titled, guessColumns(titled))).toEqual([{ name: 'Ali Un', trade: 'Poseur' }, { name: 'Sami Deux', trade: 'Maçon' }]);
    const plain = readCells('7;Ali Un;Poseur\n8;Sami Deux;Maçon\n');
    expect(guessColumns(plain)).toEqual({ name: 1, trade: 2 });
    expect(readCells('Ali Un\nSami Deux').width).toBe(1);
  });

  it('sends only the two columns, first to read, then to write', () => {
    TestBed.configureTestingModule({ imports: [CrewImportComponent], providers: [provideHttpClient(), provideHttpClientTesting()] });
    const f = TestBed.createComponent(CrewImportComponent), http = TestBed.inject(HttpTestingController), el = f.nativeElement as HTMLElement;
    const press = (label: string) => { f.detectChanges(); Array.from(el.querySelectorAll('button')).find(b => b.textContent!.trim() === label)!.click(); f.detectChanges(); };
    press('Coller une liste d\'Excel');
    const box = el.querySelector('textarea')!;
    box.value = 'Nom\tMétier\tSalaire\nAli Un\tPoseur\t999';
    box.dispatchEvent(new Event('input'));
    press('Vérifier la liste');
    const first = http.expectOne('/api/crew/people/many');
    expect(first.request.body).toEqual({ lines: [{ name: 'Ali Un', trade: 'Poseur' }], save: false });
    first.flush({ added: 1, known: 0, wrong: [] });
    press('Ajouter 1 personne');
    expect(http.expectOne('/api/crew/people/many').request.body.save).toBeTrue();
  });
});
