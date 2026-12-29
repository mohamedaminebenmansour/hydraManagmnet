import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideZoneChangeDetection } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { MessageService } from 'primeng/api';
import { UserCreateDialogComponent } from './user-create-dialog.component';

describe('« Nouvel utilisateur »', () => {
  it('a new person: the phone and the « Fonction » typed are sent (T308)', () => {
    TestBed.configureTestingModule({ providers: [provideZoneChangeDetection(), provideRouter([]), provideHttpClient(), provideHttpClientTesting(), MessageService] });
    const x = TestBed.createComponent(UserCreateDialogComponent);
    const http = TestBed.inject(HttpTestingController);
    http.expectOne(r => r.url.includes('mail')).flush({ enabled: false });
    Object.assign(x.componentInstance, { fullName: 'P-9', email: 'p9@soc-a.test', phone: ' +216 00 000 000 ', jobTitle: 'Conducteur' });
    x.componentInstance.toggleRole('CHEF_CHANTIER');
    x.componentInstance.submit();
    const sent = http.expectOne('/api/users');
    expect(sent.request.body).toEqual(jasmine.objectContaining({ phone: '+216 00 000 000', jobTitle: 'Conducteur' }));
    sent.flush({ id: 'u', fullName: 'P-9', email: 'p9@soc-a.test' });
  });
});
