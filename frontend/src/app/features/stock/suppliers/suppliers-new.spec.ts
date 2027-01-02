import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideZoneChangeDetection } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { MessageService } from 'primeng/api';
import { of } from 'rxjs';
import { PartyService } from '@app/core/services/party.service';
import { SuppliersComponent } from './suppliers.component';

describe('T437 « Nouveau fournisseur » on « Nos fournisseurs »', () => {
  const page = (creates: boolean, made = jasmine.createSpy().and.returnValue(of({ id: 's9', name: 'FOUR-9' }))) => {
    TestBed.configureTestingModule({ providers: [provideZoneChangeDetection(), provideRouter([]), provideHttpClient(), provideHttpClientTesting(), MessageService,
      { provide: PartyService, useValue: { rights: () => of({ creates, manages: false }), checkDuplicates: () => of([]), createParty: made } }] });
    const f = TestBed.createComponent(SuppliersComponent);
    f.detectChanges();
    TestBed.inject(HttpTestingController).match(() => true);
    return { f, made, el: f.nativeElement as HTMLElement, button: (words: string) => Array.from((f.nativeElement as HTMLElement).querySelectorAll('button')).find(b => b.textContent!.trim() === words) };
  };

  it('makes it with its name only, and says where it went', () => {
    const { f, made, el, button } = page(true);
    button('Nouveau fournisseur')!.click(); f.detectChanges();
    const name = el.querySelector<HTMLInputElement>('#supplier-name')!;
    name.value = 'FOUR-9'; name.dispatchEvent(new Event('input')); f.detectChanges();
    button('Créer')!.click(); f.detectChanges();
    expect(made.calls.mostRecent().args[0]).toEqual(jasmine.objectContaining({ name: 'FOUR-9', type: 'SUPPLIER' }));
    expect(el.querySelector('[role=status]')!.textContent).toContain('FOUR-9 est créé');
  });

  it('is not there without the right', () => expect(page(false).button('Nouveau fournisseur')).toBeUndefined());
});
