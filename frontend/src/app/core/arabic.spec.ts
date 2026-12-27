import { Component, provideZonelessChangeDetection } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { homeTiles } from '@app/features/home/home-acts';
import { MARKS } from '@app/features/field/crew/crew-words';
import { FAMILIES, IDLES } from '@app/features/field/site-day.api';
import { NEED_KINDS } from '@app/features/need/need-words';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { ARABIC_WORDS } from './arabic-words';
import { ArabicService } from './arabic.service';
import { navOf } from './modules/site-menu';
import { PERM } from './permissions';

@Component({ imports: [ButtonComponent], template: `<hydra-button label="Enregistrer" /><hydra-button label="Mot inconnu" /><hydra-button label="constructor" />` })
class Page {}

describe('T230: words in Arabic under the French ones', () => {
  beforeEach(() => {
    localStorage.removeItem('hydra.arabe');
    TestBed.configureTestingModule({ providers: [provideZonelessChangeDetection(), provideRouter([])] });
  });
  afterEach(() => localStorage.removeItem('hydra.arabe'));

  it('is off by default; one press shows the word under the French one, another takes it away', async () => {
    const f = TestBed.createComponent(Page), el = f.nativeElement as HTMLElement, arabic = TestBed.inject(ArabicService);
    await f.whenStable();
    expect(el.querySelectorAll('[lang=ar]').length).toBe(0);
    await arabic.change(true); await f.whenStable();
    const words = Array.from(el.querySelectorAll('[lang=ar]'));
    expect(words.map(w => w.textContent)).toEqual([ARABIC_WORDS['Enregistrer']]);   // an unknown word stays in French only
    expect(words[0].getAttribute('dir')).toBe('rtl');
    expect(words[0].getAttribute('aria-hidden')).toBe('true');                       // the name of the button does not change
    expect(el.textContent).toContain('Enregistrer');
    expect(localStorage.getItem('hydra.arabe')).toBe('1');
    await arabic.change(false); await f.whenStable();
    expect(el.querySelectorAll('[lang=ar]').length).toBe(0);
    expect(localStorage.getItem('hydra.arabe')).toBeNull();
  });

  it('knows every word a chief of team, a chief of site and a storekeeper press', () => {
    const chief: string[] = [PERM.FIELD_CREATE, PERM.SITE_DAY_READ, PERM.TICKET_WRITE, PERM.TICKET_READ, PERM.STOCK_MOVE, PERM.PROJECT_READ, PERM.PAPER_SEND, PERM.MACHINE_READ, PERM.STOP_DECLARE, PERM.EXTRA_WRITE, PERM.TEST_NOTE];
    const team: string[] = [PERM.FIELD_CREATE, PERM.SITE_DAY_READ, PERM.TICKET_WRITE, PERM.PAPER_SEND, PERM.MACHINE_READ], store: string[] = [PERM.FIELD_CREATE, PERM.STOCK_ADMIN, PERM.STOCK_MOVE, PERM.TICKET_WRITE, PERM.PURCHASE_READ];
    const tiles = [chief, team, store].map(p => homeTiles(x => p.includes(x)));
    const all = [...tiles.flatMap(t => [...t.tiles.map(a => a.short), ...t.rest.map(a => a.label)]), ...MARKS.map(m => m.label), ...IDLES.map(i => i.label), ...FAMILIES.map(x => x.label), ...NEED_KINDS.flatMap(k => [k.label, k.ask])];
    expect(all.filter(w => !ARABIC_WORDS[w])).toEqual([]);
    const paths = ['/', '/terrain', '/fiches', '/ma-caisse', '/tickets', '/arrets', '/travaux-en-plus', '/essais-chantier', '/projects'];
    const menu = navOf([{ code: 'x', label: 'x', icon: 'home', path: '/', pages: paths.map(path => ({ path })) }] as never, x => [PERM.FIELD_CREATE, PERM.STOCK_MOVE, PERM.TICKET_READ, PERM.PROJECT_READ].includes(x as never));
    expect(menu.length).toBe(9);
    expect(menu.filter(m => !ARABIC_WORDS[m.label]).map(m => m.label)).toEqual([]);
  });

  it('T248: knows the kinds of problem, the week, the box and the stops', () => {
    const problems = ['Problème chantier', 'Matériel manquant', 'Panne d\'engin', 'Équipe absente', 'Météo', 'Accès / riverains', 'Erreur de plan', 'Autre'];
    const words = [...problems, 'Imprimer', 'Avant', 'Après', 'Fait', 'En partie', 'Pas fait', 'D\'accord, je signe', 'Pas d\'accord', 'Montant reçu', 'Déclarer un arrêt', 'Cause', 'Pluie'];
    expect(words.filter(w => !ARABIC_WORDS[w])).toEqual([]);
  });

  it('every word is written in Arabic letters', () => {
    expect(Object.entries(ARABIC_WORDS).filter(([, ar]) => !/[\u0600-\u06FF]/.test(ar) || /[A-Za-zÀ-ÿ]/.test(ar))).toEqual([]);
  });
});
