import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, input, output, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { MessageService } from 'primeng/api';
import { serverMessage } from '@app/core/services/bank.service';
import { FieldComponent } from '@app/shared/forms/field.component';
import { PickComponent, PickOption } from '@app/shared/forms/pick.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { PanelComponent } from '@app/shared/ui/panel.component';
import { todayInTunis } from '../field/site-day-words';
import { PlaceApi, WorkLine } from './place.api';
import { num, qty } from './place-words';

/** T254 « Mesurer »: the real number, written by the person who measured. The field stays empty: a number proposed would be signed without a tape. */
@Component({
  selector: 'app-line-measure',
  imports: [ButtonComponent, FieldComponent, PanelComponent, PickComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-panel title="Mesurer" [(open)]="open" [dirty]="!!quantity()">
      @if (line(); as l) {
        <div class="form">
          <p class="tip">Ici on écrit le vrai métrage. Il part « à vérifier » dans les saisies, et compte seulement quand quelqu'un l'accepte.</p>
          <hydra-field label="Étape" for="lm-step"><select #s id="lm-step" class="hy-input" (change)="choose(s.value)">@for (x of l.steps; track x.label) { <option [value]="x.label" [selected]="x.label === step()">{{ x.label }}</option> }</select></hydra-field>
          <div class="two">
            <hydra-field label="Du point" for="lm-from"><select #a id="lm-from" class="hy-input" (change)="from.set(+a.value)">@for (x of l.points; track x.label) { <option [value]="x.pk" [selected]="x.pk === from()">{{ x.label }}</option> }</select></hydra-field>
            <hydra-field label="Au point" for="lm-to"><select #b id="lm-to" class="hy-input" (change)="to.set(+b.value)">@for (x of l.points; track x.label) { <option [value]="x.pk" [selected]="x.pk === to()">{{ x.label }}</option> }</select></hydra-field>
          </div>
          <hydra-field label="Article du bordereau" for="lm-article"><hydra-pick inputId="lm-article" [options]="articles()" [chosen]="articleName()" placeholder="Chercher un article" emptyText="Aucun article : importez le bordereau." (picked)="article.set($event?.id ?? '')" /></hydra-field>
          <hydra-field label="Quantité mesurée" for="lm-q" [help]="help()"><input #q id="lm-q" class="hy-input num" inputmode="decimal" autocomplete="off" [value]="quantity()" (input)="quantity.set(q.value)" /></hydra-field>
          <hydra-field label="Note" for="lm-note" [optional]="true"><input #n id="lm-note" class="hy-input" maxlength="300" placeholder="Mesuré avec qui, comment" [value]="note()" (input)="note.set(n.value)" /></hydra-field>
        </div>
      }
      <hydra-button foot kind="main" icon="send" label="Envoyer à vérifier" [busy]="busy()" [disabled]="!ready()" why="Choisissez le morceau et la ligne du bordereau, puis écrivez la quantité." (press)="save()" />
    </hydra-panel>
  `,
  styles: `
    .form { display: grid; gap: var(--hy-4); }
    .two { display: grid; grid-template-columns: 1fr 1fr; gap: var(--hy-3); }
    .num { text-align: end; }
    .tip { margin: 0; padding: var(--hy-3); border-radius: var(--hy-r); background: var(--hy-info-soft); }
  `,
})
export class LineMeasureComponent {
  private readonly api = inject(PlaceApi);
  private readonly msgs = inject(MessageService);
  private readonly gone = inject(DestroyRef);
  readonly projectId = input.required<string>();
  readonly saved = output<void>();
  protected readonly open = signal(false);
  protected readonly line = signal<WorkLine | null>(null);
  protected readonly step = signal('');
  protected readonly from = signal(0);
  protected readonly to = signal(0);
  protected readonly article = signal('');
  protected readonly articles = signal<PickOption[]>([]);
  protected readonly articleName = computed(() => this.articles().find(a => a.id === this.article())?.label ?? '');
  protected readonly quantity = signal('');
  protected readonly note = signal('');
  protected readonly busy = signal(false);
  protected readonly help = computed(() => this.to() > this.from() ? `Entre ces deux points, le plan dit ${qty(this.to() - this.from())} m.` : 'Le deuxième point doit être plus loin que le premier.');
  protected readonly ready = computed(() => this.to() > this.from() && !!this.article() && (num(this.quantity()) ?? 0) > 0);
  private id = '';

  show(l: WorkLine): void {
    this.id = crypto.randomUUID();
    this.line.set(l);
    this.quantity.set(''); this.note.set('');
    this.choose(l.steps.find(s => s.seen > s.pending + s.accepted)?.label ?? l.steps[0]?.label ?? '');
    this.open.set(true);
    this.api.articles(this.projectId(), todayInTunis()).pipe(takeUntilDestroyed(this.gone)).subscribe({ next: r => this.articles.set(r.articles.map(a => ({ id: a.key, label: a.label }))), error: () => this.articles.set([]) });
  }
  /** From the end of the last measure to the last point seen: nothing to look for. */
  protected choose(label: string): void {
    const l = this.line()!, s = l.steps.find(x => x.label === label), measured = Math.max(l.from, ...(s?.parts ?? []).filter(p => p.state !== 'SEEN').map(p => p.to)), seen = Math.max(l.from, ...(s?.parts ?? []).filter(p => p.state === 'SEEN').map(p => p.to));
    this.step.set(label);
    this.from.set(l.points.filter(p => p.pk <= measured + 0.5).at(-1)?.pk ?? l.from);
    this.to.set(l.points.filter(p => p.pk <= seen + 0.5).at(-1)?.pk ?? l.from);
  }
  protected save(): void {
    if (this.busy()) return;
    this.busy.set(true);
    this.api.measure(this.line()!.id, { id: this.id, step: this.step(), fromPk: this.from(), toPk: this.to(), articleId: this.article(), quantity: num(this.quantity())!, note: this.note() || null }).pipe(takeUntilDestroyed(this.gone)).subscribe({
      next: () => { this.busy.set(false); this.open.set(false); this.msgs.add({ severity: 'success', summary: 'Métrage envoyé, à vérifier' }); this.saved.emit(); },
      error: err => { this.busy.set(false); this.msgs.add({ severity: 'error', summary: serverMessage(err, 'Rien n\'est envoyé. Réessayez.') }); },
    });
  }
}
