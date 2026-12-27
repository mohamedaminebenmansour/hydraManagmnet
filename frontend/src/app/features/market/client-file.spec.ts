import { provideZonelessChangeDetection } from '@angular/core';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { ClientFileComponent, ClientFilePage } from './client-file.component';

describe('T239 « Dossier pour le client »', () => {
  async function open(page: ClientFilePage) {
    TestBed.configureTestingModule({ providers: [provideZonelessChangeDetection(), provideHttpClient(), provideHttpClientTesting()] });
    const f = TestBed.createComponent(ClientFileComponent), el = f.nativeElement as HTMLElement;
    f.componentRef.setInput('market', 'm1');
    await f.whenStable();
    el.querySelector<HTMLButtonElement>('.card button')!.click();
    await f.whenStable();
    TestBed.inject(HttpTestingController).expectOne('/api/markets/m1/client-file').flush(page);
    await f.whenStable();
    return { text: () => document.body.textContent!.replace(/\s+/g, ' '), link: () => document.querySelector<HTMLAnchorElement>('a.get') };
  }

  it('shows what the client receives and what has no paper, before the download', async () => {
    const p = await open({ files: 1, missing: 1, parts: [{ code: 'TESTS', items: [{ name: 'Pression', detail: 'Tuyau', day: '2026-12-01', hasFile: true }, { name: 'Compactage', detail: null, day: null, hasFile: false }] },
      { code: 'PLANS', items: [] }] });
    expect(p.text()).toContain('1 fichier et leur liste Excel');
    expect(p.text()).toContain('1 ligne n\'a pas son papier.');
    expect(p.text()).toContain('Rien encore pour : plans.');
    expect(p.link()!.getAttribute('href')).toBe('/api/markets/m1/client-file/zip');
  });

  it('has nothing to download when nothing is kept', async () => {
    const p = await open({ files: 0, missing: 0, parts: [{ code: 'TESTS', items: [] }] });
    expect(p.text()).toContain('Aucun fichier à donner pour le moment.');
    expect(p.link()).toBeNull();
  });
});
