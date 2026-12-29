import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideZoneChangeDetection } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { MessageService } from 'primeng/api';
import { DocumentAddComponent } from './document-add.component';
import { guessTitle, guessType } from './document-guess';

const UPLOAD = '/api/projects/p1/folders/f1/documents/upload';
const pdf = (name: string) => new File(['x'], name, { type: 'application/pdf' });

describe('« Ajouter des documents » (T307)', () => {
  let f: ComponentFixture<DocumentAddComponent>, http: HttpTestingController;
  const root = () => f.nativeElement as HTMLElement;
  const button = (label: string) => Array.from(root().querySelectorAll('button')).find(b => b.textContent!.includes(label))!;
  const choose = async (...files: File[]) => {
    const box = root().querySelector<HTMLInputElement>('#doc-files')!, data = new DataTransfer();
    files.forEach(x => data.items.add(x));
    box.files = data.files;
    box.dispatchEvent(new Event('change'));
    await new Promise(r => setTimeout(r)); f.detectChanges();
  };
  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideZoneChangeDetection(), provideRouter([]), provideHttpClient(), provideHttpClientTesting(), MessageService] });
    f = TestBed.createComponent(DocumentAddComponent);
    document.body.appendChild(root());
    f.componentRef.setInput('projectId', 'p1');
    f.componentRef.setInput('folderId', 'f1');
    f.componentRef.setInput('folders', [{ id: 'f1', projectId: 'p1', name: 'Plans', code: '02_TECH.PLANS' }]);
    f.componentInstance.show();
    f.detectChanges();
    http = TestBed.inject(HttpTestingController);
  });
  afterEach(() => { http.verify(); f.destroy(); });

  it('the title comes from the name, the type from the name, then the folder, then the kind of file', () => {
    expect(guessTitle({ name: 'plan_de_coffrage__radier.pdf' })).toBe('Plan de coffrage radier');
    expect(guessTitle({ name: 'IMG_20261212_101500.jpg', lastModified: new Date(2026, 11, 12).getTime() })).toBe('Photo du 12/12/2026');
    expect(guessTitle({ name: 'Vue 2.jpg' })).toBe('Vue 2');
    expect(guessType('Facture 12.pdf', '02_TECH.PLANS')).toBe('FACTURE');
    expect(guessType('radier.pdf', '02_TECH.PLANS')).toBe('PLAN');
    expect(guessType('radier.dwg')).toBe('PLAN');
    expect(guessType('IMG_1.jpg', '01_ADMIN')).toBe('PHOTO');
    expect(guessType('divers.pdf', '01_ADMIN')).toBe('AUTRE');
  });

  it('one file, one press: nothing else is asked', async () => {
    expect(root().textContent).toContain('Choisissez un fichier.');
    await choose(pdf('coffrage_radier.pdf'));
    button('Ajouter').click();
    const sent = http.expectOne(UPLOAD).request.body as FormData;
    expect([sent.get('title'), sent.get('docType'), (sent.get('file') as File).name]).toEqual(['Coffrage radier', 'PLAN', 'coffrage_radier.pdf']);
  });

  it('several files: the refused one stays with the sentence of the server and can leave again', async () => {
    await choose(pdf('a.pdf'), pdf('b.pdf'));
    button('Ajouter les 2 documents').click();
    http.expectOne(UPLOAD).flush({ code: 'X', message: 'Ce chantier est clôturé.' }, { status: 409, statusText: 'x' });
    http.expectOne(UPLOAD).flush({ id: 'd2', reference: 'R-2' });
    f.detectChanges();
    expect(f.componentInstance.open()).toBeTrue();
    expect(root().textContent).toContain('a.pdf');
    expect(root().textContent).toContain('Ce chantier est clôturé.');
    expect(root().textContent).not.toContain('b.pdf');
    button('Ajouter').click();
    expect(((http.expectOne(UPLOAD).request.body as FormData).get('file') as File).name).toBe('a.pdf');
  });

  it('a kind of file HYDRA does not keep is said in French, and the others stay', async () => {
    await choose(pdf('a.pdf'), new File(['x'], 'b.exe'));
    expect(root().textContent).toContain('a.pdf');
    expect(root().textContent).toContain('b.exe');
    expect(root().querySelector('[role=alert]')!.textContent).toContain('HYDRA ne garde pas ce type de fichier');
  });

  it('an empty title is asked, and the file stays', async () => {
    await choose(pdf('a.pdf'));
    const title = root().querySelector<HTMLInputElement>('#doc-title-0')!;
    title.value = ' '; title.dispatchEvent(new Event('input')); f.detectChanges();
    expect(button('Ajouter').disabled).toBeTrue();
    expect(root().textContent).toContain('a.pdf');
  });
});
