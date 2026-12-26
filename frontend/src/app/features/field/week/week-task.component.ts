import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, input, output, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { MessageService } from 'primeng/api';
import { serverMessage } from '@app/core/services/bank.service';
import { FieldComponent } from '@app/shared/forms/field.component';
import { PickComponent, PickOption } from '@app/shared/forms/pick.component';
import { AskService } from '@app/shared/ui/ask.service';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { PanelComponent } from '@app/shared/ui/panel.component';
import { num } from '../site-day-words';
import { WeekApi, WeekPage, WeekTask, WeekWrite } from './week.api';
import { DAYS, USUAL_DAYS, daysSay, hasDay } from './week-words';

type Typed = Omit<WeekWrite, 'quantity' | 'projectId' | 'week'> & { quantity: string };
const EMPTY = (): Typed => ({ id: crypto.randomUUID(), what: '', articleId: null, teamId: null, contractId: null, days: USUAL_DAYS, quantity: '', uom: null, missing: '', missingBy: null, version: null });

/** T228: one work of the week. The article fills the words and the unit; the days are touched; « il manque » has somebody in charge. « Ajouter et continuer » keeps the panel open. */
@Component({
  selector: 'app-week-task',
  imports: [ButtonComponent, FieldComponent, PanelComponent, PickComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-panel [title]="t().version === null ? 'Ajouter un travail' : 'Modifier le travail'" [(open)]="open" [dirty]="dirty()">
      <div class="form">
        @if (articles().length) {
          <hydra-field label="Article du bordereau" for="wt-article" [optional]="true"><hydra-pick inputId="wt-article" [options]="articles()" [chosen]="articleName()" placeholder="Chercher un article" (picked)="article($event)" /></hydra-field>
        }
        <hydra-field label="Travail" for="wt-what" help="En mots simples : où, et quoi."><input #w id="wt-what" class="hy-input" maxlength="200" autocomplete="off" placeholder="Ex. : pose DN 110, rue de l'école" [value]="t().what ?? ''" (input)="set({ what: w.value })" /></hydra-field>
        <hydra-field label="Qui" for="wt-who"><select #q id="wt-who" class="hy-input" (change)="who(q.value)">
          <option value="">Pas encore choisi</option>
          @if (page().teams.length) { <optgroup label="Nos équipes">@for (x of page().teams; track x.id) { <option [value]="'T' + x.id" [selected]="x.id === t().teamId">{{ x.name }}</option> }</optgroup> }
          @if (page().contracts.length) { <optgroup label="Sous-traitants">@for (x of page().contracts; track x.id) { <option [value]="'C' + x.id" [selected]="x.id === t().contractId">{{ x.name }}</option> }</optgroup> }
        </select></hydra-field>
        <fieldset><legend>Jours : {{ say(t().days) || 'aucun' }}</legend>
          <div class="days">@for (d of days; track d; let i = $index) { <button type="button" [class.on]="has(t().days, i)" [attr.aria-pressed]="has(t().days, i)" [attr.aria-label]="d" (click)="set({ days: flip(i) })">{{ d.slice(0, 3) }}</button> }</div></fieldset>
        <div class="two">
          <hydra-field label="Quantité prévue" for="wt-q" [optional]="true"><input #n id="wt-q" class="hy-input num" inputmode="decimal" [value]="t().quantity" (input)="set({ quantity: n.value })" /></hydra-field>
          <hydra-field label="Unité" for="wt-u" [optional]="true"><input #u id="wt-u" class="hy-input" maxlength="20" placeholder="ml, m³…" [value]="t().uom ?? ''" (input)="set({ uom: u.value })" /></hydra-field>
        </div>
        <hydra-field label="Que manque-t-il pour commencer ?" for="wt-miss" [optional]="true" help="Matériel, autorisation, plan, engin… Sinon, laissez vide."><input #m id="wt-miss" class="hy-input" maxlength="200" [value]="t().missing ?? ''" (input)="set({ missing: m.value })" /></hydra-field>
        @if (t().missing?.trim() && page().people.length) {
          <hydra-field label="Qui s'en occupe" for="wt-by" [optional]="true"><select #b id="wt-by" class="hy-input" (change)="set({ missingBy: b.value || null })">
            <option value="">Pas encore choisi</option>@for (x of page().people; track x.id) { <option [value]="x.id" [selected]="x.id === t().missingBy">{{ x.name }}</option> }</select></hydra-field>
        }
        @if (problem()) { <p class="bad" role="alert">{{ problem() }}</p> }
        @if (t().version !== null && !answered()) { <div><hydra-button kind="quiet" icon="remove" label="Retirer ce travail" (press)="remove()" /></div> }
      </div>
      @if (t().version === null) { <hydra-button foot icon="add" label="Ajouter et continuer" [busy]="busy()" (press)="save(true)" /> }
      <hydra-button foot kind="main" icon="ok" [label]="t().version === null ? 'Ajouter' : 'Enregistrer'" [busy]="busy()" (press)="save(false)" />
    </hydra-panel>
  `,
  styles: `
    .form { display: grid; gap: var(--hy-4); }
    .two { display: grid; grid-template-columns: 1fr 1fr; gap: var(--hy-3); }
    .num { text-align: end; }
    fieldset { margin: 0; padding: 0; border: 0; min-width: 0; }
    legend { margin-bottom: var(--hy-1); padding: 0; font-weight: 600; }
    .days { display: grid; grid-template-columns: repeat(7, minmax(0, 1fr)); gap: var(--hy-1); }
    .days button { min-height: var(--hy-touch); padding: 0; border: 1px solid var(--hy-field-line); border-radius: var(--hy-r); background: var(--hy-surface); color: var(--hy-ink); font: 600 var(--hy-text)/1 var(--hy-font); cursor: pointer; }
    .days .on { border-color: var(--hy-brand); background: var(--hy-brand); color: var(--hy-on-brand); }
    button:focus-visible { outline: 3px solid var(--hy-focus); outline-offset: 1px; }
    .bad { margin: 0; color: var(--hy-bad); font-weight: 600; }
  `,
})
export class WeekTaskComponent {
  private readonly api = inject(WeekApi);
  private readonly msgs = inject(MessageService);
  private readonly asker = inject(AskService);
  private readonly gone = inject(DestroyRef);
  readonly page = input.required<WeekPage>();
  readonly saved = output<void>();

  protected readonly open = signal(false);
  protected readonly t = signal<Typed>(EMPTY());
  protected readonly dirty = signal(false);
  protected readonly answered = signal(false);
  protected readonly busy = signal(false);
  protected readonly problem = signal('');
  protected readonly days = DAYS;
  protected readonly has = hasDay;
  protected readonly say = daysSay;
  protected readonly articles = computed<PickOption[]>(() => this.page().articles.map(a => ({ id: a.id, label: a.label, detail: a.unit ?? undefined })));
  protected readonly articleName = computed(() => this.page().articles.find(a => a.id === this.t().articleId)?.label ?? '');

  /** task null: a new one. */
  show(task: WeekTask | null): void {
    this.t.set(task ? { ...task, quantity: task.quantity == null ? '' : String(task.quantity).replace('.', ',') } : EMPTY());
    this.answered.set(!!task?.result);
    this.problem.set('');
    this.dirty.set(false);
    this.open.set(true);
  }
  protected set(part: Partial<Typed>): void { this.t.update(t => ({ ...t, ...part })); this.dirty.set(true); }
  protected flip(i: number): number { return this.t().days ^ (1 << i); }
  protected who(v: string): void { this.set({ teamId: v[0] === 'T' ? v.slice(1) : null, contractId: v[0] === 'C' ? v.slice(1) : null }); }
  /** The words of the article are only a start: what the person typed stays. */
  protected article(o: PickOption | null): void {
    const a = this.page().articles.find(x => x.id === o?.id), before = this.articleName(), typed = this.t().what?.trim() ?? '';
    this.set({ articleId: a?.id ?? null, uom: a?.unit ?? this.t().uom, what: a && (!typed || typed === before) ? a.label.slice(0, 200) : typed });
  }

  protected save(again: boolean): void {
    const t = this.t(), p = this.page(), quantity = t.quantity.trim() ? num(t.quantity) : null;
    const wrong = !t.articleId && (t.what?.trim().length ?? 0) < 3 ? 'Dites le travail, ou choisissez un article.' : !t.days ? 'Touchez au moins un jour.' : quantity !== null && !(quantity > 0) ? 'La quantité est un nombre plus grand que zéro.' : '';
    this.problem.set(wrong);
    if (wrong || this.busy()) return;
    this.busy.set(true);
    const body: WeekWrite = { id: t.id, projectId: p.projectId!, week: p.week, what: t.what?.trim() || null, articleId: t.articleId, teamId: t.teamId, contractId: t.contractId, days: t.days, quantity, uom: t.uom?.trim() || null,
      missing: t.missing?.trim() || null, missingBy: t.missing?.trim() ? t.missingBy : null, version: t.version };
    this.api.save(body).pipe(takeUntilDestroyed(this.gone)).subscribe({
      next: () => {
        this.busy.set(false);
        this.dirty.set(false);
        this.msgs.add({ severity: 'success', summary: 'Travail enregistré' });
        if (again) this.t.set({ ...EMPTY(), teamId: t.teamId, contractId: t.contractId, days: t.days }); else this.open.set(false);
        this.saved.emit();
      },
      error: err => { this.busy.set(false); this.problem.set(serverMessage(err, 'Rien n\'est enregistré. Réessayez.')); },
    });
  }

  protected async remove(): Promise<void> {
    if (!await this.asker.ask({ title: 'Retirer ce travail de la semaine ?', text: this.t().what ?? '', yes: 'Retirer', danger: true })) return;
    this.api.remove(this.t().id).pipe(takeUntilDestroyed(this.gone)).subscribe({
      next: () => { this.dirty.set(false); this.open.set(false); this.saved.emit(); },
      error: err => this.problem.set(serverMessage(err, 'Rien n\'est retiré. Réessayez.')),
    });
  }
}
