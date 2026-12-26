import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { NeedBefore, NewNeed } from '@app/features/need/need.api';

export type VoiceSource = 'SAID' | 'WHATSAPP' | 'CALL';
export type VoiceKind = 'MATERIAL' | 'MACHINE' | 'PEOPLE' | 'PROBLEM' | 'DANGER';
export type VoiceState = 'OPEN' | 'ASKED' | 'DONE' | 'ANSWERED' | 'CLOSED';

export interface VoiceRow {
  id: string; projectId: string; projectName: string; source: VoiceSource; sender: string; partyId: string | null; kind: VoiceKind | null; urgent: boolean; state: VoiceState; late: boolean;
  note: string | null; sound: string | null; sounds: number; photos: number; saidAt: string; saidHow: 'PHONE' | 'FILE' | 'PERSON'; receivedAt: string; addedBy: string; where: string; became: string | null; mine: boolean;
  /** Somebody else has it in hand. */
  taken: boolean;
  /** A file is still on the phone that sent the message; the phone had a wrong hour (T183). */
  coming: boolean; clock: boolean;
}
export interface VoicePage { items: VoiceRow[]; total: number; open: number; late: number }
/** type: a sound when it begins with « audio/ », « photo », or null for words. */
export interface VoicePart { id: string; way: 'IN' | 'ASK' | 'ANSWER'; words: string | null; type: string | null; by: string; at: string; hidden: VoiceHidden | null }
/** T186: nobody hears it; the line stays. by: null when the delay of the company deleted it. */
export interface VoiceHidden { by: string | null; at: string; why: string | null; erased: boolean }
export interface VoiceHeard { name: string; day: string; firstAt: string }
/** months null: never. old: the sounds that « asked » months would delete today. */
export interface VoiceKeep { months: number | null; from: string | null; sounds: number; asked: number | null; old: number; stuck: VoiceStuck }
/** Sounds that could not go to a file: they are kept and played. seen: the gérant has read it. */
export interface VoiceStuck { count: number; since: string | null; seen: boolean }
export interface VoiceLink { id: string; kind: 'NEED' | 'PROBLEM'; title: string; state: string; known: boolean; opens: boolean }
/** holder: another person has it in hand. */
export interface VoiceMay { work: boolean; need: boolean; problem: boolean; reply: boolean; reopen: boolean; holder: string | null; listens: boolean; gerant: boolean }
export interface VoiceDetail {
  row: VoiceRow; senderId: string | null; given: { by: string; at: string; word: string | null; mine: boolean } | null; parts: VoicePart[]; links: VoiceLink[]; may: VoiceMay; heardBy: string | null; heardAt: string | null; endedBy: string | null; endedAt: string | null;
}
export interface VoiceChoice { id: string; label: string }
export interface VoiceSender { kind: 'USER' | 'PARTY' | 'NAME'; id: string | null; label: string; projectId: string | null; projects: string[]; partyId: string | null; party: string | null }
export interface VoiceStart { sites: VoiceChoice[]; senders: VoiceSender[]; listens: boolean; named: boolean }
export interface VoiceKnown { id: string; kind: 'NEED' | 'PROBLEM'; title: string; state: string }
export interface VoiceSame { id: string; title: string; state: string; askedAt: string }
/** T185: what HYDRA knows of who speaks. */
export interface VoiceHelp { people: VoicePerson[]; phone: string | null; againDays: number; maybe: VoiceSame[]; asked: NeedBefore[] }
export interface VoiceWho { senderId: string | null; partyId: string | null; senderName: string | null }
export interface VoiceOrigin { id: string; sender: string; sound: string | null; erased?: boolean; saidAt: string }
export interface NewVoice {
  id: string; projectId: string; source: VoiceSource; senderId: string | null; partyId: string | null; senderName: string | null; saidAt: string | null; saidHow: 'PHONE' | 'FILE' | 'PERSON';
  kind: VoiceKind | null; urgent: boolean; note: string | null;
}
export interface VoicePerson { id: string; name: string }
export interface VoiceSite { projectId: string; name: string; listenerId: string | null; people: VoicePerson[]; mine: boolean }
export interface VoiceSettings { listenerId: string | null; urgentHours: number; usualHours: number; againDays: number; people: VoicePerson[]; mine: boolean; gerant: boolean; sites: VoiceSite[] }

/** T176 « À écouter »: `/api/voices`. */
@Injectable({ providedIn: 'root' })
export class VoiceApi {
  private readonly http = inject(HttpClient);
  private readonly base = '/api/voices';

  list(params: Record<string, string | string[]>): Observable<VoicePage> { return this.http.get<VoicePage>(this.base, { params }); }
  export(params: Record<string, string | string[]>): Observable<Blob> { return this.http.get(`${this.base}/export`, { params, responseType: 'blob' }); }
  start(): Observable<VoiceStart> { return this.http.get<VoiceStart>(`${this.base}/start`); }
  one(id: string): Observable<VoiceDetail> { return this.http.get<VoiceDetail>(`${this.base}/${id}`); }
  help(id: string): Observable<VoiceHelp> { return this.http.get<VoiceHelp>(`${this.base}/${id}/help`); }
  phone(id: string, phone: string): Observable<unknown> { return this.http.put(`${this.base}/${id}/phone`, { phone }); }
  give(id: string, personId: string, word: string): Observable<unknown> { return this.http.post(`${this.base}/${id}/give`, { personId, word }); }
  known(id: string): Observable<VoiceKnown[]> { return this.http.get<VoiceKnown[]>(`${this.base}/${id}/known`); }
  /** The messages a request or a problem comes from. */
  of(target: string): Observable<VoiceOrigin[]> { return this.http.get<VoiceOrigin[]>(`${this.base}/of/${target}`); }

  /** already: this sound was here before; id is that first message, null when this person may not hear it. */
  send(message: NewVoice, files: File[]): Observable<{ id: string | null; already: boolean }> { return this.http.post<{ id: string | null; already: boolean }>(this.base, form('message', message, files)); }

  take(id: string, instead = false): Observable<unknown> { return this.http.post(`${this.base}/${id}/take`, {}, { params: { instead } }); }
  need(id: string, need: NewNeed, finish: boolean): Observable<unknown> { return this.http.post(`${this.base}/${id}/needs`, need, { params: { finish } }); }
  problem(id: string, body: { id: string; category: string; title: string; blocking: boolean }, finish: boolean): Observable<unknown> { return this.http.post(`${this.base}/${id}/problems`, body, { params: { finish } }); }
  join(id: string, target: string, finish: boolean): Observable<unknown> { return this.http.post(`${this.base}/${id}/join`, { id: target }, { params: { finish } }); }
  finish(id: string): Observable<unknown> { return this.http.post(`${this.base}/${id}/finish`, {}); }
  close(id: string, text: string): Observable<unknown> { return this.http.post(`${this.base}/${id}/close`, { text }); }
  reopen(id: string): Observable<unknown> { return this.http.post(`${this.base}/${id}/reopen`, {}); }
  correct(id: string, body: { projectId: string; kind: VoiceKind | null; urgent: boolean; who: VoiceWho | null }): Observable<unknown> { return this.http.post(`${this.base}/${id}/correct`, body); }
  say(id: string, act: 'ask' | 'answer' | 'reply', text: string, files: File[]): Observable<unknown> { return this.http.post(`${this.base}/${id}/${act}`, form('words', { text: text || null }, files)); }

  hide(id: string, part: string, text: string): Observable<unknown> { return this.http.post(`${this.base}/${id}/parts/${part}/hide`, { text }); }
  show(id: string, part: string): Observable<unknown> { return this.http.post(`${this.base}/${id}/parts/${part}/show`, {}); }
  erase(id: string, part: string): Observable<unknown> { return this.http.post(`${this.base}/${id}/parts/${part}/erase`, {}); }
  heard(id: string): Observable<VoiceHeard[]> { return this.http.get<VoiceHeard[]>(`${this.base}/${id}/heard`); }
  keep(months?: number): Observable<VoiceKeep> { return this.http.get<VoiceKeep>(`${this.base}/keep`, { params: months === undefined ? {} : { months } }); }
  setKeep(months: number | null): Observable<VoiceKeep> { return this.http.put<VoiceKeep>(`${this.base}/keep`, { months }); }
  stuckSeen(): Observable<VoiceKeep> { return this.http.post<VoiceKeep>(`${this.base}/keep/stuck-seen`, {}); }

  settings(): Observable<VoiceSettings> { return this.http.get<VoiceSettings>(`${this.base}/settings`); }
  setCompany(body: { listenerId: string | null; urgentHours: number; usualHours: number; againDays: number }): Observable<unknown> { return this.http.put(`${this.base}/settings`, body); }
  setSite(projectId: string, listenerId: string | null): Observable<unknown> { return this.http.put(`${this.base}/settings/${projectId}`, { listenerId }); }
}

function form(name: string, body: object, files: File[]): FormData {
  const f = new FormData();
  f.append(name, new Blob([JSON.stringify(body)], { type: 'application/json' }));
  files.forEach(x => f.append('files', x, x.name));
  return f;
}
