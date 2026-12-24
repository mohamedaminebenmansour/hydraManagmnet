import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideHttpClient } from '@angular/common/http';
import { TestBed } from '@angular/core/testing';
import { MessageService } from 'primeng/api';
import { AskService } from '@app/shared/ui/ask.service';
import { PhonesComponent } from './phones.component';

const phone = (id: string, state: string) => ({ id, personName: 'MO-A', name: 'Samsung', since: '2026-12-01T08:00:00Z', lastSeen: '2026-12-24T08:00:00Z', state });

const setting = { signedInDays: 30, voiceSeconds: 60, photosOnWifi: false, reminderHour: 18 };

describe('PhonesComponent (T128)', () => {
  function open(answer: boolean) {
    TestBed.configureTestingModule({
      imports: [PhonesComponent],
      providers: [provideHttpClient(), provideHttpClientTesting(), MessageService, { provide: AskService, useValue: { ask: async () => answer } }],
    });
    const page = TestBed.createComponent(PhonesComponent), http = TestBed.inject(HttpTestingController);
    http.expectOne('/api/phones').flush({ setting, items: [phone('a', 'ON'), phone('b', 'STOPPED')] });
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

  it('changes one setting and keeps the others', () => {
    const { page, http } = open(false);
    const wifi = (page.nativeElement as HTMLElement).querySelector<HTMLSelectElement>('#ph-wifi')!;
    wifi.value = 'wifi';
    wifi.dispatchEvent(new Event('change'));
    const sent = http.expectOne('/api/phones/setting');
    expect(sent.request.body).toEqual({ ...setting, photosOnWifi: true });
    sent.flush({ setting: sent.request.body, items: [] });
  });

  it('stops nothing when the person answers no', async () => {
    const { page, http, buttons } = open(false);
    buttons[0].click();
    await page.whenStable();
    http.verify();
  });
});
