import { HttpErrorResponse } from '@angular/common/http';
import { ComponentRef } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { ActivatedRoute, provideRouter } from '@angular/router';
import { MessageService } from 'primeng/api';
import { of, throwError } from 'rxjs';
import { AuthService } from '@app/core/auth.service';
import { TicketService } from '@app/core/services/ticket.service';
import { AskService } from '@app/shared/ui/ask.service';
import { TicketDetailComponent } from './ticket-detail.component';
import { TicketResolveComponent } from './ticket-resolve.component';

const T = { id: 't1', title: 'Fuite DN110', status: 'IN_PROGRESS', type: 'RESERVE', createdAt: '2026-12-24T08:00:00Z', projectName: 'Chantier A', ouvrageName: null, dueAt: null };
const cut = () => throwError(() => new HttpErrorResponse({ status: 0, error: { message: 'Pas de connexion internet.' } }));

describe('One signalement (T131)', () => {
  let api: jasmine.SpyObj<TicketService>;
  beforeEach(() => {
    api = jasmine.createSpyObj<TicketService>('TicketService', ['get', 'actions', 'timeline', 'photos', 'cancel', 'resolve', 'addPhoto', 'addFile', 'deletePhoto', 'comment']);
    api.get.and.returnValue(of(T as any));
    api.actions.and.returnValue(of(['RESOLVE', 'CANCEL', 'ADD_PHOTO']));
    api.timeline.and.returnValue(of([]));
    api.photos.and.returnValue(of([]));
    TestBed.configureTestingModule({ providers: [provideRouter([]), MessageService, { provide: TicketService, useValue: api },
      { provide: AuthService, useValue: { can: () => true, me: () => null } }, { provide: ActivatedRoute, useValue: { snapshot: { paramMap: new Map([['id', 't1']]) } } }] });
  });

  const page = () => { const f = TestBed.createComponent(TicketDetailComponent); f.detectChanges(); return f; };
  const words = (f: ComponentFixture<unknown>) => (f.nativeElement as HTMLElement).textContent ?? '';

  it('shows one button for the next action, and no line without a value', () => {
    const f = page();
    const main = Array.from((f.nativeElement as HTMLElement).querySelectorAll('.actions button.main'));
    expect(main.map(b => b.textContent?.trim())).toEqual(['Marquer résolu']);
    expect(words(f)).toContain('Chantier A');
    expect(words(f)).not.toContain('Ouvrage');
  });

  it('« Confier à… » gives it in two touches, only when the server says so (T336)', () => {
    expect(words(page())).not.toContain('Confier à…');
    const taken = { ...T, assignedToId: 'u2', assignedToName: 'MO-B' };
    api.actions.and.returnValue(of(['ASSIGN', 'ADD_PHOTO']));
    api.people = jasmine.createSpy().and.returnValue(of([{ id: 'u2', name: 'MO-B', role: 'Conducteur' }]));
    api.give = jasmine.createSpy().and.returnValue(of(taken as any));
    const f = page(), touch = (word: string) => { Array.from(document.querySelectorAll('button')).find(b => b.textContent!.includes(word))!.click(); f.detectChanges(); };
    touch('Confier à…');
    api.get.and.returnValue(of(taken as any));
    touch('MO-B');
    expect(api.give).toHaveBeenCalledOnceWith('t1', 'u2');
    expect(f.nativeElement.querySelector('dl').textContent).toContain('MO-B');
    f.destroy();
  });

  it('plays the voice said on the phone, beside the photos (T129)', () => {
    api.photos.and.returnValue(of([{ id: 'v1', phase: 'VOICE', downloadUrl: '/voix.m4a' } as any]));
    const el = page().nativeElement as HTMLElement;
    expect(el.querySelector('audio')?.getAttribute('src')).toBe('/voix.m4a');
    expect(el.querySelector('img')).toBeNull();
  });

  it('says that the page could not be loaded, with a second try', () => {
    api.get.and.returnValue(cut());
    const f = page();
    expect(words(f)).toContain('Pas de connexion internet.');
    api.get.and.returnValue(of(T as any));
    (f.nativeElement as HTMLElement).querySelector<HTMLButtonElement>('hydra-error button')!.click();
    f.detectChanges();
    expect(words(f)).toContain('Fuite DN110');
  });

  it('asks why before it cancels, with the length the server wants, and keeps the reason when the network is lost', async () => {
    const asker = TestBed.inject(AskService), f = page();
    api.cancel.and.returnValue(cut());
    const asked = f.componentInstance.doAction('CANCEL');
    expect(asker.question()?.min).toBe(5);
    asker.reason.set('Doublon du matin');
    asker.reply(true);
    await asked;
    await f.whenStable();
    expect(api.cancel).toHaveBeenCalledOnceWith('t1', 'Doublon du matin');
    expect(asker.question()).not.toBeNull();
    expect(asker.reason()).toBe('Doublon du matin');
  });
});

describe('« Marquer résolu » (T131)', () => {
  let api: jasmine.SpyObj<TicketService>, f: ComponentFixture<TicketResolveComponent>, ref: ComponentRef<TicketResolveComponent>;
  const send = async () => { await (f.componentInstance as unknown as { send(): Promise<void> }).send(); f.detectChanges(); };
  const inside = () => f.componentInstance as unknown as { files: { set(x: File[]): void; (): File[] }; note: { set(x: string): void } };
  beforeEach(() => {
    api = jasmine.createSpyObj<TicketService>('TicketService', ['resolve', 'addPhoto', 'addFile']);
    TestBed.configureTestingModule({ providers: [MessageService, { provide: TicketService, useValue: api }] });
    f = TestBed.createComponent(TicketResolveComponent);
    ref = f.componentRef;
    ref.setInput('ticket', T);
    ref.setInput('open', true);
    f.detectChanges();
  });

  it('a réserve without a photo after the work is not sent, and says why', async () => {
    inside().note.set('Joint remplacé');
    await send();
    expect(api.resolve).not.toHaveBeenCalled();
    expect(f.nativeElement.textContent).toContain('Ajoutez au moins une photo après travaux.');
  });

  it('after a cut, a second press does not send the same photo again', async () => {
    inside().note.set('Joint remplacé');
    inside().files.set([new File(['x'], 'a.jpg', { type: 'image/jpeg' })]);
    api.addPhoto.and.returnValue(of({} as any));
    api.resolve.and.returnValue(cut());
    await send();
    expect(f.nativeElement.textContent).toContain('Pas de connexion internet.');
    api.resolve.and.returnValue(of(T as any));
    await send();
    expect(api.addPhoto).toHaveBeenCalledTimes(1);
    expect(api.resolve).toHaveBeenCalledTimes(2);
    expect(f.componentInstance.open()).toBeFalse();
  });
});
