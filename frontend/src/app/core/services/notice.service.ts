import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';

/** T81: the morning e-mail (`docs/modules/platform/mail-du-matin.md`). Hours are « 07:00:00 » from the server. */
export interface NoticeSettings {
  /** False: this server has no e-mail service, nothing leaves. */
  mailReady: boolean;
  dailyOn: boolean;
  dailyAt: string;
  last: { day: string; sent: number; failed: number } | null;
}
export interface MyNotices { mailReady: boolean; companyOn: boolean; dailyAt: string; daily: boolean }
export interface NoticeLine { text: string; count: number; late: string }
/** subject null: nothing waits, no e-mail would leave. */
export interface NoticeExample { subject: string | null; lines: NoticeLine[] }

@Injectable({ providedIn: 'root' })
export class NoticeService {
  private readonly http = inject(HttpClient);

  settings(): Observable<NoticeSettings> { return this.http.get<NoticeSettings>('/api/notices/settings'); }
  change(c: { dailyOn: boolean; dailyAt: string }): Observable<NoticeSettings> { return this.http.put<NoticeSettings>('/api/notices/settings', c); }
  mine(): Observable<MyNotices> { return this.http.get<MyNotices>('/api/notices/mine'); }
  choose(daily: boolean): Observable<MyNotices> { return this.http.put<MyNotices>('/api/notices/mine', { daily }); }
  example(): Observable<NoticeExample> { return this.http.get<NoticeExample>('/api/notices/example'); }
  sendExample(): Observable<void> { return this.http.post<void>('/api/notices/example', {}); }
}

/** « 07:00:00 » → « 07:00 ». */
export const hour = (t: string): string => t.slice(0, 5);

/** The hours offered: every half hour of the morning, the limits of the server. */
export const HOURS: string[] = Array.from({ length: 15 }, (_, i) => `${String(5 + Math.floor(i / 2)).padStart(2, '0')}:${i % 2 ? '30' : '00'}`);
