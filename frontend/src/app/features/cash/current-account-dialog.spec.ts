import { provideZoneChangeDetection } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideNoopAnimations } from '@angular/platform-browser/animations';
import { MessageService } from 'primeng/api';
import { isBox, potTypeVisual } from '@app/core/models/cash.model';
import { CurrentAccountDialogComponent } from './current-account-dialog.component';

describe('Current account of a partner (T37 A12)', () => {
  it('is not a box: nobody counts it', () => {
    expect(['COMPANY', 'PROJECT', 'BANK', 'CURRENT'].filter(type => isBox({ type }))).toEqual(['COMPANY', 'PROJECT']);
    expect(potTypeVisual('CURRENT').label).toBe('Compte courant');
  });

  it('creates the account with its kind, once', async () => {
    TestBed.configureTestingModule({
      imports: [CurrentAccountDialogComponent],
      providers: [provideZoneChangeDetection(), provideHttpClient(), provideHttpClientTesting(), provideNoopAnimations(), MessageService],
    });
    const f = TestBed.createComponent(CurrentAccountDialogComponent);
    let made = '';
    f.componentInstance.created.subscribe(id => (made = id));
    f.componentRef.setInput('visible', true);
    f.detectChanges();
    await f.whenStable();
    const name = document.querySelector<HTMLInputElement>('#cad-name')!;
    name.value = '  Associé MO-A ';
    name.dispatchEvent(new Event('input'));
    f.detectChanges();
    const add = Array.from(document.querySelectorAll('button')).find(b => b.textContent?.includes('Ajouter'))!;
    add.click();
    add.click();
    const sent = TestBed.inject(HttpTestingController).expectOne('/api/cash/pots/current');
    expect(sent.request.body).toEqual({ name: 'Associé MO-A', of: 'ASSOCIATE' });
    sent.flush({ id: 'c1' });
    expect(made).toBe('c1');
    f.destroy();
  });
});
