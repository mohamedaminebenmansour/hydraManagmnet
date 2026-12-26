import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';

/** T81: the morning e-mail (`docs/modules/platform/mail-du-matin.md`). Hours are « 07:00:00 » from the server. */
export interface NoticeSettings {
  /** False: this server has no e-mail service, nothing leaves. */
  mailReady: boolean;
  dailyOn: boolean;
  dailyAt: string;
  last: LastSending | null;
  /** T61: the Monday report, to the readers chosen among those who may see the company money. */
  mondayOn: boolean;
  readers: { id: string; name: string; chosen: boolean }[];
  lastMonday: LastSending | null;
}
export interface LastSending { day: string; sent: number; failed: number }
export interface NoticeChange { dailyOn: boolean; dailyAt: string; mondayOn: boolean; readers: string[] }
export interface MyNotices { mailReady: boolean; companyOn: boolean; dailyAt: string; daily: boolean }
export interface NoticeLine { text: string; count: number; late: string }
/** subject null: nothing waits, no e-mail would leave. */
export interface NoticeExample { subject: string | null; lines: NoticeLine[] }

/** T184 (`docs/modules/platform/prevenu.md`): a notice on this device. key: what the browser asks for. */
export interface MyPush { ready: boolean; key: string | null; companyOn: boolean; from: string; to: string; sunday: boolean; devices: PushedDevice[] }
export interface PushedDevice { id: string; name: string; since: string; toldAt: string | null }
export interface PushSettings { ready: boolean; on: boolean; from: string; to: string; sunday: boolean; people: number }
export type PushChange = Omit<PushSettings, 'ready' | 'people'>;

@Injectable({ providedIn: 'root' })
export class NoticeService {
  private readonly http = inject(HttpClient);

  settings(): Observable<NoticeSettings> { return this.http.get<NoticeSettings>('/api/notices/settings'); }
  change(c: NoticeChange): Observable<NoticeSettings> { return this.http.put<NoticeSettings>('/api/notices/settings', c); }
  mine(): Observable<MyNotices> { return this.http.get<MyNotices>('/api/notices/mine'); }
  choose(daily: boolean): Observable<MyNotices> { return this.http.put<MyNotices>('/api/notices/mine', { daily }); }
  example(): Observable<NoticeExample> { return this.http.get<NoticeExample>('/api/notices/example'); }
  push(): Observable<MyPush> { return this.http.get<MyPush>('/api/notices/push'); }
  pushYes(b: { endpoint: string; p256dh: string; auth: string }): Observable<MyPush> { return this.http.post<MyPush>('/api/notices/push/devices', b); }
  pushNo(id: string): Observable<MyPush> { return this.http.delete<MyPush>('/api/notices/push/devices/' + id); }
  pushHere(endpoint: string): Observable<{ device: string | null; stopped: boolean }> { return this.http.post<{ device: string | null; stopped: boolean }>('/api/notices/push/here', { endpoint }); }
  pushTry(): Observable<void> { return this.http.post<void>('/api/notices/push/try', {}); }
  pushSettings(): Observable<PushSettings> { return this.http.get<PushSettings>('/api/notices/push/settings'); }
  changePush(c: PushChange): Observable<PushSettings> { return this.http.put<PushSettings>('/api/notices/push/settings', c); }
  sendExample(monday: boolean): Observable<void> { return this.http.post<void>('/api/notices/example', {}, { params: { monday } }); }
}

/** « 07:00:00 » → « 07:00 ». */
export const hour = (t: string): string => t.slice(0, 5);

/** The hours offered: every half hour of the morning, the limits of the server. */
export const HOURS: string[] = Array.from({ length: 15 }, (_, i) => `${String(5 + Math.floor(i / 2)).padStart(2, '0')}:${i % 2 ? '30' : '00'}`);
