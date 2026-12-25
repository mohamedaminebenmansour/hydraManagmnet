import { HttpClient, HttpParams } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, Injectable, computed, inject, input } from '@angular/core';
import { Observable } from 'rxjs';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { IconComponent } from '@app/shared/ui/icon.component';

/** T158: a gap of one article, in words. open null = nothing to press for this person. */
export interface QuantityGap { kind: string; tone: 'bad' | 'wait' | 'info'; quantity: number | null; text: string; open: 'DECOMPTE' | 'ATTACHEMENT' | 'CONTRAT' | null; target: string | null }
/** One article: bordereau, done, due to subcontractors, billed. null = not to be seen, or not comparable. */
export interface QuantityRow {
  articleId: string | null; articleNo: string | null; designation: string; lot: string | null; unit: string; planned: number | null; plannedAmount: number | null; done: number | null;
  due: number | null; dueAmount: number | null; billed: number | null; billedAmount: number | null; gaps: QuantityGap[];
}
export interface QuantityPage {
  rows: QuantityRow[]; totals: { planned: number | null; due: number | null; billed: number | null }; seesDone: boolean; seesDue: boolean; seesBilled: boolean; seesPrices: boolean; market: boolean;
  withVat: string[];
}

@Injectable({ providedIn: 'root' })
export class QuantitiesApi {
  private readonly http = inject(HttpClient);
  read(projectId: string, articleId?: string): Observable<QuantityPage> {
    return this.http.get<QuantityPage>(`/api/projects/${projectId}/quantities`, { params: articleId ? new HttpParams().set('articleId', articleId) : undefined });
  }
  export(projectId: string): Observable<Blob> { return this.http.get(`/api/projects/${projectId}/quantities/export`, { responseType: 'blob' }); }
}

const OPENS = {
  DECOMPTE: { label: 'Ouvrir le décompte', path: '/marches/', params: { decompte: '1' } as Record<string, string> },
  ATTACHEMENT: { label: "Ouvrir l'attachement", path: '/sous-traitants/', params: { onglet: 'attachements', attachement: '1' } as Record<string, string> },
  CONTRAT: { label: 'Voir le contrat', path: '/sous-traitants/', params: { onglet: 'travaux' } as Record<string, string> },
} as const;

/** The gaps of one article: each one is a sentence, and each paper to open appears once. */
@Component({
  selector: 'app-article-gaps',
  imports: [ButtonComponent, IconComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @for (g of gaps(); track g.kind + g.target) { <p [class]="g.tone"><hydra-icon [name]="g.tone === 'info' ? 'info' : 'late'" /> <span>{{ g.text }}</span></p> }
    @if (doors().length) { <div>@for (d of doors(); track d.key) { <hydra-button icon="open" [label]="d.label" [link]="d.link" [params]="d.params" /> }</div> }
  `,
  styles: `
    :host { display: grid; gap: var(--hy-1); }
    p { display: flex; gap: var(--hy-2); margin: 0; font-weight: 600; }
    span { min-width: 0; overflow-wrap: anywhere; }
    .bad { color: var(--hy-bad); }
    .wait { color: var(--hy-wait); }
    .info { color: var(--hy-ink-2); font-weight: 400; }
    div { display: flex; flex-wrap: wrap; gap: var(--hy-2); margin-top: var(--hy-1); }
  `,
})
export class ArticleGapsComponent {
  readonly gaps = input.required<QuantityGap[]>();
  protected readonly doors = computed(() => {
    const out = new Map<string, { key: string; label: string; link: string; params: Record<string, string> }>();
    for (const g of this.gaps()) {
      if (!g.open || !g.target) continue;
      const o = OPENS[g.open], key = g.open + g.target;
      out.set(key, { key, label: o.label, link: o.path + g.target, params: o.params });
    }
    return [...out.values()];
  });
}
