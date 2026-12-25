import { Injectable, inject } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { YES, canPush, silence } from './push-start';
import { MyPush, NoticeService } from './services/notice.service';

/** iphone: Safari gives the notices only to HYDRA installed on the home screen. refused: the person said no to the browser. */
export type PushState = 'ask' | 'on' | 'refused' | 'iphone' | 'cannot';

/** T184: this browser and its service of notices. The yes is of one person: `hydra.push` holds his id. */
@Injectable({ providedIn: 'root' })
export class PushDevice {
  private readonly api = inject(NoticeService);

  state(person: string): PushState {
    if (!canPush()) return /iPhone|iPad/.test(navigator.userAgent) ? 'iphone' : 'cannot';
    if (Notification.permission === 'denied') return 'refused';
    return Notification.permission === 'granted' && localStorage.getItem(YES) === person ? 'on' : 'ask';
  }

  /** After the press: the browser asks its own question the first time. null: the person said no. */
  async yes(person: string, key: string): Promise<MyPush | null> {
    if (await Notification.requestPermission() !== 'granted') return null;
    const answer = await this.tell(key, localStorage.getItem(YES) === person);
    localStorage.setItem(YES, person);
    return answer;
  }

  /** The line of the server that is this browser. */
  async here(): Promise<string | null> {
    const s = await this.known();
    return s ? (await firstValueFrom(this.api.pushHere(s.endpoint))).device : null;
  }

  async no(device: string): Promise<MyPush> {
    const mine = await this.here() === device, left = await firstValueFrom(this.api.pushNo(device));
    if (mine) {
      await this.here();                             // the line has done its work
      await this.forget();
    }
    return left;
  }

  /** The same person is back: told again without a press. Another person: this browser forgets the one before. Never an error on the screen. */
  async resume(person: string): Promise<void> {
    try {
      if (localStorage.getItem(YES) !== person) { await silence(); return; }
      const s = await this.known(), here = s && await firstValueFrom(this.api.pushHere(s.endpoint));
      if (here?.device) return;
      if (here?.stopped) { await this.forget(); return; }
      const mine = await firstValueFrom(this.api.push());
      if (mine.key) await this.tell(mine.key, true);
    } catch { /* tried again at the next visit */ }
  }

  private async forget(): Promise<void> {
    localStorage.removeItem(YES);
    await silence();
  }

  private async known(): Promise<PushSubscription | null> {
    return (await (await navigator.serviceWorker.getRegistration())?.pushManager.getSubscription()) ?? null;
  }

  /** keep: the address already there is of this person. Another person, or another key of the server: a new one. */
  private async tell(key: string, keep: boolean): Promise<MyPush> {
    const box = (await navigator.serviceWorker.ready).pushManager;
    let s = await box.getSubscription();
    if (s && !(keep && sameKey(s.options.applicationServerKey, key))) { await s.unsubscribe(); s = null; }
    s ??= await box.subscribe({ userVisibleOnly: true, applicationServerKey: key });
    const j = s.toJSON();
    return firstValueFrom(this.api.pushYes({ endpoint: s.endpoint, p256dh: j.keys?.['p256dh'] ?? '', auth: j.keys?.['auth'] ?? '' }));
  }
}

function sameKey(had: ArrayBuffer | null, key: string): boolean {
  if (!had) return false;
  return btoa(String.fromCharCode(...new Uint8Array(had))).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '') === key;
}
