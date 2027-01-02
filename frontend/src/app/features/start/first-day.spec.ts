import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideZoneChangeDetection } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { MessageService } from 'primeng/api';
import { PeopleAddComponent, PersonRow, problemOf, readPasted } from '@app/features/users/people-add.component';
import { CardStartComponent } from './card-start.component';
import { CompanyStartLine, StartLineCode } from './start.api';
import { beforePaying, firstToDo, isLater } from './start-words';

const ROLES = [{ code: 'FINANCE', label: 'Finance' }, { code: 'CHEF_CHANTIER', label: 'Chef de chantier' }];
const line = (code: StartLineCode, ...needs: CompanyStartLine['needs']): CompanyStartLine => ({ code, state: needs.length ? 'TODO' : 'DONE', needs, ready: 0, maySkip: true, mark: null });

describe('the first day, to the first payment (T454)', () => {
  let f: ComponentFixture<unknown>, http: HttpTestingController;
  const text = () => ((f.nativeElement as HTMLElement).textContent ?? '').replace(/[\s\u00a0\u202f]+/g, ' ');
  const press = (label: string) => { Array.from((f.nativeElement as HTMLElement).querySelectorAll('button')).find(b => b.textContent!.includes(label))!.click(); f.detectChanges(); };
  beforeEach(() => TestBed.configureTestingModule({ providers: [provideZoneChangeDetection(), provideRouter([]), provideHttpClient(), provideHttpClientTesting(), MessageService] }));
  afterEach(() => { http?.verify(); f?.destroy(); });

  it('what the first payment needs comes first; the rates, the statement and the bordereau wait', () => {
    const lines = [line('COMPANY', { code: 'RATES', names: [], target: null }, { code: 'PROFILE', names: ['RIB'], target: null }), line('PEOPLE', { code: 'ROLE', names: ['Finance', 'FINANCE'], target: null }), line('SITE', { code: 'SITE_BORDEREAU', names: ['A'], target: 'a' })];
    expect(firstToDo(lines)).toBe('PEOPLE');
    expect(beforePaying(lines)).toBe(1);
    expect(isLater({ code: 'PROFILE', names: ['raison sociale'], target: null })).toBeFalse();
    expect(firstToDo([lines[0]])).toBe('COMPANY');
    expect(beforePaying([lines[0]])).toBe(0);
  });

  it('a list copied from Excel: the name, the e-mail and the role are found, an unknown role is asked', () => {
    const read = readPasted('Nom\tE-mail\tRôle\nAya Un\ta@essai.test\tchef de CHANTIER\r\nBilel Deux\tb@essai.test\tchauffeur\n', ROLES);
    expect(read).toEqual([{ name: 'Aya Un', email: 'a@essai.test', role: 'CHEF_CHANTIER' }, { name: 'Bilel Deux', email: 'b@essai.test', role: '' }]);
    expect(problemOf(read[1], read)).toBe('Choisissez le rôle.');
    const twice: PersonRow[] = [read[0], { ...read[0], email: 'A@essai.test' }];
    expect(problemOf(twice[1], twice)).toBe('Cet e-mail est écrit deux fois.');
    expect(problemOf({ name: 'X', email: 'x', role: 'FINANCE' }, [])).toContain('e-mail');
  });

  it('one person refused stops none of the others, and the passwords of the first time leave with the window', () => {
    const c = TestBed.createComponent(PeopleAddComponent); f = c;
    http = TestBed.inject(HttpTestingController);
    c.componentRef.setInput('missing', ['FINANCE', 'CHEF_CHANTIER']); c.componentRef.setInput('open', true); f.detectChanges();
    http.expectOne(r => r.url.includes('mail')).flush({ enabled: false });
    http.expectOne('/api/roles').flush(ROLES); f.detectChanges();
    const boxes = () => Array.from(c.nativeElement.querySelectorAll('.row input') as NodeListOf<HTMLInputElement>);
    ['P-1', 'p1@essai.test', 'P-2', 'p2@essai.test'].forEach((v, i) => { boxes()[i].value = v; boxes()[i].dispatchEvent(new Event('input')); f.detectChanges(); });
    press('Ajouter 2 personnes');
    const first = http.expectOne('/api/users');
    expect(first.request.body).toEqual(jasmine.objectContaining({ fullName: 'P-1', roleCodes: ['FINANCE'] }));
    first.flush({ message: 'Un utilisateur avec cet email existe déjà' }, { status: 409, statusText: 'Conflict' });
    http.expectOne('/api/users').flush({ fullName: 'P-2', temporaryPassword: 'mot-essai' }); f.detectChanges();
    expect(text()).toContain('1 personne ajoutée.');
    expect(text()).toContain('existe déjà');
    expect(text()).toContain('mot-essai');
    press('Mots de passe transmis');
    c.componentRef.setInput('open', false); f.detectChanges();
    expect(text()).not.toContain('mot-essai');
  });

  it('the card in one press keeps what it does not show, and says a wrong RIB beside the box', () => {
    const c = TestBed.createComponent(CardStartComponent); f = c;
    http = TestBed.inject(HttpTestingController); f.detectChanges();
    http.expectOne(r => r.url.includes('/company')).flush({ pays: 'TN', raisonSociale: '', siteWeb: 'essai.test', assujettiTva: true, version: 3 }); f.detectChanges();
    const box = (id: string, v: string) => { const e = c.nativeElement.querySelector('#' + id) as HTMLInputElement; e.value = v; e.dispatchEvent(new Event('input')); f.detectChanges(); };
    box('cs-raisonSociale', 'SOC-V'); box('cs-rib', '12');
    press('Enregistrer la fiche');
    const sent = http.expectOne(r => r.method === 'PUT');
    expect(sent.request.body).toEqual(jasmine.objectContaining({ raisonSociale: 'SOC-V', siteWeb: 'essai.test', version: 3, rib: '12' }));
    sent.flush({ code: 'VALIDATION', fields: { rib: 'Le RIB doit avoir 20 chiffres' } }, { status: 400, statusText: 'Bad' }); f.detectChanges();
    expect(text()).toContain('Le RIB doit avoir 20 chiffres');
  });
});
