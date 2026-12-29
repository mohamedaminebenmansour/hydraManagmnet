import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideZoneChangeDetection } from '@angular/core';
import { ComponentFixture, TestBed, fakeAsync, flushMicrotasks } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { MessageService } from 'primeng/api';
import { of } from 'rxjs';
import { AuthService } from '@app/core/auth.service';
import { AskService } from '@app/shared/ui/ask.service';
import { UserCreateDialogComponent } from '@app/features/users/user-create-dialog.component';
import { StartComponent } from './start.component';
import { CompanyStartLine, NeedCode, StartLineCode, StartPage, StartSize } from './start.api';
import { needView } from './start-words';

const size = (code: StartSize['code'], label: string, o: Partial<StartSize> = {}): StartSize => ({ code, label, help: '', orders: [{ role: 'OWNER', upTo: null }], requests: [{ role: 'CHEF_CHANTIER', upTo: 1000 }, { role: 'OWNER', upTo: null }],
  pay: [{ upTo: 1000, steps: [{ key: 'POST', name: 'Contrôler et payer', role: 'FINANCE' }] }], reasons: [], roles: [{ code: 'OWNER', label: 'Gérant', people: ['P-1'] }, { code: 'FINANCE', label: 'Finance', people: [] }], ...o });
const line = (code: StartLineCode, o: Partial<CompanyStartLine> = {}): CompanyStartLine => ({ code, state: 'TODO', needs: [], ready: 0, maySkip: true, mark: null, ...o });
const PAGE: StartPage = { done: 1, chosen: null, kept: [], replaced: [], rates: null, onHome: true, simpleMenu: true, sizes: [size('PETITE', 'Petite'), size('MOYENNE', 'Moyenne', { reasons: ['Commande en double'] })],
  lines: [line('COMPANY', { state: 'DONE', maySkip: false }), line('PEOPLE', { maySkip: false, needs: [{ code: 'SIZE', names: [], target: null }] }), line('MONEY', { needs: [{ code: 'BANK_NONE', names: [], target: null }] }),
    line('SITE'), line('CONTRACTS', { needs: [{ code: 'CONTRACT_NONE', names: [], target: null }] }), line('SUPPLIERS')] };

describe('« Mise en route » (T157)', () => {
  let f: ComponentFixture<unknown>, http: HttpTestingController;
  const text = () => ((f.nativeElement as HTMLElement).textContent ?? '').replace(/[\s\u00a0\u202f]+/g, ' ');
  const button = (label: string) => Array.from((f.nativeElement as HTMLElement).querySelectorAll('button')).find(b => b.textContent!.replace(/[\s\u00a0\u202f]+/g, ' ').includes(label))!;
  const press = (label: string) => { button(label).click(); f.detectChanges(); };
  const setup = (rights = true) => TestBed.configureTestingModule({ providers: [provideZoneChangeDetection(), provideRouter([]), provideHttpClient(), provideHttpClientTesting(), MessageService,
    { provide: AuthService, useValue: { can: () => rights, me: () => null } }] });
  const open = (page = PAGE, rights = true) => {
    setup(rights);
    f = TestBed.createComponent(StartComponent);
    http = TestBed.inject(HttpTestingController);
    f.detectChanges();
    http.expectOne('/api/company-start').flush(page);
    f.detectChanges();
  };
  afterEach(() => { http.verify(); f?.destroy(); });

  it('opens on the first line to do, and says how many are finished', () => {
    open();
    expect(text()).toContain('1 sur 6 terminée.');
    expect(text()).toContain('Quelle est la taille de votre entreprise ?');
    expect(text()).not.toContain('Ajouter le compte bancaire');
    press('Les comptes et les caisses');
    expect(text()).toContain('Ajouter le compte bancaire');
  });

  it('the e-mail of the morning is proposed, and one press turns it on (T346)', () => {
    open({ ...PAGE, morning: 'ASK' });
    expect(text()).toContain("Envoyer l'e-mail du matin ?");
    press('Oui, chaque matin');
    http.expectOne(r => r.method === 'PUT' && r.url === '/api/company-start/morning').flush({ ...PAGE, morning: 'ON' });
    f.detectChanges();
    expect(text()).not.toContain("Envoyer l'e-mail du matin ?");
    expect(text()).toContain('E-mail du matin : envoyé.');
  });

  it('one size: what it writes is read before the press', () => {
    open();
    (f.nativeElement.querySelectorAll('input[type=radio]')[1] as HTMLElement).click(); f.detectChanges();
    expect(text()).toContain("Chef de chantier jusqu'à 1 000 TND, puis Gérant.");
    expect(text()).toContain("Jusqu'à 1 000 TND : Finance (contrôler et payer).");
    expect(text()).toContain('HYDRA demande un motif : commande en double.');
    expect(text()).toContain('Finance : personne pour l\'instant');
    press('Mettre en place : Moyenne');
    const sent = http.expectOne('/api/company-start/size');
    expect(sent.request.body).toEqual({ size: 'MOYENNE' });
    sent.flush({ ...PAGE, chosen: 'MOYENNE' });
    f.detectChanges();
    expect(text()).toContain('En place');
    expect(button('Mettre en place')).toBeUndefined();
  });

  it('says what was changed by hand before writing it again; without the right, no press', () => {
    open({ ...PAGE, chosen: 'MOYENNE', kept: ['Commande sans fournisseur'], replaced: ['Qui valide un paiement'] }, false);
    (f.nativeElement.querySelectorAll('input[type=radio]')[0] as HTMLElement).click(); f.detectChanges();
    expect(text()).toContain('Gardé comme vous l\'avez réglé : commande sans fournisseur.');
    expect(text()).toContain('Vous aviez changé : qui valide un paiement. Ce choix l\'écrit de nouveau.');
    expect(button('Mettre en place').disabled).toBeTrue();
  });

  it('« Rien à reprendre » asks why, and comes back', fakeAsync(() => {
    open();
    press('Les contrats déjà en cours');
    press('Rien à reprendre');
    const ask = TestBed.inject(AskService);
    ask.reason.set('Aucun contrat signé'); ask.reply(true); flushMicrotasks();
    const sent = http.expectOne('/api/company-start/marks/CONTRACTS');
    expect(sent.request.body).toEqual({ reason: 'Aucun contrat signé' });
    sent.flush({ ...PAGE, lines: PAGE.lines.map(l => l.code === 'CONTRACTS' ? { ...l, state: 'SKIPPED', mark: { reason: 'Aucun contrat signé', by: 'P-1', on: '2026-01-05' } } : l) });
    f.detectChanges();
    expect(text()).toContain('Aucun contrat signé P-1, le');
    press('Remettre');
    expect(http.expectOne('/api/company-start/marks/CONTRACTS').request.method).toBe('DELETE');
  }));

  it('the balance of the bank before HYDRA is read, then taken over in one press', fakeAsync(() => {
    open({ ...PAGE, lines: PAGE.lines.map(l => l.code === 'MONEY' ? { ...l, needs: [{ code: 'BANK_OPENING', names: ['BQ-1', '10000.000', '2026-01-04'], target: 'b1' }] } : l) });
    press('Les comptes et les caisses');
    press('Reprendre le solde de départ : 10 000,000 TND');
    TestBed.inject(AskService).reply(true); flushMicrotasks();
    http.expectOne('/api/bank/accounts/b1/opening').flush({});
    http.expectOne('/api/company-start').flush(PAGE);
  }));

  it('every missing thing has its page; only the size is chosen here', () => {
    setup(); http = TestBed.inject(HttpTestingController);
    const codes: NeedCode[] = ['PROFILE', 'RATES', 'SIZE', 'ROLE', 'BANK_NONE', 'BANK_BALANCE', 'BANK_OPENING', 'BOX_COUNT', 'SITE_NONE', 'SITE_BORDEREAU', 'CONTRACT_NONE', 'MARKET_OPENING', 'SUB_OPENING', 'SUPPLIER_NONE'];
    expect(codes.filter(c => !needView({ code: c, names: ['a', 'b'], target: null }).link)).toEqual(['SIZE', 'BANK_OPENING']);
    expect(needView({ code: 'ROLE', names: ['Magasinier', 'MAGASIN'], target: null }).params).toEqual({ creer: 'MAGASIN' });
    expect(needView({ code: 'BOX_COUNT', names: ['C-1'], target: 'x' })).toEqual(jasmine.objectContaining({ link: '/tresorerie/caisses/x', params: { compter: '1' } }));
  });

  it('a person can be given every role of the company, and the missing one is ticked', () => {
    setup();
    const x = TestBed.createComponent(UserCreateDialogComponent);
    f = x; http = TestBed.inject(HttpTestingController);
    http.expectOne(r => r.url.includes('mail')).flush({ enabled: false });
    x.componentInstance.show('MAGASIN');
    http.expectOne('/api/roles').flush([{ code: 'MAGASIN', label: 'Magasinier' }, { code: 'OWN_1', label: 'Aide magasin' }]);
    expect(x.componentInstance.roleOptions().map(r => r.label)).toEqual(['Magasinier', 'Aide magasin']);
    expect(x.componentInstance.selectedRoles.has('MAGASIN')).toBeTrue();
  });

  it('« Montrer toutes les pages » asks once, then reads the menu again', () => {
    const check = jasmine.createSpy('check').and.returnValue(of(true));
    TestBed.configureTestingModule({ providers: [provideZoneChangeDetection(), provideRouter([]), provideHttpClient(), provideHttpClientTesting(), MessageService,
      { provide: AuthService, useValue: { can: () => true, me: () => null, check } }] });
    const page = TestBed.createComponent(StartComponent);
    http = TestBed.inject(HttpTestingController);
    page.detectChanges(); http.expectOne('/api/company-start').flush(PAGE); page.detectChanges();
    const button = () => Array.from(page.nativeElement.querySelectorAll('section button') as NodeListOf<HTMLButtonElement>).at(-1)!;
    button().click();
    const sent = http.expectOne('/api/company-start/marks/MENU_ALL');
    expect(sent.request.method).toBe('PUT');
    sent.flush({ ...PAGE, simpleMenu: false }); page.detectChanges();
    expect(check).toHaveBeenCalledTimes(1);
    expect(button().textContent).toContain('Revenir au menu simple');
  });
});
