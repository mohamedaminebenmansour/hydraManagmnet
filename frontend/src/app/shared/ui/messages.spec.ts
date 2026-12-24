import { signal } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { Component } from '@angular/core';
import { provideRouter, Router } from '@angular/router';
import { MessageService } from 'primeng/api';
import { AppComponent } from '../../app.component';
import { appConfig } from '../../app.config';
import { Messages } from './messages.service';
import { PanelComponent } from './panel.component';

@Component({ template: '' })
class EmptyPage {}

@Component({ imports: [PanelComponent], template: `<hydra-panel title="Payer" [(open)]="open"><p>Saisie</p></hydra-panel>` })
class WithPanel { readonly open = signal(true); }

/** T132: an error stays; what worked leaves by itself. */
describe('Messages (T132)', () => {
  const REFUSED = { severity: 'error', summary: 'Paiement refusé', detail: 'Caisse vide' };
  let messages: MessageService, app: ComponentFixture<AppComponent>;
  const pause = (ms: number) => new Promise(r => setTimeout(r, ms));
  /** What the person reads now, after the leaving movement. */
  const seen = async (ms = 700) => {
    app.detectChanges();
    await pause(ms);
    app.detectChanges();
    return Array.from((app.nativeElement as HTMLElement).querySelectorAll('.p-toast-summary')).map(e => e.textContent!.trim());
  };
  /** The time that passed, without waiting for it. */
  const later = (ms: number) => { const now = Date.now(); spyOn(Date, 'now').and.returnValue(now + ms); };

  beforeEach(() => {
    TestBed.configureTestingModule({ imports: [AppComponent], providers: [{ provide: MessageService, useExisting: Messages },
      provideRouter([{ path: 'a', component: EmptyPage }, { path: 'b', component: EmptyPage }])] });
    messages = TestBed.inject(MessageService);
    app = TestBed.createComponent(AppComponent);
    app.autoDetectChanges();
  });

  it('the application uses it', () => {
    expect(JSON.stringify(appConfig.providers.map(p => (p as { useExisting?: { name: string } })?.useExisting === Messages))).toContain('true');
  });

  it('an error is still there after the time of PrimeNG, and after the short life a page asked for', async () => {
    messages.add({ ...REFUSED, life: 100 });
    expect(await seen(3_600)).toEqual(['Paiement refusé']);
    (app.nativeElement as HTMLElement).querySelector<HTMLButtonElement>('.p-toast-close-button')!.click();
    expect(await seen()).toEqual([]);
  });

  it('the same error twice is one message, and another error stays beside it', async () => {
    messages.add(REFUSED);
    messages.add({ ...REFUSED, summary: 'Papier refusé' });
    await seen();
    messages.add(REFUSED);
    expect(await seen()).toEqual(['Papier refusé', 'Paiement refusé']);
  });

  it('the act that works takes the error away; a success said with an error does not', async () => {
    messages.add(REFUSED);
    messages.add({ severity: 'success', summary: '3 payés' });
    expect(await seen()).toEqual(['Paiement refusé', '3 payés']);
    later(2_000);
    messages.add({ severity: 'success', summary: 'Payé' });
    expect(await seen()).toEqual(['Payé']);
  });

  it('another page takes away an error already read, not a new one, and not when only the filters change', async () => {
    const router = TestBed.inject(Router);
    await router.navigateByUrl('/a');
    messages.add(REFUSED);
    await router.navigateByUrl('/b');
    expect(await seen()).withContext('new').toEqual(['Paiement refusé']);
    later(7_000);
    await router.navigateByUrl('/b?etat=retard');
    expect(await seen()).withContext('filters').toEqual(['Paiement refusé']);
    await router.navigateByUrl('/a');
    expect(await seen()).withContext('read').toEqual([]);
  });

  it('with a window open the error is said inside it, and a new one is not lost when it closes', async () => {
    const f = TestBed.createComponent(WithPanel);
    f.detectChanges();
    messages.add(REFUSED);
    f.detectChanges();
    const inside = () => (f.nativeElement as HTMLElement).querySelector('dialog [role=alert]')?.textContent ?? '';
    expect(inside()).toContain('Paiement refusé');
    expect(inside()).toContain('Caisse vide');
    expect(await seen()).toEqual([]);
    f.componentInstance.open.set(false);
    f.detectChanges();
    expect(await seen()).toEqual(['Paiement refusé']);
  });

  it('a window closed after its error was read, or after the act worked, leaves nothing behind', async () => {
    const f = TestBed.createComponent(WithPanel);
    f.detectChanges();
    messages.add(REFUSED);
    later(2_000);
    messages.add({ severity: 'success', summary: 'Payé' });
    f.componentInstance.open.set(false);
    f.detectChanges();
    expect(await seen()).toEqual(['Payé']);
  });
});
