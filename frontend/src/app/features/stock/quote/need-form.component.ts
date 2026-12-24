import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed, toSignal } from '@angular/core/rxjs-interop';
import { ActivatedRoute, Router } from '@angular/router';
import { catchError, of } from 'rxjs';
import { serverMessage } from '@app/core/services/bank.service';
import { ProjectService } from '@app/core/services/project.service';
import { StockService } from '@app/core/services/stock.service';
import { DateInputComponent } from '@app/shared/forms/date-input.component';
import { FieldComponent } from '@app/shared/forms/field.component';
import { Unsaved } from '@app/shared/forms/leave.guard';
import { PickComponent, PickOption } from '@app/shared/forms/pick.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { PageComponent } from '@app/shared/ui/page.component';
import { ItemCreateComponent } from '../catalogue/item-create.component';
import { Need, QuoteApi } from './quote.api';

interface NeedDraft { itemId: string | null; name: string; unit: string; quantity: number | null }
const empty = (): NeedDraft => ({ itemId: null, name: '', unit: '', quantity: null });

/** « Nouveau besoin »: our materials and our quantities. Every quote is compared on them (DV7). */
@Component({
  selector: 'app-need-form',
  imports: [ButtonComponent, DateInputComponent, FieldComponent, IconComponent, ItemCreateComponent, PageComponent, PickComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { '(input)': 'touched.set(true)', '(window:beforeunload)': 'dirty() && $event.preventDefault()' },
  template: `
    <hydra-page [title]="id ? 'Modifier le besoin' : 'Nouveau besoin'" sub="Les devis seront comparés sur ces quantités, jamais sur celles du fournisseur.">
      <form (submit)="$event.preventDefault()" novalidate>
        <div class="two">
          <hydra-field label="Nom du besoin" for="n-object" [error]="errors().object">
            <input #o id="n-object" class="hy-input" maxlength="120" autocomplete="off" placeholder="Conduites de la zone nord" [value]="object()" (input)="object.set(o.value)" />
          </hydra-field>
          <hydra-field label="Chantier" for="n-site" [error]="errors().site">
            <hydra-pick inputId="n-site" [options]="siteOptions()" [chosen]="siteName()" [invalid]="!!errors().site" placeholder="Choisir le chantier" (picked)="site.set($event?.id ?? null); touched.set(true)" />
          </hydra-field>
          <hydra-field label="Nécessaire le" for="n-day" [optional]="true" help="HYDRA dit quel fournisseur arrive trop tard."><hydra-date-input inputId="n-day" [value]="day()" (valueChange)="day.set($event); touched.set(true)" /></hydra-field>
        </div>
        <h2>Ce qu'il faut</h2>
        <ul>
          @for (l of lines(); track $index; let i = $index) {
            <li>
              <div class="name"><label [for]="'n-item-' + i">Article</label>
                <hydra-pick [inputId]="'n-item-' + i" [options]="options()" [chosen]="l.name" placeholder="Choisir l'article" emptyText="Aucun article de ce nom." [addWord]="create.word" (add)="for.set(i); create.start()" (picked)="choose(i, $event)" /></div>
              <div class="qty"><label [for]="'n-qty-' + i">Quantité{{ l.unit ? ' (' + l.unit + ')' : '' }}</label>
                <input #q class="hy-input" type="number" inputmode="decimal" min="0" step="any" [id]="'n-qty-' + i" [value]="l.quantity ?? ''" (input)="set(i, { quantity: q.value === '' ? null : +q.value })" (wheel)="q.blur()" /></div>
              @if (lines().length > 1) { <hydra-button kind="quiet" icon="close" [label]="'Retirer la ligne ' + (i + 1)" (press)="drop(i)" /> }
            </li>
          }
        </ul>
        <hydra-button icon="add" label="Ajouter un article" (press)="add()" />
        @if (errors().lines) { <p class="bad" role="alert"><hydra-icon name="late" /> {{ errors().lines }}</p> }
        @if (refused()) { <p class="bad" role="alert"><hydra-icon name="refused" /> {{ refused() }}</p> }
        <hydra-button kind="main" icon="approve" label="Enregistrer le besoin" [busy]="busy()" [disabled]="!!id && !old()" (press)="save()" />
      </form>
      <app-item-create #create (chosen)="set(for(), { itemId: $event.id, name: $event.name, unit: $event.uom })" />
    </hydra-page>
  `,
  styles: `
    form { display: grid; justify-items: start; gap: var(--hy-4); max-width: 820px; }
    .two { display: grid; grid-template-columns: 1fr 1fr; gap: var(--hy-4); align-items: start; width: 100%; }
    h2 { margin: 0; font-size: var(--hy-text-l); }
    ul { display: grid; gap: var(--hy-3); width: 100%; margin: 0; padding: 0; list-style: none; }
    li { display: flex; flex-wrap: wrap; align-items: end; gap: var(--hy-3); padding: var(--hy-3) var(--hy-4); border: 1px solid var(--hy-line); border-radius: var(--hy-r); background: var(--hy-surface); }
    .name { flex: 1 1 300px; min-width: 0; }
    .qty { flex: 0 1 160px; }
    .qty input { width: 100%; text-align: right; appearance: textfield; }
    label { display: block; margin-bottom: var(--hy-1); font-size: var(--hy-text-s); color: var(--hy-ink-2); }
    .bad { margin: 0; font-weight: 600; color: var(--hy-bad); }
    @media (max-width: 640px) { .two { grid-template-columns: minmax(0, 1fr); } }
  `,
})
export class NeedFormComponent implements Unsaved {
  private readonly api = inject(QuoteApi);
  private readonly stock = inject(StockService);
  private readonly router = inject(Router);

  protected readonly id = inject(ActivatedRoute).snapshot.paramMap.get('id');
  protected readonly old = signal<Need | null>(null);
  protected readonly object = signal('');
  protected readonly site = signal<string | null>(null);
  protected readonly day = signal('');
  protected readonly lines = signal<NeedDraft[]>([empty()]);
  /** The line that asked for a new article. */
  protected readonly for = signal(0);
  protected readonly touched = signal(false);
  protected readonly tried = signal(false);
  protected readonly busy = signal(false);
  protected readonly refused = signal('');

  private readonly sites = toSignal(inject(ProjectService).carriers().pipe(catchError(() => of([]))), { initialValue: [] });
  protected readonly siteOptions = computed<PickOption[]>(() => this.sites().map(p => ({ id: p.id, label: p.name, icon: 'site' })));
  protected readonly siteName = computed(() => this.sites().find(p => p.id === this.site())?.name ?? this.old()?.projectName ?? '');
  protected readonly options = computed<PickOption[]>(() => this.stock.items().filter(i => i.active).map(i => ({ id: i.id, label: i.name, detail: [i.code, i.uom].filter(Boolean).join(' · ') })));
  private readonly filled = computed(() => this.lines().filter(l => l.itemId || l.quantity));
  private readonly problems = computed(() => {
    const p: { object?: string; site?: string; lines?: string } = {}, ids = this.filled().map(l => l.itemId);
    if (this.object().trim().length < 3) p.object = 'Donnez un nom au besoin.';
    if (!this.site()) p.site = 'Choisissez le chantier.';
    if (!this.filled().length) p.lines = 'Ajoutez au moins un article.';
    else if (this.filled().some(l => !l.itemId)) p.lines = "Une ligne n'a pas d'article.";
    else if (this.filled().some(l => !l.quantity || l.quantity <= 0)) p.lines = "Une ligne n'a pas de quantité.";
    else if (new Set(ids).size < ids.length) p.lines = 'Un article est écrit deux fois : mettez la quantité totale sur une seule ligne.';
    return p;
  });
  protected readonly errors = computed(() => this.tried() ? this.problems() : {});

  constructor() {
    this.stock.loadItems().pipe(takeUntilDestroyed()).subscribe();
    if (this.id) this.api.compare(this.id).pipe(takeUntilDestroyed()).subscribe({
      next: ({ request: n }) => {
        this.old.set(n);
        this.object.set(n.object);
        this.site.set(n.projectId);
        this.day.set(n.neededOn ?? '');
        this.lines.set(n.lines.map(l => ({ itemId: l.itemId, name: l.item, unit: l.unit, quantity: l.quantity })));
      },
      error: e => this.refused.set(serverMessage(e, 'Impossible de lire ce besoin.')),
    });
  }

  dirty(): boolean { return this.touched(); }
  protected set(i: number, change: Partial<NeedDraft>): void { this.touched.set(true); this.lines.update(all => all.map((l, n) => n === i ? { ...l, ...change } : l)); }
  protected choose(i: number, o: PickOption | null): void { const x = this.stock.items().find(s => s.id === o?.id); this.set(i, { itemId: x?.id ?? null, name: x?.name ?? '', unit: x?.uom ?? '' }); }
  protected add(): void { this.lines.update(all => [...all, empty()]); }
  protected drop(i: number): void { this.touched.set(true); this.lines.update(all => all.filter((_, n) => n !== i)); }

  protected save(): void {
    this.tried.set(true);
    if (Object.keys(this.problems()).length || this.busy()) return;
    this.busy.set(true);
    this.refused.set('');
    this.api.saveNeed(this.id, { projectId: this.site(), object: this.object().trim(), neededOn: this.day() || null, version: this.old()?.version ?? null,
      lines: this.filled().map(l => ({ itemId: l.itemId, quantity: l.quantity })) }).subscribe({
      next: r => { this.busy.set(false); this.touched.set(false); void this.router.navigate(['/stock/a-comparer', r.request.id]); },
      error: e => { this.busy.set(false); this.refused.set(serverMessage(e, 'Enregistrement impossible. Réessayez dans un instant.')); },
    });
  }
}
