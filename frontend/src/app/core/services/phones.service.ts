import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';

/** T408: what a phone said of itself. null = it does not know. stuck: what was typed on it does not leave. */
export interface PhoneState {
  at: string; byPerson: boolean; version: string | null; model: string | null; system: string | null; freeMb: number | null;
  camera: boolean | null; place: boolean | null; microphone: boolean | null;
  entries: number; files: number; since: string | null; stopped: number; stuck: boolean;
  failures: { what: 'ENTRY' | 'PHOTO' | 'VOICE'; why: 'NETWORK' | 'SERVER' | 'REFUSED' | 'GONE' | 'OTHER'; at: string }[];
}
/** T128: the phones where the site app is signed in (`docs/modules/user/connexion-telephone.md`). */
export interface SitePhone { id: string; personName: string; name: string; since: string; lastSeen: string; state: 'ON' | 'STOPPED' | 'SILENT'; quiet: boolean; told?: PhoneState | null }
/** reminderHour: « some entries have not left your phone »; null = never. */
export interface PhoneSetting { signedInDays: number; voiceSeconds: number; photosOnWifi: boolean; reminderHour: number | null }
/** people: whose phone I can connect. silentDays: working days without news before the office is told; null = never. */
export interface SitePhones { setting: PhoneSetting; silentDays: number | null; items: SitePhone[]; people: { id: string; name: string }[] }
/** T142: what connects a phone, once. code: « 4827 1935 ». rows: the squares of the image. */
export interface PhoneCode { personName: string; code: string; rows: string[]; until: string }

@Injectable({ providedIn: 'root' })
export class PhonesService {
  private readonly http = inject(HttpClient);

  list(): Observable<SitePhones> { return this.http.get<SitePhones>('/api/phones'); }
  myCode(): Observable<PhoneCode> { return this.http.post<PhoneCode>('/api/me/phone-code', {}); }
  codeFor(person: string): Observable<PhoneCode> { return this.http.post<PhoneCode>('/api/phones/codes', { person }); }
  stop(phone: string): Observable<void> { return this.http.post<void>(`/api/phones/${phone}/stop`, {}); }
  change(setting: PhoneSetting): Observable<SitePhones> { return this.http.put<SitePhones>('/api/phones/setting', setting); }
  tellAfter(days: number | null): Observable<SitePhones> { return this.http.put<SitePhones>('/api/phones/silence', { days }); }
}
