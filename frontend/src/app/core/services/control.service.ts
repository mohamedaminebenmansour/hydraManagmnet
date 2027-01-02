import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable } from 'rxjs';
import type { PictureName } from '@app/shared/ui/picture.component';

/** docs/modules/platform/controles.md: mirrors tn.hydra.guard. What the company does when a check has something to say. */
export type ControlMode = 'OFF' | 'WARN' | 'REASON' | 'SECOND' | 'BLOCK';

export interface ControlPoint { code: string; mode: ControlMode; label: string; text: string; /** T338: the amount that was probably meant. */ instead?: number | null }

export interface ControlSetting {
  code: string; group: 'BILL' | 'SUB' | 'ORDER' | 'INVOICE' | 'PAY' | 'SITE' | 'MONTH' | 'WATCH'; label: string; help: string; mode: ControlMode; fromAmount: number; limitLabel: string | null; limitUnit: string | null;
  limit: number | null; changed: boolean;
  /** T166: only « ne rien dire » and « prévenir » exist for it. */
  warnOnly?: boolean;
  /** T442: it can wait for a second person. */
  maySecond?: boolean;
  /** T410: nothing, a warning or a reason, never « bloquer ». */
  neverBlocks?: boolean;
  /** T346: false: it finds no amount in dinars, « À partir de » would do nothing. */
  hasAmount?: boolean;
  /** T385: « Pas utile » said on the warning it makes, in 90 days. */
  useless?: number;
  /** T433: why a reason is better than a warning here; null when it is already asked. */
  advice?: string | null;
}

/** T433: a ready set, what it changes, and what it would have done in the last 30 days. */
export interface ControlSetLook {
  code: string; label: string; who: string; asked: number; stopped: number;
  changes: { code: string; label: string; now: ControlMode; then: ControlMode; times: number; bare: number }[];
}

export type ListKind = 'TEST' | 'CLAUSE' | 'LOSS_CAUSE' | 'EXTRA_CAUSE' | 'BRAND_REASON' | 'WEEK_CAUSE' | 'LINE_STEP' | 'JUMP_REASON' | 'PROBLEM_KIND' | 'SPECIAL_KIND' | 'TANK_STEP' | 'STATION_STEP' | 'OTHER_STEP';
/** T265: what a step of a line is. A test is asked, never deduced; what covers hides the rest. */
export type StepNature = 'WORK' | 'PROOF' | 'COVER';

export interface ListItem { id: string; label: string; words: string | null; stopped: boolean; nature?: StepNature | null; /** T394, a step only: chosen by the company, and what HYDRA shows without a choice. */ picture?: PictureName | null; byRule?: PictureName }

export interface NumberLook { pattern: string; example: string; choices: string[] }

export interface ControlPage { controls: ControlSetting[]; tests: ListItem[]; clauses: ListItem[]; lossCauses?: ListItem[]; extraCauses?: ListItem[]; brandReasons?: ListItem[]; weekCauses?: ListItem[]; lineSteps?: ListItem[]; jumpReasons?: ListItem[]; problemKinds?: ListItem[]; specialKinds?: ListItem[]; tankSteps?: ListItem[]; stationSteps?: ListItem[]; otherSteps?: ListItem[]; orderNumber: NumberLook }

export interface ControlPass { id: string; code: string | null; label: string; message: string; reason: string | null; by: string; at: string; project: string | null }

@Injectable({ providedIn: 'root' })
export class ControlService {
  private readonly http = inject(HttpClient);
  private readonly base = '/api/controls';

  page(): Observable<ControlPage> { return this.http.get<ControlPage>(this.base); }
  change(code: string, body: { mode: ControlMode; fromAmount: number; limit: number | null }): Observable<void> { return this.http.put<void>(`${this.base}/${code}`, body); }
  addItem(list: ListKind, label: string, words: string | null): Observable<void> { return this.http.post<void>(`${this.base}/lists/${list}`, { label, words, stopped: false }); }
  changeItem(list: ListKind, item: ListItem): Observable<void> {
    return this.http.put<void>(`${this.base}/lists/${list}/${item.id}`, { label: item.label, words: item.words, stopped: item.stopped, nature: item.nature ?? null, picture: item.picture ?? '' });
  }
  raiseItem(list: ListKind, id: string): Observable<void> { return this.http.post<void>(`${this.base}/lists/${list}/${id}/up`, {}); }
  orderNumber(pattern: string): Observable<NumberLook> { return this.http.put<NumberLook>(`${this.base}/order-number`, { pattern }); }
  sets(): Observable<ControlSetLook[]> { return this.http.get<ControlSetLook[]>(`${this.base}/sets`); }
  choose(set: string): Observable<void> { return this.http.post<void>(`${this.base}/sets/${set}`, {}); }
  passes(page: number, size: number): Observable<{ items: ControlPass[]; total: number }> {
    return this.http.get<{ items: ControlPass[]; total: number }>(`${this.base}/passes`, { params: { page, size } });
  }
}
