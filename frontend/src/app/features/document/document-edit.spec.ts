import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { NoopAnimationsModule } from '@angular/platform-browser/animations';
import { ActivatedRoute, convertToParamMap, provideRouter } from '@angular/router';
import { MessageService } from 'primeng/api';
import { AuthService } from '@app/core/auth.service';
import { DocumentDetailComponent } from './document-detail.component';

const DOC = { id: 'd1', reference: 'R-1', projectId: 'p1', folderId: 'f1', title: 'Plan', docType: 'PLAN', currentRev: 'Rev.B', status: 'IN_REVIEW', tags: [], revisionCount: 1 };

describe('The page of a document (T309)', () => {
  const open = (rights: object) => {
    TestBed.configureTestingModule({ imports: [DocumentDetailComponent, NoopAnimationsModule], providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([]), MessageService,
      { provide: ActivatedRoute, useValue: { snapshot: { paramMap: convertToParamMap({ id: 'd1' }) } } }, { provide: AuthService, useValue: { can: () => true, me: () => null } }] });
    const f = TestBed.createComponent(DocumentDetailComponent), root = f.nativeElement as HTMLElement, http = TestBed.inject(HttpTestingController);
    document.body.appendChild(root);
    f.detectChanges();
    http.expectOne('/api/documents/d1').flush(DOC); f.detectChanges();
    http.expectOne('/api/documents/d1/rights').flush(rights); f.detectChanges();
    const button = (w: string) => Array.from(root.querySelectorAll('button')).find(b => b.textContent!.includes(w));
    return { f, root, http, button };
  };

  it('« Approuver » says which file was read', () => {
    const { f, http, button } = open({ change: true, approve: true, archive: true });
    button('Approuver')!.click();
    expect(http.expectOne(r => r.method === 'PUT').request.body).toEqual({ status: 'APPROVED', seenRev: 'Rev.B' });
    f.destroy();
  });

  it('offers only the states that will be accepted, and sends the new name and type', () => {
    const { f, root, http, button } = open({ change: true, approve: false, archive: false });
    expect(button('Approuver')).toBeUndefined();
    button('Modifier')!.click(); f.detectChanges();
    expect(Array.from(root.querySelectorAll('#edit-state option')).map(o => o.textContent)).toEqual(['Brouillon', 'En revue', 'Obsolète']);
    const title = root.querySelector<HTMLInputElement>('#edit-title')!;
    title.value = 'Plan du radier'; title.dispatchEvent(new Event('input')); f.detectChanges();
    button('Enregistrer')!.click();
    expect(http.expectOne(r => r.method === 'PUT').request.body).toEqual({ title: 'Plan du radier', docType: 'PLAN', description: '' });
    f.destroy();
  });

  it('nothing to change for who only reads', () => {
    const { f, button } = open({ change: false, approve: false, archive: false });
    expect(button('Modifier')).toBeUndefined();
    f.destroy();
  });
});
