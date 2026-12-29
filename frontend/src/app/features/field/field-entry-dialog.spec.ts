import { provideZoneChangeDetection } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';
import { MessageService } from 'primeng/api';
import { AuthService } from '@app/core/auth.service';
import { apiInterceptor } from '@app/core/api.interceptor';
import { FieldEntryDialogComponent } from './field-entry-dialog.component';

describe('« Nouvelle saisie » on a phone (T127)', () => {
  it('says what is missing when it is pressed, keeps everything after a cut and sends the same id', async () => {
    TestBed.configureTestingModule({ providers: [provideZoneChangeDetection(), provideHttpClient(withInterceptors([apiInterceptor])), provideHttpClientTesting(), provideRouter([]), MessageService,
      { provide: AuthService, useValue: { can: (p: string) => p === 'FIELD_CREATE', me: () => null } }] });
    const f = TestBed.createComponent(FieldEntryDialogComponent), c = f.componentInstance, http = TestBed.inject(HttpTestingController);
    f.componentRef.setInput('startWith', 'CASH');
    f.componentRef.setInput('visible', true);
    f.detectChanges();
    http.expectOne(r => r.url.includes('/projects')).flush([{ id: 'p1', label: 'PRJ-A' }]);
    f.detectChanges();
    expect(f.nativeElement.querySelector('h2').textContent).toBe('Bon de caisse');
    c.save();
    f.detectChanges();
    expect(f.nativeElement.querySelector('[role=alert]').textContent).toContain('Ajoutez une photo ou une note.');
    const more = f.nativeElement.querySelector('details') as HTMLDetailsElement;
    expect(more.open).withContext('nothing to type in the usual case (T390)').toBeFalse();
    expect(more.querySelectorAll('#fe-t, #fe-r, #fe-n').length).withContext('number, supplier and note together').toBe(3);
    c.hour.set('');
    c.save();
    f.detectChanges();
    expect(more.open).withContext('what is missing is never hidden').toBeTrue();
    c.hour.set('07:00');
    c.amount.set(45.5);
    const ids: string[] = [];
    for (let i = 0; i < 2; i++) {
      c.save();
      const r = http.expectOne(x => x.method === 'POST'), body = r.request.body as FormData;
      const part = body.get('entry') as Blob;
      const sent = JSON.parse(await part.text());
      expect(sent.amount).toBe(45.5);
      ids.push(sent.id);
      r.error(new ProgressEvent('error'));
      f.detectChanges();
      expect(f.nativeElement.querySelector('[role=alert]').textContent).toContain('Pas de connexion internet');
    }
    expect(ids[0]).toBe(ids[1]);
    f.componentRef.setInput('visible', false);
    f.detectChanges();
  });
});
