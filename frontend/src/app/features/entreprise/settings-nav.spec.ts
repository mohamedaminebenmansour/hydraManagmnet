import { provideZoneChangeDetection } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { SETTINGS, SettingsNavComponent, settingsFor } from './settings-nav.component';

/** T220: « Entreprise » in four groups. */
describe('Entreprise: four groups (T220)', () => {
  const keys = (pay: boolean, owner: boolean) => settingsFor(pay, owner).flatMap(g => g.items.map(i => i.key));

  it('keeps every key of the address, each once', () => {
    const all = SETTINGS.flatMap(g => g.items.map(i => i.key));
    expect(SETTINGS.length).toBe(4);
    expect(all.sort()).toEqual(['adresse', 'banque', 'commandes', 'connexion', 'controles', 'donnees', 'dossiers', 'emails', 'groupements', 'identite', 'livraisons', 'logo', 'paiements', 'support', 'taux']);
  });

  it('shows the acts of the gérant to the gérant alone, the circuits to who sets them', () => {
    expect(keys(true, true).length).toBe(15);
    expect(keys(false, false)).not.toContain('donnees');
    expect(keys(false, false)).not.toContain('paiements');
    expect(keys(true, false)).toContain('paiements');
    expect(keys(true, false)).not.toContain('support');
  });

  it('each setting is a link that says where it is', () => {
    TestBed.configureTestingModule({ providers: [provideZoneChangeDetection(), provideRouter([])] });
    const f = TestBed.createComponent(SettingsNavComponent);
    f.componentRef.setInput('groups', settingsFor(true, true));
    f.componentRef.setInput('current', 'taux');
    f.detectChanges();
    const el = f.nativeElement as HTMLElement;
    expect(el.querySelectorAll('a').length).toBe(15);
    expect(el.querySelector('[aria-current="page"]')!.textContent).toContain('Taux');
    expect(el.querySelector('[aria-current="page"]')!.getAttribute('href')).toBe('/entreprise?onglet=taux');
  });
});
