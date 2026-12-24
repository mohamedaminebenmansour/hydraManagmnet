import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';

/** T128: the phones where the site app is signed in (`docs/modules/user/connexion-telephone.md`). */
export interface SitePhone { id: string; personName: string; name: string; since: string; lastSeen: string; state: 'ON' | 'STOPPED' | 'SILENT' }
/** reminderHour: « some entries have not left your phone »; null = never. */
export interface PhoneSetting { signedInDays: number; voiceSeconds: number; photosOnWifi: boolean; reminderHour: number | null }
export interface SitePhones { setting: PhoneSetting; items: SitePhone[] }

@Injectable({ providedIn: 'root' })
export class PhonesService {
  private readonly http = inject(HttpClient);

  list(): Observable<SitePhones> { return this.http.get<SitePhones>('/api/phones'); }
  stop(phone: string): Observable<void> { return this.http.post<void>(`/api/phones/${phone}/stop`, {}); }
  change(setting: PhoneSetting): Observable<SitePhones> { return this.http.put<SitePhones>('/api/phones/setting', setting); }
}
