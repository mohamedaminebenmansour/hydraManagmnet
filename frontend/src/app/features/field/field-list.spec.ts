import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { MessageService } from 'primeng/api';
import { AuthService } from '@app/core/auth.service';
import { FieldListComponent } from './field-list.component';

/** T313: the sentence under the title showed « @if (onlyPapers) { … ». */
describe('« Saisies de terrain » and « Mes papiers »: the sentence under the title', () => {
  const sentence = (perms: string[]) => {
    TestBed.configureTestingModule({ imports: [FieldListComponent], providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([]), MessageService,
      { provide: AuthService, useValue: { can: (p: string) => perms.includes(p), me: () => null } }] });
    const f = TestBed.createComponent(FieldListComponent);
    f.detectChanges();
    return (f.nativeElement as HTMLElement).querySelector('hydra-page header p')!.textContent!.trim();
  };

  it('for who checks', () => expect(sentence(['FIELD_CREATE'])).toBe('Livraisons, travaux, dépenses et papiers du chantier. Rien n\'est compté avant la vérification du bureau.'));
  it('for who only hands in papers', () => expect(sentence([])).toBe('Les papiers que vous avez envoyés, et ce qu\'ils sont devenus.'));
});
