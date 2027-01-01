import { HttpClient } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, DestroyRef, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ActivatedRoute, Router } from '@angular/router';
import { Subscription } from 'rxjs';
import { dateText } from '@app/shared/forms/date-text';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { ErrorComponent } from '@app/shared/ui/error.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { PageComponent } from '@app/shared/ui/page.component';
import { qty, todayInTunis } from './site-day-words';
import { monthName, monthPlus } from './workforce.component';
import { LoadingComponent } from '@app/shared/ui/loading.component';

/** Mirrors tn.hydra.field.SiteMonth. */
export interface MonthReport {
  company: string; projectId: string; project: string; client: string | null; month: string; waiting: number; sheets: number; peopleHours: number; machineHours: number; daysStopped: number;
  works: { article: string; unit: string | null; month: number; since: number; planned: number | null }[];
  hours: { kind: 'PEOPLE' | 'MACHINE'; name: string; hours: number }[];
  stops: { cause: string; from: string; to: string | null; place: string | null; days: number }[];
  tests: { name: string; article: string; day: string; conform: boolean }[] | null;
  materials: { item: string; unit: string; quantity: number }[] | null;
  photos: { url: string; title: string; day: string; proof?: string }[];
}

/** T245 « Rapport du mois » (docs/modules/field/rapport-du-mois.md): the month of a chantier on paper, for the client or the direction. Read only, no amount. */
@Component({
  selector: 'app-month-report',
  imports: [LoadingComponent, ButtonComponent, ErrorComponent, IconComponent, PageComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-page [title]="'Rapport de ' + name(month())" [sub]="data()?.project ?? ''">
      <hydra-button ngProjectAs="[action]" class="noprint" kind="main" icon="document" label="Imprimer ou PDF" [disabled]="!data()" why="Le rapport arrive." (press)="print()" />
      <nav aria-label="Changer de mois">
        <hydra-button icon="back" label="Mois d'avant" (press)="go(-1)" />
        @if (month() < now) { <hydra-button icon="open" label="Mois d'après" (press)="go(1)" /> }
        <hydra-button kind="quiet" link="/fiches" [params]="{ projectId: site() }" label="Toutes les fiches" />
      </nav>
      @if (failed()) { <hydra-error text="Impossible de lire ce mois." (retry)="load()" /> }
      @else if (data(); as d) {
        <p class="head"><strong>{{ d.company }}</strong>@if (d.client) { <span>Client : {{ d.client }}</span> }</p>
        @if (d.waiting) { <p class="wait noprint"><hydra-icon name="late" /> {{ d.waiting }} quantité{{ d.waiting > 1 ? 's' : '' }} envoyée{{ d.waiting > 1 ? 's' : '' }} ce mois n'{{ d.waiting > 1 ? 'ont' : 'a' }} pas encore été acceptée{{ d.waiting > 1 ? 's' : '' }} : {{ d.waiting > 1 ? 'elles ne sont' : 'elle n\\'est' }} pas dans ce rapport.</p> }
        <section><h2>Travaux faits</h2>
          @if (d.works.length) {
            <table><thead><tr><th scope="col">Article</th><th scope="col">Ce mois</th><th scope="col">Depuis le début</th><th scope="col">Prévu</th></tr></thead>
              <tbody>@for (w of d.works; track $index) { <tr><th scope="row">{{ w.article }}</th><td data-t="Ce mois"><b>{{ num(w.month) }} {{ w.unit }}</b></td><td data-t="Depuis le début">{{ num(w.since) }} {{ w.unit }}</td>
                <td data-t="Prévu">{{ w.planned == null ? '—' : num(w.planned) + part(w.since, w.planned) }}</td></tr> }</tbody></table>
          } @else { <p class="none">Aucune quantité acceptée ce mois.</p> }
        </section>
        <section><h2>Personnes et engins</h2>
          @if (d.sheets) { <p>{{ d.sheets }} jour{{ d.sheets > 1 ? 's' : '' }} avec une fiche : <strong>{{ num(d.peopleHours) }} heures</strong> de travail, <strong>{{ num(d.machineHours) }} heures</strong> d'engins.</p>
            <ul class="two">@for (h of d.hours; track $index) { <li><span>{{ h.name }}</span><b>{{ num(h.hours) }} h</b></li> }</ul> }
          @else { <p class="none">Aucune fiche du jour ce mois.</p> }
        </section>
        <section><h2>Arrêts</h2>
          @if (d.stops.length) { <p><strong>{{ d.daysStopped }} jour{{ d.daysStopped > 1 ? 's' : '' }}</strong> d'arrêt ce mois.</p>
            <ul>@for (s of d.stops; track $index) { <li><span>{{ s.cause }}{{ s.place ? ', ' + s.place : '' }}<small>{{ s.to ? 'du ' + day(s.from) + ' au ' + day(s.to) : 'depuis le ' + day(s.from) }}</small></span><b>{{ s.days }} j</b></li> }</ul> }
          @else { <p class="none">Aucun arrêt ce mois.</p> }
        </section>
        @if (d.tests; as t) {
          <section><h2>Essais</h2>
            @if (t.length) { <ul>@for (x of t; track $index) { <li><span>{{ x.name }}<small>{{ x.article }}{{ x.article ? ' · ' : '' }}{{ day(x.day) }}</small></span><b [class.bad]="!x.conform">{{ x.conform ? 'Conforme' : 'Non conforme' }}</b></li> }</ul> }
            @else { <p class="none">Aucun essai ce mois.</p> }
          </section>
        }
        @if (d.materials?.length) {
          <section><h2>Matériel reçu</h2><ul class="two">@for (m of d.materials; track $index) { <li><span>{{ m.item }}</span><b>{{ num(m.quantity) }} {{ m.unit }}</b></li> }</ul></section>
        }
        @if (d.photos.length) {
          <section><h2>Photos</h2><div class="photos">@for (p of d.photos; track p.url) { <figure><img [src]="p.url" [alt]="p.title || 'Photo du chantier'" /><figcaption>{{ day(p.day) }}{{ p.title ? ' · ' + p.title : '' }}@if (p.proof) { <small>{{ p.proof }}</small> }</figcaption></figure> }</div></section>
        }
      } @else { <hydra-loading shape="page" /> }
    </hydra-page>
  `,
  styles: `
    nav { display: flex; flex-wrap: wrap; gap: var(--hy-2); margin-bottom: var(--hy-4); }
    p, h2, ul, figure { margin: 0; }
    .head { display: flex; flex-wrap: wrap; gap: var(--hy-1) var(--hy-4); margin-bottom: var(--hy-3); }
    .wait { display: flex; gap: var(--hy-2); padding: var(--hy-3); border-radius: var(--hy-r); background: var(--hy-wait-soft); color: var(--hy-ink); }
    section { display: grid; gap: var(--hy-2); margin-top: var(--hy-3); padding: var(--hy-4); border: 1px solid var(--hy-line); border-radius: var(--hy-r-l); background: var(--hy-surface); }
    h2 { font-size: var(--hy-text-l); }
    .none, small, figcaption { color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    small { display: block; }
    .bad { color: var(--hy-bad); }
    ul { padding: 0; list-style: none; }
    .two { display: grid; grid-template-columns: repeat(auto-fit, minmax(min(260px, 100%), 1fr)); gap: 0 var(--hy-5); }
    li { display: flex; justify-content: space-between; gap: var(--hy-3); padding: var(--hy-2) 0; border-bottom: 1px solid var(--hy-line); }
    li b, td { white-space: nowrap; font-variant-numeric: tabular-nums; }
    table { width: 100%; border-collapse: collapse; }
    th, td { padding: var(--hy-2); border-bottom: 1px solid var(--hy-line); text-align: end; font-weight: 400; }
    th:first-child { padding-inline-start: 0; text-align: start; overflow-wrap: anywhere; }
    thead th { color: var(--hy-ink-2); font-size: var(--hy-text-s); font-weight: 600; }
    .photos { display: grid; grid-template-columns: repeat(auto-fill, minmax(200px, 1fr)); gap: var(--hy-3); }
    img { display: block; width: 100%; height: 150px; object-fit: cover; border-radius: var(--hy-r); }
    @media screen and (max-width: 640px) {
      thead { display: none; }
      tr { display: grid; padding: var(--hy-2) 0; border-bottom: 1px solid var(--hy-line); }
      tbody th, td { display: flex; justify-content: space-between; padding: 2px 0; border: 0; }
      tbody th { font-weight: 600; }
      td::before { content: attr(data-t); color: var(--hy-ink-2); }
    }
    @media print { nav, .noprint { display: none; } section { padding: var(--hy-2) 0; border: 0; } li, tr, figure { break-inside: avoid; } h2 { break-after: avoid; } .photos { grid-template-columns: repeat(3, 1fr); } }
  `,
})
export class MonthReportComponent {
  private readonly http = inject(HttpClient);
  private readonly router = inject(Router);
  private readonly gone = inject(DestroyRef);
  private request: Subscription | null = null;
  protected readonly now = todayInTunis().slice(0, 7);
  protected readonly site = signal('');
  protected readonly month = signal(this.now);
  protected readonly data = signal<MonthReport | null>(null);
  protected readonly failed = signal(false);
  protected readonly name = monthName;
  protected readonly num = qty;
  protected readonly day = dateText;

  constructor() {
    inject(ActivatedRoute).paramMap.pipe(takeUntilDestroyed()).subscribe(p => {
      const m = p.get('month') ?? '';
      this.site.set(p.get('projectId') ?? '');
      this.month.set(/^\d{4}-(0[1-9]|1[0-2])$/.test(m) && m <= this.now ? m : this.now);
      this.load();
    });
  }

  protected load(): void {
    this.request?.unsubscribe();
    this.failed.set(false);
    this.data.set(null);
    this.request = this.http.get<MonthReport>('/api/site-days/month', { params: { projectId: this.site(), month: this.month() } }).pipe(takeUntilDestroyed(this.gone))
      .subscribe({ next: d => this.data.set(d), error: () => this.failed.set(true) });
  }

  protected go(by: number): void { void this.router.navigate(['/rapport', this.site(), monthPlus(this.month(), by)]); }
  protected part(done: number, planned: number): string { return planned > 0 ? ` (${Math.round(done / planned * 100)} %)` : ''; }
  protected print(): void { window.print(); }
}
