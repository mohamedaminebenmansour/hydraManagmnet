import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { Type } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { NoopAnimationsModule } from '@angular/platform-browser/animations';
import { ActivatedRoute, Router, convertToParamMap, provideRouter } from '@angular/router';
import { MessageService } from 'primeng/api';
import { of } from 'rxjs';
import { AuthService } from '@app/core/auth.service';
import { OuvragesTabComponent } from '@app/features/projects/ouvrages-tab.component';
import { AskService } from '@app/shared/ui/ask.service';
import { DocumentDetailComponent } from './document-detail.component';
import { DocumentsComponent } from './documents.component';

const DOC = { id: 'd1', reference: 'PRJ-A-00001', projectId: 'p1', folderId: 'f1', title: 'Plan de coffrage du radier', docType: 'PLAN', currentRev: 'Rev.B', status: 'APPROVED', tags: ['radier'],
  revisionCount: 2, createdAt: '2026-12-11T08:00:00Z' };

function open<T>(type: Type<T>, params: Record<string, string>, width = 375, perms = ['DOCUMENT_READ', 'DOCUMENT_UPLOAD', 'DOCUMENT_DELETE', 'PROJECT_WRITE']) {
  const map = convertToParamMap(params);
  TestBed.configureTestingModule({ imports: [type, NoopAnimationsModule], providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([{ path: '**', children: [] }]), MessageService,
    { provide: ActivatedRoute, useValue: { paramMap: of(map), snapshot: { paramMap: map, queryParamMap: convertToParamMap({}) } } },
    { provide: AuthService, useValue: { can: (p: string) => perms.includes(p), me: () => null } }] });
  const f = TestBed.createComponent(type), root = f.nativeElement as HTMLElement;
  root.style.cssText = `display: block; width: ${width}px`;
  document.body.appendChild(root);
  const buttons = () => Array.from(root.querySelectorAll('button')).map(b => b.textContent!.trim());
  return { f, root, http: TestBed.inject(HttpTestingController), buttons };
}

describe('The documents of a folder (T300)', () => {
  afterEach(() => document.querySelectorAll('body > [ng-version]').forEach(e => e.remove()));

  const folder = (width: number) => {
    const p = open(DocumentsComponent, { projectId: 'p1', folderId: 'f1' }, width);
    p.f.detectChanges();
    p.http.expectOne('/api/projects/p1/folders').flush([{ id: 'f1', projectId: 'p1', name: 'Exécution', documentCount: 1 }]);
    const ask = p.http.expectOne(r => r.url === '/api/projects/p1/documents');
    ask.flush({ items: [DOC], total: 60, page: 0, size: 50 });
    p.f.detectChanges();
    return { ...p, ask };
  };

  it('shows the title, the state and the date, with no button in the row; a row opens the document', () => {
    const { f, root, buttons } = folder(375);
    const row = root.querySelector('tbody tr') as HTMLElement;
    expect(row).withContext('the list of the register').not.toBeNull();
    for (const word of ['Plan de coffrage du radier', 'PRJ-A-00001', 'Approuvé', '11/12/2026']) expect(row.textContent).withContext(word).toContain(word);
    expect((row.querySelector('td.title') as HTMLElement).getBoundingClientRect().width).withContext('the title has room').toBeGreaterThan(60);
    expect(buttons().filter(b => /PRJ-A-00001|Supprimer|Nouvelle révision/.test(b))).toEqual([]);
    const go = spyOn(TestBed.inject(Router), 'navigate');
    row.click();
    expect(go).toHaveBeenCalledWith(['/documents', 'd1']);
    f.destroy();
  });

  it('asks the next page: a folder with many documents hides none', () => {
    const { f, root, http, ask } = folder(1280);
    expect(ask.request.params.get('page')).toBe('0');
    (Array.from(root.querySelectorAll('button')).find(b => b.textContent!.includes('Suivant')) as HTMLElement).click();
    expect(http.expectOne(r => r.url === '/api/projects/p1/documents').request.params.get('page')).toBe('1');
    f.destroy();
  });

  it('« Supprimer » is on the page of the document, says what is lost, and needs its right', async () => {
    const { f, root, http } = open(DocumentDetailComponent, { id: 'd1' });
    f.detectChanges();
    http.expectOne('/api/documents/d1').flush(DOC);
    f.detectChanges();
    const button = () => Array.from(root.querySelectorAll('button')).find(b => b.textContent!.includes('Supprimer'))!;
    const asker = TestBed.inject(AskService);
    button().click();
    expect(asker.question()!.text).toContain('toutes ses révisions');
    asker.reply(false);
    await f.whenStable();
    http.expectNone(r => r.method === 'DELETE');
    button().click();
    asker.reply(true);
    await new Promise(r => setTimeout(r));
    const go = spyOn(TestBed.inject(Router), 'navigate');
    http.expectOne(r => r.method === 'DELETE' && r.url === '/api/documents/d1').flush(null);
    expect(go).toHaveBeenCalledWith(['/projects', 'p1', 'folders', 'f1']);
    f.destroy();
  });

  it('no « Supprimer » without the right', () => {
    const { f, http, buttons } = open(DocumentDetailComponent, { id: 'd1' }, 375, ['DOCUMENT_READ']);
    f.detectChanges();
    http.expectOne('/api/documents/d1').flush(DOC);
    f.detectChanges();
    expect(buttons().some(b => b.includes('Supprimer'))).toBeFalse();
    f.destroy();
  });
});

describe('The cards of « Ouvrages » (T300)', () => {
  it('the buttons are under the name, never on it', () => {
    const { f, root, http, buttons } = open(OuvragesTabComponent, {}, 340);
    f.componentRef.setInput('projectId', 'p1');
    f.detectChanges();
    http.expectOne('/api/projects/p1/ouvrages').flush([{ id: 'o1', projectId: 'p1', type: 'RESERVOIR', name: 'Réservoir semi-enterré de la zone haute', code: 'RES-01', characteristics: {} }]);
    f.detectChanges();
    const name = root.querySelector('.oc-name')!.getBoundingClientRect(), acts = root.querySelector('.oc-actions')!.getBoundingClientRect();
    expect(acts.top).toBeGreaterThanOrEqual(name.bottom);
    expect(buttons()).toContain('Modifier');
    f.destroy(); root.remove();
  });
});
