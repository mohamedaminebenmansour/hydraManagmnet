import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideZoneChangeDetection } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { MessageService } from 'primeng/api';
import { typeKeys } from '@app/shared/forms/type-keys.testing';
import { CountDialogComponent } from './count-dialog.component';

/** T333: 2,5 pieces were counted as 25. Invented data only. */
describe('Numbers of a count of the box (T333)', () => {
  it('a number of pieces with a comma is said, and the count is not saved', async () => {
    TestBed.configureTestingModule({ providers: [provideZoneChangeDetection(), provideHttpClient(), provideHttpClientTesting(), { provide: MessageService, useValue: { add: () => undefined } }] });
    const f = TestBed.createComponent(CountDialogComponent);
    f.componentRef.setInput('potId', 'c1');
    f.componentRef.setInput('visible', true);
    f.detectChanges(); await f.whenStable(); f.detectChanges();
    const c = f.componentInstance;
    const [first, second] = c.denominations.map(d => document.getElementById('cnt-' + d) as HTMLInputElement);
    typeKeys(second, '4', () => f.detectChanges());
    const four = c.total();
    typeKeys(first, '2,5', () => f.detectChanges());
    expect(c.total()).withContext('no total while a box is wrong').toBeNull();
    c.save();
    TestBed.inject(HttpTestingController).expectNone(() => true);
    typeKeys(first, '', () => f.detectChanges());
    first.value = ''; first.dispatchEvent(new Event('input')); f.detectChanges();
    expect(c.total()).toBe(four);
    f.destroy();
  });
});
