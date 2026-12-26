import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { MessageService } from 'primeng/api';
import { AuthService } from '@app/core/auth.service';
import { FuelLineComponent } from './fuel-line.component';
import { FuelComponent } from './fuel.component';
import { FuelRow, fuelSentence, monthStep, monthText } from './fuel.api';

describe('Gasoil (T41)', () => {
  const row: FuelRow = { machineId: 'm1', machine: 'Pelle 1', projectId: 'p1', project: 'PRJ-A', hours: 20, litres: 340, perHour: 12, from: 'MONTHS', expected: 240, gap: 100, state: 'LEFT', wordId: null, reason: null,
    by: null, at: null, mayTell: true };
  const text = (e: Element) => (e.textContent ?? '').replace(/[\s\u00a0\u202f]+/g, ' ');

  beforeEach(() => TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([]), MessageService, { provide: AuthService, useValue: { can: () => true } }] }));

  it('says the question of a line in the words of the site, never an accusation', () => {
    const say = (r: Partial<FuelRow>) => fuelSentence({ ...row, ...r }).replace(/[\u00a0\u202f]/g, ' ');
    expect(say({})).toBe('340 L pour 20 h. À 12 L par heure, on attend 240 L. 100 L à expliquer.');
    expect(say({ gap: 10, state: 'OK' })).toContain('C\'est d\'accord.');
    expect(say({ gap: -100, litres: 140, state: 'LESS' })).toContain('100 L de moins : un plein n\'est peut-être pas écrit.');
    expect(say({ hours: 0, gap: 340, state: 'NO_HOURS' })).toBe('340 L mis, et aucune heure écrite ce mois. 340 L à expliquer.');
    expect(say({ perHour: null, expected: null, gap: null, state: 'NO_REF' })).toContain('rien à comparer encore');
    expect(say({ litres: 0, gap: null, state: 'NO_LITRES' })).toContain('aucun litre écrit');
    expect(say({ machineId: null, hours: null, litres: 600, expected: 380, gap: 220 })).toBe('600 L sortis du dépôt, 380 L écrits sur les fiches du jour de ce chantier. 220 L à expliquer.');
    expect(say({ machineId: null, hours: null, litres: 100, expected: 380, gap: -280, state: 'OK' })).toContain('d\'une station');
    expect(monthStep('2026-01', -1)).toBe('2025-12');
    expect(monthText('2026-12')).toBe('décembre 2026');
  });

  it('shows the litres to explain, and where nothing is compared a « ? », not a zero', () => {
    const f = TestBed.createComponent(FuelComponent), http = TestBed.inject(HttpTestingController);
    http.expectOne(r => r.url === '/api/machines/fuel' && r.params.get('month')!.endsWith('-01')).flush({ items: [row, { ...row, machineId: 'm2', machine: 'Compacteur 1', perHour: null, from: null, expected: null, gap: null, state: 'NO_REF' }],
      total: 2, page: 0, size: 50, month: '2026-12-01', tolerance: 20, open: 1, toExplain: 100, hours: 40, litres: 680, sites: [] });
    f.detectChanges();
    expect(text(f.nativeElement)).toContain('100 L à expliquer, sur 1 ligne.');
    expect(text(f.nativeElement)).toContain('Un écart jusqu\'à 20 % est accepté.');
    expect(text(f.nativeElement)).not.toContain('volé');
  });

  it('writes the answer with the litres that the person saw', () => {
    const f = TestBed.createComponent(FuelLineComponent), http = TestBed.inject(HttpTestingController);
    f.detectChanges();
    f.componentInstance.show(row, '2026-11');
    f.detectChanges();
    const press = (label: string) => { (Array.from(f.nativeElement.querySelectorAll('button')) as HTMLElement[]).find(b => text(b).trim() === label)!.click(); f.detectChanges(); };
    press('Terrain dur');
    press('Enregistrer l\'explication, 100 L');
    const sent = http.expectOne('/api/machines/fuel/words').request.body;
    expect(sent).toEqual(jasmine.objectContaining({ projectId: 'p1', machineId: 'm1', month: '2026-11-01', litres: 100, after: null, reason: 'Terrain dur' }));
  });
});
