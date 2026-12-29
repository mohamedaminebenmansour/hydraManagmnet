import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { MessageService } from 'primeng/api';
import { AuthService } from '@app/core/auth.service';
import { StockItem } from '@app/core/models/stock.model';
import { UsersComponent } from '../users/users.component';
import { DocumentPickerDialogComponent } from './document-picker-dialog.component';
import { MoveFormComponent } from './move-form.component';

/** T340: what is written in a box counts, whatever was asked before. The three pages kept their first answer. */
describe('A box written after the first look (T340)', () => {
  beforeEach(() => TestBed.configureTestingModule({
    providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting(), MessageService, { provide: AuthService, useValue: { can: () => true, me: () => null } }],
  }));

  it('stock entry: the article chosen after the page opened is the article saved', () => {
    const form = TestBed.runInInjectionContext(() => new MoveFormComponent());
    (form as unknown as { stock: { items: () => StockItem[] } }).stock = { items: () => [{ id: 'i1', name: 'Tube', uom: 'ML', active: true } as StockItem] };
    expect(form.selectedItem()).toBeUndefined();
    form.selectedItemId = 'i1';
    expect(form.selectedItem()?.name).toBe('Tube');
  });

  it('people: the words typed filter the list', () => {
    const page = TestBed.runInInjectionContext(() => new UsersComponent());
    page.users.set([{ id: 'u1', fullName: 'Personne A', email: 'a@hydra.test' }, { id: 'u2', fullName: 'Personne B', email: 'b@hydra.test' }] as ReturnType<typeof page.users>);
    expect(page.filtered().length).toBe(2);
    page.searchText = 'personne b';
    expect(page.filtered().map(u => u.id)).toEqual(['u2']);
  });

  it('paper to join: the words typed filter the list', () => {
    const picker = TestBed.runInInjectionContext(() => new DocumentPickerDialogComponent());
    picker.documents.set([{ id: 'd1', title: 'Bon 12' }, { id: 'd2', title: 'Bon 13' }] as ReturnType<typeof picker.documents>);
    expect(picker.filtered().length).toBe(2);
    picker.search = '13';
    expect(picker.filtered().map(d => d.id)).toEqual(['d2']);
  });
});
