import { signal } from '@angular/core';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { MessageService } from 'primeng/api';
import { AuthService } from '@app/core/auth.service';
import { PushDevice } from '@app/core/push-device';
import { YES } from '@app/core/push-start';
import { MyPush } from '@app/core/services/notice.service';
import { PushChoiceComponent } from './push-choice.component';

const KEY = 'BAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA';
const bytes = (k: string): ArrayBuffer => Uint8Array.from(atob(k.replace(/-/g, '+').replace(/_/g, '/') + '='), c => c.charCodeAt(0)).buffer;

/** A false browser: one service of notices, its answer to the question, and the address it holds. */
class FalseBrowser {
  sub: { endpoint: string; key: string } | null = null;
  made = 0;
  constructor(public permission: NotificationPermission, private readonly answer: NotificationPermission = 'granted') {
    const push = {
      getSubscription: async () => this.sub && this.wrap(this.sub),
      subscribe: async (o: { applicationServerKey: string }) => { this.sub = { endpoint: 'https://fcm.googleapis.com/' + ++this.made, key: o.applicationServerKey }; return this.wrap(this.sub); },
    };
    spyOnProperty(navigator, 'serviceWorker').and.returnValue({ ready: Promise.resolve({ pushManager: push }), getRegistration: async () => ({ pushManager: push }) } as unknown as ServiceWorkerContainer);
    spyOnProperty(Notification, 'permission').and.callFake(() => this.permission);
    spyOn(Notification, 'requestPermission').and.callFake(async () => (this.permission = this.answer));
  }
  private wrap(s: { endpoint: string; key: string }) {
    return { endpoint: s.endpoint, options: { applicationServerKey: bytes(s.key) }, toJSON: () => ({ keys: { p256dh: 'p', auth: 'a' } }), unsubscribe: async () => { this.sub = null; return true; } };
  }
}

describe('PushChoiceComponent (T184)', () => {
  const off: MyPush = { ready: true, key: KEY, companyOn: true, from: '07:00:00', to: '19:00:00', sunday: false, devices: [] };
  const on: MyPush = { ...off, devices: [{ id: 'd1', name: 'Chrome sur Android', since: '2026-12-25T08:00:00Z', toldAt: null }] };
  let http: HttpTestingController;
  const settle = async () => { for (let i = 0; i < 12; i++) await Promise.resolve(); };

  beforeEach(() => {
    localStorage.removeItem(YES);
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting(), MessageService, { provide: AuthService, useValue: { me: signal({ id: 'u1' }) } }] });
    http = TestBed.inject(HttpTestingController);
  });
  afterEach(() => { http.verify(); localStorage.removeItem(YES); });

  async function open(m: MyPush) {
    const f = TestBed.createComponent(PushChoiceComponent), root = f.nativeElement as HTMLElement;
    http.expectOne('/api/notices/push').flush(m);
    await settle();
    f.detectChanges();
    const press = async (label: string) => { Array.from(root.querySelectorAll('button')).find(b => b.textContent!.includes(label))!.click(); await settle(); f.detectChanges(); };
    return { f, root, press };
  }

  it('one press: the browser asks, the server knows this device, and it is said', async () => {
    const b = new FalseBrowser('default'), { f, root, press } = await open(off);
    expect(root.textContent).toContain('De 07:00 à 19:00, sauf le dimanche');
    await press('Oui, me prévenir ici');
    http.expectOne(r => r.method === 'POST' && r.url === '/api/notices/push/devices').flush(on);
    await settle();
    http.expectOne('/api/notices/push/here').flush({ device: 'd1', stopped: false });
    await settle();
    f.detectChanges();
    expect(root.textContent).toContain('Activé ici');
    expect(root.textContent).toContain('Chrome sur Android');
    expect(root.textContent).not.toContain('Oui, me prévenir');
    expect([b.made, localStorage.getItem(YES)]).toEqual([1, 'u1']);
  });

  it('the person says no to the browser: nothing is sent, and the page says how to change', async () => {
    new FalseBrowser('default', 'denied');
    const { root, press } = await open(off);
    await press('Oui, me prévenir ici');
    expect(root.textContent).toContain('Le navigateur bloque les notifications');
  });

  it('says what stops it: the server, the company', async () => {
    new FalseBrowser('default');
    expect((await open({ ...off, ready: false })).root.textContent).toContain('Pas encore réglé sur ce serveur');
    expect((await open({ ...off, companyOn: false })).root.textContent).toContain('Votre société a arrêté');
  });

  it('comes back by itself for the same person, never for another, never after « Retirer »', async () => {
    const b = new FalseBrowser('granted'), device = TestBed.inject(PushDevice);
    localStorage.setItem(YES, 'u1');
    void device.resume('u1');                                                    // signed out, signed in again
    await settle();
    http.expectOne('/api/notices/push').flush(off);
    await settle();
    http.expectOne('/api/notices/push/devices').flush(on);
    await settle();
    expect(b.made).toBe(1);
    void device.resume('u1');                                                    // the next opening
    await settle();
    http.expectOne('/api/notices/push/here').flush({ device: 'd1', stopped: false });
    await settle();
    void device.resume('u2');                                                    // somebody else signs in here
    await settle();
    expect(b.sub).toBeNull();
    b.sub = { endpoint: 'https://fcm.googleapis.com/9', key: KEY };
    void device.resume('u1');                                                    // removed from another device
    await settle();
    http.expectOne('/api/notices/push/here').flush({ device: null, stopped: true });
    await settle();
    expect([b.sub, localStorage.getItem(YES)]).toEqual([null, null]);
  });
});
