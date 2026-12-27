import { Component, provideZoneChangeDetection, signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { MessageService } from 'primeng/api';
import { CompanyFormComponent } from './company-form.component';
import { CompanyPreviewComponent } from './company-preview.component';

@Component({
  imports: [CompanyFormComponent, CompanyPreviewComponent],
  template: `<app-company-preview [edit]="edit()" /><app-company-form [tab]="tab()" [edit]="edit()" (save)="saved = saved + 1" />`,
})
class PageComponent {
  readonly tab = signal('identite');
  readonly edit = signal<Record<string, unknown>>({ pays: 'TN', raisonSociale: 'SOC-A', matriculeFiscal: '', rib: '' });
  saved = 0;
}

/** T212: « Entreprise » in parts. The form writes, the preview reads the same words while the person types. Invented data only. */
describe('CompanyFormComponent (T212)', () => {
  const open = async () => {
    TestBed.configureTestingModule({ imports: [PageComponent], providers: [provideZoneChangeDetection(), MessageService] });
    const f = TestBed.createComponent(PageComponent);
    f.detectChanges();
    await f.whenStable();
    f.detectChanges();
    const el = f.nativeElement as HTMLElement;
    const type = (at: number, value: string) => {
      const i = el.querySelectorAll<HTMLInputElement>('app-company-form input')[at];
      i.value = value;
      i.dispatchEvent(new Event('input'));
      f.detectChanges();
    };
    return { f, el, type, preview: () => el.querySelector('app-company-preview')!.textContent! };
  };

  it('the preview follows what is typed, before anything is saved', async () => {
    const { el, type, preview } = await open();
    const names = Array.from(el.querySelectorAll('app-company-form .field')).filter(x => x.querySelector('input:not([type=checkbox]):not([role])')).map(x => x.querySelector('label')!.textContent!.trim());
    type(names.indexOf('Raison sociale *'), 'SOC-B');
    expect(preview()).toContain('SOC-B');
  });

  it('each tab shows its own fields, and « Enregistrer » asks the page to save', async () => {
    const { f, el } = await open();
    const form = () => el.querySelector('app-company-form')!.textContent!;
    expect(form()).toContain('Matricule fiscal');
    f.componentInstance.tab.set('banque');
    f.detectChanges();
    expect(form()).toContain('RIB');
    expect(form()).not.toContain('Matricule fiscal');
    Array.from(el.querySelectorAll('button')).find(b => b.textContent!.includes('Enregistrer'))!.click();
    expect(f.componentInstance.saved).toBe(1);
  });
});
