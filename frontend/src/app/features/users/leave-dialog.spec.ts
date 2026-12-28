import { provideZoneChangeDetection } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideNoopAnimations } from '@angular/platform-browser/animations';
import { provideRouter } from '@angular/router';
import { MessageService } from 'primeng/api';
import { UserDto } from '@app/core/models/user.model';
import { LeaveDialogComponent } from './leave-dialog.component';

describe('Closing an account (T37 A11)', () => {
  const person: UserDto = { id: 'u1', email: 'a@hydra.test', fullName: 'MO-A', isOwner: false, isActive: true, roleCodes: [], roleLabels: [] };

  async function open(held: object[]) {
    TestBed.configureTestingModule({
      imports: [LeaveDialogComponent],
      providers: [provideZoneChangeDetection(), provideHttpClient(), provideHttpClientTesting(), provideRouter([]), provideNoopAnimations(), MessageService],
    });
    const f = TestBed.createComponent(LeaveDialogComponent);
    const http = TestBed.inject(HttpTestingController);
    f.componentRef.setInput('person', person);
    f.detectChanges();
    http.expectOne('/api/users/u1/held').flush(held);
    f.detectChanges();
    await f.whenStable();
    f.detectChanges();
    const button = (label: string) => Array.from(document.querySelectorAll('button')).find(b => b.textContent?.includes(label));
    return { f, http, button };
  }

  it('says what the person still holds, and cuts the access only when asked', async () => {
    const { f, http, button } = await open([{ kind: 'BOX', potId: 'c1', partyId: null, text: 'Caisse PRJ-A : 400,000 TND' }]);
    let left: UserDto | undefined;
    f.componentInstance.left.subscribe(u => (left = u));
    expect(document.body.textContent).toContain('400,000 TND');
    expect(document.querySelector('a[href="/tresorerie/caisses/c1"]')).not.toBeNull();
    button('Couper l\'accès maintenant')!.click();
    const sent = http.expectOne('/api/users/u1/deactivate');
    expect(sent.request.body).toEqual({ cutNow: true });
    sent.flush(null);
    expect(left?.isActive).toBeFalse();
    f.destroy();
  });

  it('counts the work that waits for the person, and the gérant gives it (T336)', async () => {
    const { f, http, button } = await open([]);
    const people = [{ id: 'u2', name: 'MO-B', role: 'Chef de projet', takes: 3 }];
    http.expectOne('/api/work-left/u1').flush({ tickets: 1, steps: 2, gives: true, people });
    f.detectChanges();
    expect(document.body.textContent).toContain('1 signalement ouvert et 2 validations attendent cette personne.');
    button('Confier')!.click();
    const sent = http.expectOne('/api/work-left/u1/give');
    expect(sent.request.body).toEqual({ toUserId: 'u2' });
    sent.flush({ tickets: 0, steps: 0, gives: true, people: [] });
    f.detectChanges();
    expect(document.body.textContent).toContain('Tout son travail est confié.');
    f.destroy();
  });

  it('who holds nothing leaves in one click', async () => {
    const { f, http, button } = await open([]);
    button('Désactiver')!.click();
    const sent = http.expectOne('/api/users/u1/deactivate');
    expect(sent.request.body).toEqual({ cutNow: false });
    sent.flush(null);
    f.destroy();
  });
});
