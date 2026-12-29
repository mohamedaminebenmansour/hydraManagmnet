import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideZoneChangeDetection } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { MessageService } from 'primeng/api';
import { AuthService } from '@app/core/auth.service';
import { ControlsComponent } from './controls.component';

/** T346: a field that does nothing is not shown. */
describe('Réglages: each setting does what it says (T346)', () => {
  it('« À partir de (TND) » is shown only for a control that finds an amount', () => {
    TestBed.configureTestingModule({ providers: [provideZoneChangeDetection(), provideRouter([]), provideHttpClient(), provideHttpClientTesting(), MessageService,
      { provide: AuthService, useValue: { can: () => true, me: () => null } }] });
    const f = TestBed.createComponent(ControlsComponent), http = TestBed.inject(HttpTestingController);
    f.detectChanges();
    const control = (code: string, hasAmount: boolean) => ({ code, group: 'ORDER', label: code, mode: 'WARN', fromAmount: 0, limit: null, unit: null, changed: false, hasAmount });
    http.match(() => true).forEach(r => r.flush(r.request.url.endsWith('/controls') ? { controls: [control('WITH', true), control('WITHOUT', false)], tests: [], clauses: [], orderNumber: { pattern: '', example: '', choices: [] } } : { items: [], total: 0 }));
    f.detectChanges();
    const fields = Array.from((f.nativeElement as HTMLElement).querySelectorAll('label')).filter(l => l.textContent!.includes('À partir de'));
    expect(fields.length).toBe(1);
    f.destroy();
  });
});
