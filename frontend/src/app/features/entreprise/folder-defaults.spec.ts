import { TestBed } from '@angular/core/testing';
import { MessageService } from 'primeng/api';
import { of } from 'rxjs';
import { FolderDefaultsPage, FolderDefaultsService, FolderRights } from '@app/core/services/folder-defaults.service';
import { FolderDefaultsComponent } from './folder-defaults.component';

const row = (roleCode: string): FolderRights => ({ roleCode, canRead: true, canUpload: false, canDownload: true, canApprove: false, canDelete: false });
const PAGE: FolderDefaultsPage = {
  chantiers: 2, offer: [], mayAccept: true,
  roles: [{ code: 'INGENIEUR', label: 'Ingénieur', seesPrices: false }, { code: 'METREUR', label: 'Métreur', seesPrices: true }, { code: 'OWNER', label: 'Gérant', seesPrices: true }],
  folders: [
    { code: '02_TECH', name: 'Technique', parentCode: null, source: 'STANDARD', holdsPrices: false, byHand: 0, rights: [row('OWNER'), row('INGENIEUR')], also: [] },
    { code: '02_TECH.BORDEREAUX', name: 'Bordereaux et DQE', parentCode: '02_TECH', source: 'STANDARD', holdsPrices: true, byHand: 1, rights: [row('OWNER'), row('METREUR')], also: [] },
    { code: '02_TECH.PLANS', name: 'Plans', parentCode: '02_TECH', source: 'PARENT', holdsPrices: false, byHand: 0, rights: [], also: [] },
    { code: '03_EXEC', name: 'Exécution', parentCode: null, source: 'STANDARD', holdsPrices: false, byHand: 0, rights: [row('OWNER')], also: [] },
    { code: '03_EXEC.PHOTOS', name: 'Photos', parentCode: '03_EXEC', source: 'PARENT', holdsPrices: false, byHand: 0, rights: [], also: [] },
  ],
};

describe('Folders of the company (T119)', () => {
  let api: jasmine.SpyObj<FolderDefaultsService>;

  function open(page = PAGE) {
    api = jasmine.createSpyObj('FolderDefaultsService', { page: of(page), change: of(PAGE), reset: of(PAGE), answer: of(PAGE) });
    TestBed.configureTestingModule({ imports: [FolderDefaultsComponent], providers: [MessageService, { provide: FolderDefaultsService, useValue: api }] });
    const f = TestBed.createComponent(FolderDefaultsComponent);
    f.detectChanges();
    const el = f.nativeElement as HTMLElement;
    const box = (label: string) => el.querySelector<HTMLInputElement>(`input[aria-label="${label}"]`)!;
    const press = (text: string) => { Array.from(el.querySelectorAll('button')).find(b => b.textContent!.includes(text))!.click(); f.detectChanges(); };
    const tick = (label: string) => { box(label).click(); f.detectChanges(); };
    return { el, box, press, tick };
  }

  it('opens on the folder of the prices, and warns when a role will read them there', () => {
    const { el, box, tick } = open();
    expect(el.querySelector('h2')!.textContent).toBe('Bordereaux et DQE');
    expect(box('Voir, Métreur').checked).toBeTrue();
    expect(box('Voir, Gérant').disabled).toBeTrue();
    expect(el.textContent).not.toContain('ne voit pas les prix du client ailleurs');
    tick('Télécharger, Ingénieur');
    expect(box('Voir, Ingénieur').checked).withContext('a right needs « Voir »').toBeTrue();
    expect(el.textContent).toContain('ne voit pas les prix du client ailleurs');
    expect(el.textContent).toContain('Un chantier a un accès choisi à la main');
  });

  it('says who also has a sub-folder for the work, and keeps them when the company chooses (T303)', () => {
    const { el, box, press } = open({ ...PAGE, folders: PAGE.folders.map(f => f.code === '02_TECH.PLANS' ? { ...f, also: [row('METREUR')] } : f) });
    press('Plans');
    expect(el.textContent).toContain('Métreur aussi : voir et télécharger.');
    press('Choisir des accès à part');
    expect(box('Voir, Métreur').checked).toBeTrue();
  });

  it('shows what HYDRA proposes to open; only the gérant answers (T303)', () => {
    const offer = [{ folder: 'Plans', role: 'Chef de chantier', canUpload: false }, { folder: 'Bons de livraison', role: 'Magasinier', canUpload: true }];
    const { el, press } = open({ ...PAGE, offer });
    expect(el.textContent).toContain('Chef de chantier : voir et télécharger dans « Plans »');
    expect(el.textContent).toContain('Magasinier : voir, ajouter et télécharger dans « Bons de livraison »');
    press('Accepter');
    expect(api.answer).toHaveBeenCalledOnceWith(true);
    expect(el.querySelector('.offer')).withContext('accepted: nothing left to say').toBeNull();
    TestBed.resetTestingModule();
    const other = open({ ...PAGE, offer, mayAccept: false });
    expect(other.el.querySelector('.offer button')).toBeNull();
    expect(other.el.textContent).toContain('Le gérant décide.');
  });

  it('without « Voir » the role is not sent', () => {
    const { press, tick } = open();
    tick('Voir, Métreur');
    press('Enregistrer');
    expect(api.change).toHaveBeenCalledOnceWith('02_TECH.BORDEREAUX', [row('OWNER')]);
  });

  it('a sub-folder follows its main folder until the company chooses', () => {
    const { el, box, press } = open();
    expect(el.querySelector('nav')!.textContent).not.toContain('Photos');
    press('Plans');
    expect(el.textContent).toContain('Suit « Technique »');
    press('Choisir des accès à part');
    expect(box('Voir, Ingénieur').checked).toBeTrue();
    press('Enregistrer');
    expect(api.change).toHaveBeenCalledOnceWith('02_TECH.PLANS', [row('OWNER'), row('INGENIEUR')]);
  });
});
