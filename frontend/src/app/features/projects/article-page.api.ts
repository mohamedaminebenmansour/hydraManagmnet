import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { PictureName } from '@app/shared/ui/picture.component';

/** T115: the page of one article. A part this person may not see is null. */
export interface ArticlePage {
  head: { projectId: string; projectName: string; articleId: string; articleNo: string | null; designation: string; unit: string; lot: string | null; quantity: number | null;
    unitPrice: number | null; amount: number | null; provisional: boolean; stoppedOn: string | null; inBordereau: boolean };
  laid: { quantity: number; waiting: number; first: string | null; last: string | null; days: number; teams: { name: string | null; quantity: number }[] } | null;
  billed: { quantity: number; amountHt: number | null; opening: number } | null;
  cost: { committed: number; cost: number; paid: number; perUnit: number | null; natures: { nature: string | null; label: string; committed: number; cost: number; paid: number }[]; documents: ArticleDoc[] } | null;
  time: { peopleHours: number; machineHours: number; perUnit: number | null; days: number; amount: number | null; withoutCost: number; teamHours?: number; fuel?: number | null;
    works: { kind: 'PEOPLE' | 'MACHINE'; name: string; hours: number; amount: number | null; team?: string | null; fuel?: number | null }[] } | null;
  contracts: { id: string; party: string; reference: string; quantity: number; done: number; unit: string }[] | null;
  materials: { name: string; unit: string; perUnit: number; needed: number | null; received: number }[] | null;
  /** T117: what left the stores for this article. */
  exits?: { name: string; unit: string; used: number; lost: number }[] | null;
  result: { billed: number; cost: number; margin: number } | null;
}

export interface ArticleDoc { kind: 'BC' | 'FACTURE' | 'SUBCONTRACT' | 'MOVEMENT'; kindLabel: string; id: string; reference: string | null; date: string; party: string | null; nature: string | null;
  percent: number; committed: number; cost: number; paid: number }

/** T140: chosen null = the rule of HYDRA decides. */
export interface ArticlePicture { chosen: PictureName | null; byRule: PictureName }

@Injectable({ providedIn: 'root' })
export class ArticlePageApi {
  private readonly http = inject(HttpClient);
  read(projectId: string, articleId: string): Observable<ArticlePage> { return this.http.get<ArticlePage>(`/api/projects/${projectId}/articles/${articleId}`); }
  picture(projectId: string, articleId: string): Observable<ArticlePicture> { return this.http.get<ArticlePicture>(`/api/projects/${projectId}/articles/${articleId}/picture`); }
  choosePicture(projectId: string, articleId: string, picture: PictureName | null): Observable<ArticlePicture> {
    return this.http.put<ArticlePicture>(`/api/projects/${projectId}/articles/${articleId}/picture`, { picture });
  }
}

const LINKS: Record<ArticleDoc['kind'], string> = { BC: '/stock/commandes/', FACTURE: '/stock/factures/', SUBCONTRACT: '/sous-traitants/', MOVEMENT: '/tresorerie/operations/' };
export function docLink(d: ArticleDoc): string { return LINKS[d.kind] + d.id; }

/** A share of the planned quantity, in whole percent; null when nothing is planned. */
export function share(part: number, whole: number | null): number | null { return whole && whole > 0 ? Math.round((part / whole) * 100) : null; }
