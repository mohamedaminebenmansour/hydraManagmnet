import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideHttpClient } from '@angular/common/http';
import { TestBed } from '@angular/core/testing';
import { MessageService } from 'primeng/api';
import { AskService } from '@app/shared/ui/ask.service';
import { PhonesComponent } from './phones.component';

const phone = (id: string, state: string, quiet = false) => ({ id, personName: 'MO-A', name: 'Samsung', since: '2026-12-01T08:00:00Z', lastSeen: '2026-12-24T08:00:00Z', state, quiet });

const setting = { signedInDays: 30, voiceSeconds: 60, photosOnWifi: false, reminderHour: 18 };

describe('PhonesComponent (T128)', () => {
  function open(answer: boolean) {
    TestBed.configureTestingModule({
      imports: [PhonesComponent],
      providers: [provideHttpClient(), provideHttpClientTesting(), MessageService, { provide: AskService, useValue: { ask: async () => answer } }],
    });
    const page = TestBed.createComponent(PhonesComponent), http = TestBed.inject(HttpTestingController);
    http.expectOne('/api/phones').flush({ setting, silentDays: 2, items: [phone('a', 'ON'), phone('b', 'STOPPED')], people: [{ id: 'p1', name: 'MO-B' }] });
    page.detectChanges();
    const buttons = Array.from((page.nativeElement as HTMLElement).querySelectorAll('button')).filter(b => b.textContent?.includes('Arrêter'));
    return { page, http, buttons };
  }

  it('offers to stop only a phone that is not stopped, and asks before', async () => {
    const { page, http, buttons } = open(true);
    expect(buttons.length).toBe(1);
    buttons[0].click();
    await page.whenStable();
    http.expectOne('/api/phones/a/stop').flush(null);
    http.expectOne('/api/phones').flush({ setting, items: [] });
    http.verify();
  });

  it('connects the phone of the person that was chosen', () => {
    const { page, http } = open(true);
    const el = page.nativeElement as HTMLElement;
    const button = () => Array.from(el.querySelectorAll('button')).find(b => b.textContent?.includes('Connecter un téléphone'))!;
    expect(button().disabled).withContext('nobody chosen').toBeTrue();
    el.querySelector<HTMLInputElement>('#ph-who')!.click();
    page.detectChanges();
    el.querySelector<HTMLElement>('#ph-who-0')!.click();
    page.detectChanges();
    button().click();
    const sent = http.expectOne('/api/phones/codes');
    expect(sent.request.body).toEqual({ person: 'p1' });
    sent.flush({ personName: 'MO-B', code: '4827 1935', rows: ['01', '10'], until: new Date(Date.now() + 600000).toISOString() });
    page.detectChanges();
    expect(el.textContent).toContain('4827 1935');
    expect(el.querySelector('hydra-qr path')!.getAttribute('d')).toBe('M1 0h1v1h-1zM0 1h1v1h-1z');
  });

  it('T210: the site reads a name, or « Le bureau »', () => {
    const { page, http } = open(false);
    const choice = (page.nativeElement as HTMLElement).querySelector<HTMLSelectElement>('#ph-names')!;
    expect(choice.value).toBe('name');
    choice.value = 'office';
    choice.dispatchEvent(new Event('change'));
    const sent = http.expectOne('/api/phones/names');
    expect(sent.request.body).toEqual({ sayWho: false });
    sent.flush({ setting, silentDays: 2, sayWho: false, items: [], people: [] });
    page.detectChanges();
    expect(choice.value).toBe('office');
  });

  it('changes one setting and keeps the others', () => {
    const { page, http } = open(false);
    const wifi = (page.nativeElement as HTMLElement).querySelector<HTMLSelectElement>('#ph-wifi')!;
    wifi.value = 'wifi';
    wifi.dispatchEvent(new Event('change'));
    const sent = http.expectOne('/api/phones/setting');
    expect(sent.request.body).toEqual({ ...setting, photosOnWifi: true });
    sent.flush({ setting: sent.request.body, items: [] });
  });

  it('says which phone gives no more news, and saves when to tell the office (T146)', () => {
    const { page, http } = open(false);
    const el = page.nativeElement as HTMLElement, after = el.querySelector<HTMLSelectElement>('#ph-silent')!;
    expect(after.value).toBe('2');
    expect(el.textContent).not.toContain('Sans nouvelles');
    after.value = '';
    after.dispatchEvent(new Event('change'));
    const sent = http.expectOne('/api/phones/silence');
    expect(sent.request.body).toEqual({ days: null });
    sent.flush({ setting, silentDays: null, items: [phone('a', 'ON', true)], people: [] });
    page.detectChanges();
    expect(el.querySelector('li')!.textContent).toContain('Sans nouvelles');
    expect(el.querySelector('li')!.textContent).not.toContain('Connecté');
    expect(el.textContent).toContain('appelez la personne');
  });

  it('stops nothing when the person answers no', async () => {
    const { page, http, buttons } = open(false);
    buttons[0].click();
    await page.whenStable();
    http.verify();
  });
});
