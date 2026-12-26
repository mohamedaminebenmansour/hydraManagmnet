import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { ControlPoint } from '@app/core/services/control.service';
import { readNumber } from './subcontract-words';

/** T177 (docs/modules/subcontract/contrat-faits.md): mirrors FactController. */
export type FactKind = 'PRICE' | 'START' | 'DAYS' | 'DAYS_OFF' | 'LATE' | 'LATE_CAP' | 'NOTICE' | 'OUR_LATE' | 'PAY' | 'ACCEPTS' | 'PAPERS' | 'LOSSES' | 'MEASURES';
export interface Fact {
  id: string; kind: FactKind; nothing: boolean; day: string | null; number: number | null; share: number | null; choice: string | null; levels: string | null; page: string | null;
  typedBy: string; readBy: string | null; readAt: string | null; samePerson: boolean; amendment: number | null;
}
/** waits: it moves money and nobody read it yet. coming: an avenant whose day has not come. before: the answers it replaced, last first. */
export interface FactLine { kind: FactKind; label: string; money: boolean; now: Fact | null; said: string | null; waits: boolean; coming: string | null; before: string[] }
export type DayCause = 'WEATHER' | 'OUR_LATE' | 'OTHER';
export interface AddedDays {
  id: string; first: string; last: string; days: number; cause: DayCause; note: string; status: 'ASKED' | 'ACCEPTED' | 'REFUSED'; decision: string | null; decidedBy: string | null; by: string;
}
export interface FactPage {
  facts: FactLine[]; signed: boolean; scan: boolean; needsOrder: boolean; orderOn: string | null; days: string | null;
  late: { amount: number | null; words: string; open: boolean; proposed: boolean } | null; added: AddedDays[]; early: string[]; pay: string | null; points: ControlPoint[];
  canWrite: boolean; canValidate: boolean; rev: string;
}
export interface FactRequest {
  kind: FactKind; answer: 'VALUE' | 'NOTHING' | null; day: string | null; number: number | null; share: number | null; choice: string[]; levels: { from: number; rate: number }[]; page: string | null;
}

/** What each question asks. one: a single choice. many: several. unit: of the number; ways: the unit depends on the choice. */
export interface Question { one?: [string, string][]; many?: [string, string][]; unit?: string; ways?: Record<string, string>; hint: string }
export const QUESTIONS: Record<FactKind, Question> = {
  PRICE: { one: [['YES', 'Il est écrit']], hint: 'Le prix est-il dans le papier signé ?' },
  START: { one: [['DAY', 'Un jour fixé'], ['ORDER', 'À l\'ordre de commencer']], hint: 'Quand commence-t-il ?' },
  DAYS: { unit: 'jours', hint: 'Combien de jours a-t-il pour finir ? Jours du calendrier.' },
  DAYS_OFF: { many: [['WEATHER', 'Intempéries'], ['OUR_LATE', 'Notre retard']], hint: 'Quels jours ne comptent pas dans son délai ?' },
  LATE: { one: [['DAY_AMOUNT', 'Un montant par jour'], ['DAY_RATE', 'Une part du contrat par jour'], ['LEVELS', 'Des paliers']], ways: { DAY_AMOUNT: 'TND par jour', DAY_RATE: '‰ du contrat par jour' },
    hint: 'Que coûte son retard ?' },
  LATE_CAP: { unit: '% du contrat', hint: 'Le retard peut-il coûter plus que cette part ?' },
  NOTICE: { unit: 'jours avant', hint: 'Combien de jours avant doit-il demander le matériel que nous apportons ?' },
  OUR_LATE: { many: [['DAYS', 'Ses jours sont ajoutés'], ['WORKERS', 'Ses ouvriers arrêtés sont payés']], hint: 'Si notre matériel arrive en retard ?' },
  PAY: { one: [['ATTACHMENT', 'Après l\'attachement'], ['CLIENT', 'Après le paiement du client']], unit: 'jours après', hint: 'Combien de jours après, et après quoi ?' },
  ACCEPTS: { many: [['US', 'Nous'], ['CONTROL', 'Le bureau de contrôle'], ['CLIENT', 'Le client']], hint: 'Qui doit signer l\'attachement ?' },
  PAPERS: { many: [['CNSS', 'Attestation CNSS'], ['WORKERS', 'Preuve que ses ouvriers sont payés'], ['INSURANCE', 'Assurance']], hint: 'Que doit-il donner à chaque paiement ?' },
  LOSSES: { unit: '%', hint: 'Quelle part du matériel peut être perdue ? Pour information.' },
  MEASURES: { one: [['US', 'Nous'], ['HIM', 'Lui'], ['BOTH', 'Les deux ensemble']], hint: 'Pour information.' },
};
export const CAUSES: { value: DayCause; label: string }[] = [{ value: 'WEATHER', label: 'Intempéries' }, { value: 'OUR_LATE', label: 'Notre retard' }, { value: 'OTHER', label: 'Autre' }];

/** One question being answered. answer '' = not answered. share empty = everything waits for the client. */
export interface FactRow {
  kind: FactKind; label: string; money: boolean; answer: '' | 'VALUE' | 'NOTHING'; choice: string[]; day: string; number: string; share: string; levels: { from: string; rate: string }[]; page: string;
}

const typed = (n: number | null | undefined): string => (n == null ? '' : String(n).replace('.', ','));

export function rowOf(line: FactLine): FactRow {
  const f = line.now;
  const levels = Array.from((f?.levels ?? '').matchAll(/(\d+) j : ([\d,]+) %/g)).map(m => ({ from: m[1], rate: m[2] }));
  return { kind: line.kind, label: line.label, money: line.money, answer: !f ? '' : f.nothing ? 'NOTHING' : 'VALUE', choice: f?.choice ? f.choice.split(',') : [], day: f?.day ?? '', number: typed(f?.number),
    share: typed(f?.share), levels: levels.length ? levels : [{ from: '', rate: '' }], page: f?.page ?? '' };
}

/** The request, or the words of what is missing. The server checks again. */
export function requestOf(r: FactRow): FactRequest | string {
  const q = QUESTIONS[r.kind], base = { kind: r.kind, day: null, number: null, share: null, choice: [] as string[], levels: [], page: r.page.trim() || null };
  if (r.answer !== 'VALUE') return { ...base, answer: r.answer || null };
  const wrong = (text: string) => `« ${r.label} » : ${text}`;
  const num = (text: string) => { const n = readNumber(text); return n == null || Number.isNaN(n) ? null : n; };
  if ((q.one || q.many) && !r.choice.length) return wrong('choisissez une réponse.');
  if (r.kind === 'START' && r.choice[0] === 'DAY' && !r.day) return wrong('indiquez le jour.');
  const levels = r.choice[0] === 'LEVELS' ? r.levels.filter(l => l.from.trim() || l.rate.trim()).map(l => ({ from: num(l.from), rate: num(l.rate) })) : [];
  if (r.choice[0] === 'LEVELS' && (!levels.length || levels.some(l => l.from == null || l.rate == null))) return wrong('écrivez les jours et le pourcentage de chaque palier.');
  const asks = !!q.unit || !!q.ways?.[r.choice[0]], number = asks ? num(r.number) : null;
  if (asks && number == null) return wrong('écrivez un nombre.');
  const part = r.kind === 'PAY' && r.choice[0] === 'CLIENT' && r.share.trim() ? num(r.share) : null;
  if (r.kind === 'PAY' && r.choice[0] === 'CLIENT' && r.share.trim() && part == null) return wrong('la part est un pourcentage.');
  return { ...base, answer: 'VALUE', choice: r.choice, day: r.kind === 'START' && r.choice[0] === 'DAY' ? r.day : null, number, share: part, levels: levels as { from: number; rate: number }[] };
}

@Injectable({ providedIn: 'root' })
export class FactsApi {
  private readonly http = inject(HttpClient);
  private url(id: string, more = ''): string { return `/api/subcontracts/${id}/facts${more}`; }

  read(id: string): Observable<FactPage> { return this.http.get<FactPage>(this.url(id)); }
  save(id: string, facts: FactRequest[], rev: string): Observable<void> { return this.http.put<void>(this.url(id), { facts, rev }); }
  seen(id: string, ids: string[], reason: string | null, rev: string): Observable<void> { return this.http.post<void>(this.url(id, '/read'), { ids, reason, rev }); }
  correct(id: string, factId: string, fact: FactRequest, reason: string, rev: string): Observable<void> { return this.http.post<void>(this.url(id, `/${factId}/correct`), { fact, reason, rev }); }
  amend(id: string, signedOn: string, object: string, facts: FactRequest[], rev: string): Observable<{ id: string }> {
    return this.http.post<{ id: string }>(this.url(id, '/amendment'), { signedOn, object, facts, rev });
  }
  amendmentPaper(id: string, amendment: string, file: File): Observable<void> {
    const f = new FormData();
    f.append('file', file);
    return this.http.post<void>(this.url(id, `/amendment/${amendment}/file`), f);
  }
  order(id: string, day: string): Observable<void> { return this.http.put<void>(this.url(id, '/order'), { day }); }
  addDays(id: string, first: string, last: string, cause: DayCause, note: string): Observable<{ id: string }> { return this.http.post<{ id: string }>(this.url(id, '/days'), { first, last, cause, note }); }
  decideDays(id: string, days: string, accept: boolean, reason: string | null): Observable<void> { return this.http.post<void>(this.url(id, `/days/${days}/decide`), { accept, reason }); }
  late(id: string): Observable<void> { return this.http.post<void>(this.url(id, '/late'), {}); }
}
