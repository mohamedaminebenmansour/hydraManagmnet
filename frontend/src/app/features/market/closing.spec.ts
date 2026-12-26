import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { MessageService } from 'primeng/api';
import { ClosingComponent } from './closing.component';

/** T236: the end of a chantier: what is to do, the money outside, and the tab that solves it. */
describe('Fin de chantier', () => {
  it('says what is left to do and opens the right tab', () => {
    TestBed.configureTestingModule({ imports: [ClosingComponent], providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([]), MessageService] });
    const f = TestBed.createComponent(ClosingComponent), http = TestBed.inject(HttpTestingController), gone: string[] = [];
    f.componentRef.setInput('market', 'm1');
    f.componentRef.setInput('project', 'p1');
    f.componentInstance.go.subscribe(t => gone.push(t));
    f.detectChanges();
    http.expectOne('/api/markets/m1/closing').flush({ provisionalOn: null, warrantyMonths: null, finalOn: null, finalDue: null, held: 2618, canSay: false, steps: [
      { code: 'TESTS', state: 'DONE', text: 'Aucun essai demandé ne manque.', amount: null, count: 0, day: null },
      { code: 'CAUTIONS', state: 'TODO', text: '1 caution sans mainlevée : chacune coûte sa commission.', amount: 2618, count: 1, day: null }] });
    f.detectChanges();
    const el: HTMLElement = f.nativeElement;
    expect(el.textContent).toContain('1 chose à faire');
    expect(el.textContent).not.toContain('Dates de réception');
    const buttons = Array.from(el.querySelectorAll('button')).filter(b => b.textContent?.includes('Voir'));
    expect(buttons.map(b => b.textContent?.trim())).toEqual(['Voir les cautions']);
    buttons[0].click();
    expect(gone).toEqual(['attendu']);
  });
});
