import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, signal, viewChild } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ActivatedRoute, Router } from '@angular/router';
import { MessageService } from 'primeng/api';
import { Subscription } from 'rxjs';
import { serverMessage } from '@app/core/services/bank.service';
import { dateText } from '@app/shared/forms/date-text';
import { FieldComponent } from '@app/shared/forms/field.component';
import { saveFile } from '@app/shared/list/list-state';
import { ArabicComponent } from '@app/shared/ui/arabic.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { EmptyComponent } from '@app/shared/ui/empty.component';
import { ErrorComponent } from '@app/shared/ui/error.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { ListRowComponent } from '@app/shared/ui/list-row.component';
import { PageComponent } from '@app/shared/ui/page.component';
import { StatusComponent } from '@app/shared/ui/status.component';
import { todayInTunis } from '../site-day-words';
import { WeekApi, WeekPage, WeekResult, WeekTask } from './week.api';
import { WeekTaskComponent } from './week-task.component';
import { DAYS, RESULTS, blockLine, byWho, daysSay, hasDay, keptSay, mondayOf, quantitySay, weekName, weekSay } from './week-words';
import { LoadingComponent } from '@app/shared/ui/loading.component';

/** T228, T234, T235 « La semaine » (docs/modules/field/semaine.md): what the chantier promises, what can stop it, what was done. The paper of the Monday meeting. */
@Component({
  selector: 'app-week',
  imports: [LoadingComponent, ArabicComponent, ButtonComponent, EmptyComponent, ErrorComponent, FieldComponent, IconComponent, ListRowComponent, PageComponent, StatusComponent, WeekTaskComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-page title="La semaine" sub="Ce que le chantier va faire, ce qui bloque, ce qui a été fait.">
      <ng-container ngProjectAs="[action]">
        <hydra-button icon="team" label="Réunion" link="/reunion" [params]="{ chantier: page()?.projectId ?? null }" />
        <hydra-button icon="document" label="Imprimer" [disabled]="!page()?.tasks?.length" (press)="print()" />
        <hydra-button icon="export" label="Exporter Excel" [busy]="exporting()" [disabled]="!page()?.tasks?.length" (press)="excel()" />
        @if (page()?.mayWrite) { <hydra-button kind="main" icon="add" label="Ajouter un travail" (press)="form().show(null)" /> }
      </ng-container>
      <div class="pick">
        @if (page()?.sites?.length) {
          <hydra-field label="Chantier" for="wk-site"><select #s id="wk-site" class="hy-input" (change)="go({ chantier: s.value })">@for (x of page()!.sites; track x.id) { <option [value]="x.id" [selected]="x.id === page()!.projectId">{{ x.name }}</option> }</select></hydra-field>
        }
        <div class="week" role="group" aria-label="Semaine">
          <hydra-button icon="back" label="Avant" (press)="go({ semaine: plus(-1) })" />
          <strong aria-live="polite">{{ name() }}<small>{{ range() }}</small></strong>
          <hydra-button icon="open" label="Après" (press)="go({ semaine: plus(1) })" />
        </div>
      </div>
      @if (failed()) { <hydra-error text="Impossible de lire la semaine." (retry)="load()" /> }
      @else if (page(); as p) {
        @if (!p.projectId) { <hydra-empty icon="site" text="Aucun chantier en cours pour vous." /> }
        @else {
          @if (p.sees.length) {
            <section class="card" aria-labelledby="wk-sees"><h2 id="wk-sees">Ce qui peut bloquer<hydra-ar of="Ce qui peut bloquer" /></h2>
              @for (b of blocks(); track b.id) { <hydra-list-row [icon]="b.icon" [title]="b.title" [detail]="b.detail" [late]="b.late" [link]="b.link" /> }</section>
          }
          @if (p.left && p.mayWrite) {
            <p class="left"><hydra-icon name="redo" /> <span>{{ p.left > 1 ? p.left + ' travaux ne sont pas finis' : 'Un travail n\\'est pas fini' }} dans la semaine d'avant.</span>
              <hydra-button icon="copy" [label]="p.left > 1 ? 'Les reprendre ici' : 'Le reprendre ici'" [busy]="busy() === 'copy'" (press)="copy()" /></p>
          }
          @if (p.tasks.length) { <p class="say"><strong>{{ say() }}</strong></p> }
          @for (g of groups(); track g.who) {
            <section class="card" [attr.aria-label]="g.who"><h2><hydra-icon name="team" /> {{ g.who }}</h2>
              <ul>@for (t of g.tasks; track t.id) {
                <li>
                  <div class="what"><strong><bdi>{{ t.what }}</bdi></strong>@if (quantity(t)) { <small>{{ quantity(t) }}</small> }
                    @if (t.missing && t.result !== 'DONE') { <span class="miss"><hydra-icon name="late" /> Il manque : {{ t.missing }}{{ t.missingByName ? ' (' + t.missingByName + ')' : '' }}</span> }</div>
                  <span class="days" [attr.aria-label]="daysText(t.days)" role="img">@for (d of days; track d; let i = $index) { <i [class.on]="has(t.days, i)" [class.now]="i === today()">{{ d[0].toUpperCase() }}</i> }</span>
                  <div class="acts">
                    @if (t.result) { <hydra-status [tone]="results[t.result].tone" [label]="results[t.result].label" />@if (t.cause) { <small>{{ t.cause }}</small> }
                      @if (t.mayAnswer) { <hydra-button kind="quiet" icon="redo" label="Changer" [busy]="busy() === t.id" (press)="answer(t, null)" /> } }
                    @else if (t.mayAnswer && started()) {
                      <hydra-button icon="approve" label="Fait" [busy]="busy() === t.id" (press)="answer(t, 'DONE')" />
                      <hydra-button icon="waiting" label="En partie" (press)="why.set({ id: t.id, result: 'PART' })" /><hydra-button icon="close" label="Pas fait" (press)="why.set({ id: t.id, result: 'NOT' })" /> }
                    @if (p.mayWrite && !t.result) { <hydra-button kind="quiet" icon="sign" label="Modifier" (press)="form().show(t)" /> }
                  </div>
                  @if (why()?.id === t.id) {
                    <div class="why" role="group" aria-label="Pourquoi ?"><strong>Pourquoi ?</strong>
                      @for (c of p.causeList; track c) { <button type="button" (click)="answer(t, why()!.result, c)">{{ c }}<hydra-ar [of]="c" /></button> }
                      <hydra-button kind="quiet" label="Annuler" (press)="why.set(null)" /></div>
                  }
                </li> }</ul></section>
          } @empty { <hydra-empty icon="month" [text]="p.mayWrite ? 'Rien d\\'écrit pour cette semaine. Écrivez cinq à dix travaux : chaque équipe sait quoi faire, et ce qui manque se voit avant.' : 'Rien d\\'écrit pour cette semaine.'" /> }
          @if (kept()) {
            <section class="card kept" aria-labelledby="wk-kept"><h2 id="wk-kept">Promis et fait<hydra-ar of="Promis et fait" /></h2><p>{{ kept() }}</p>
              @if (p.causes.length) { <p>Ce qui empêche le plus : @for (c of p.causes; track c.label; let last = $last) { <b>{{ c.label }}</b> ({{ c.times }} fois){{ last ? '.' : ', ' }} }</p> }</section>
          }
          <app-week-task [page]="p" (saved)="load()" />
        }
      } @else { <hydra-loading shape="page" /> }
    </hydra-page>
  `,
  styleUrl: './week.component.scss',
})
export class WeekComponent {
  private readonly api = inject(WeekApi);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly msgs = inject(MessageService);
  private readonly gone = inject(DestroyRef);
  private request?: Subscription;
  private readonly now = todayInTunis();
  protected readonly form = viewChild.required(WeekTaskComponent);
  protected readonly week = signal(mondayOf(this.now));
  protected readonly site = signal('');
  protected readonly page = signal<WeekPage | null>(null);
  protected readonly failed = signal(false);
  protected readonly exporting = signal(false);
  protected readonly busy = signal('');
  /** The work that waits for its cause. */
  protected readonly why = signal<{ id: string; result: WeekResult } | null>(null);
  protected readonly days = DAYS;
  protected readonly results = RESULTS;
  protected readonly has = hasDay;
  protected readonly daysText = daysSay;
  protected readonly quantity = quantitySay;
  protected readonly name = computed(() => weekName(this.week(), this.now));
  protected readonly range = computed(() => { const w = this.week(), sunday = new Date(w + 'T12:00:00Z'); sunday.setUTCDate(sunday.getUTCDate() + 6); return `du ${dateText(w)} au ${dateText(sunday.toISOString().slice(0, 10))}`; });
  protected readonly started = computed(() => this.week() <= this.now);
  /** 0 = Monday; -1: another week. */
  protected readonly today = computed(() => this.week() === mondayOf(this.now) ? (new Date(this.now + 'T12:00:00Z').getUTCDay() + 6) % 7 : -1);
  protected readonly groups = computed(() => byWho(this.page()?.tasks ?? []));
  protected readonly blocks = computed(() => (this.page()?.sees ?? []).map(blockLine));
  protected readonly say = computed(() => weekSay(this.page()?.tasks ?? []));
  protected readonly kept = computed(() => { const p = this.page(); return p ? keptSay(p) : ''; });

  constructor() {
    this.route.queryParamMap.pipe(takeUntilDestroyed()).subscribe(p => {
      const w = p.get('semaine') ?? '';
      this.week.set(mondayOf(/^\d{4}-\d{2}-\d{2}$/.test(w) && !Number.isNaN(Date.parse(w)) ? w : this.now));
      this.site.set(p.get('chantier') ?? '');
      this.why.set(null);
      this.load();
    });
  }

  protected plus(n: number): string { return mondayOf(this.week(), n); }
  protected go(params: Record<string, string>): void { void this.router.navigate([], { relativeTo: this.route, queryParams: params, queryParamsHandling: 'merge' }); }
  private asked(): Record<string, string> { return { week: this.week(), ...(this.site() ? { projectId: this.site() } : {}) }; }
  protected load(): void {
    this.failed.set(false);
    this.request?.unsubscribe();
    this.request = this.api.page(this.asked()).pipe(takeUntilDestroyed(this.gone)).subscribe({ next: p => this.page.set(p), error: () => this.failed.set(true) });
  }

  protected answer(t: WeekTask, result: WeekResult | null, cause: string | null = null): void {
    if (this.busy()) return;
    this.busy.set(t.id);
    this.api.answer(t, result, cause).pipe(takeUntilDestroyed(this.gone)).subscribe({ next: () => { this.busy.set(''); this.why.set(null); this.load(); }, error: err => this.refused(err) });
  }
  protected copy(): void {
    const p = this.page()!;
    this.busy.set('copy');
    this.api.copy(p.projectId!, p.week).pipe(takeUntilDestroyed(this.gone)).subscribe({ next: () => { this.busy.set(''); this.load(); }, error: err => this.refused(err) });
  }
  private refused(err: unknown): void { this.busy.set(''); this.msgs.add({ severity: 'error', summary: serverMessage(err, 'Rien n\'est enregistré. Réessayez.') }); this.load(); }

  protected print(): void { window.print(); }
  protected excel(): void {
    this.exporting.set(true);
    this.api.export(this.asked()).pipe(takeUntilDestroyed(this.gone)).subscribe({ next: b => { this.exporting.set(false); saveFile(b, `semaine-${this.week()}.xlsx`); }, error: () => { this.exporting.set(false); this.msgs.add({ severity: 'error', summary: 'L\'Excel n\'a pas pu être fait. Réessayez.' }); } });
  }
}
