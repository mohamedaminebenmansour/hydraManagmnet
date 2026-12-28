import { ChangeDetectionStrategy, Component, computed, effect, inject, input, model, output, signal, untracked } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { MessageService } from 'primeng/api';
import { serverMessage } from '@app/core/services/bank.service';
import { FieldComponent } from '@app/shared/forms/field.component';
import { PickComponent } from '@app/shared/forms/pick.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { ErrorComponent } from '@app/shared/ui/error.component';
import { PanelComponent } from '@app/shared/ui/panel.component';
import { qtyText } from '../invoice/match.api';
import { LoadingComponent } from '@app/shared/ui/loading.component';

interface Choice { id: string; label: string; unit: string }
interface Row {
  id: string; itemId: string; item: string; unit: string; articleId: string | null; article: string | null; articleUnit: string | null; articleQuantity: number | null; perUnit: number | null;
  quantity: number; ordered: number;
}

/** How much of each stock item the chantier needs (OC4): a quantity, or so much for one unit of an article of the bordereau. An avenant then changes the need by itself. */
@Component({
  selector: 'app-item-needs',
  imports: [LoadingComponent, ButtonComponent, ErrorComponent, FieldComponent, PanelComponent, PickComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-panel [title]="'Besoins du chantier ' + name()" [(open)]="open" [dirty]="!!typed()">
      <div class="form">
        @if (failed()) { <hydra-error text="Impossible de lire les besoins." (retry)="load()" /> }
        @else if (page(); as p) {
          <p>HYDRA compare chaque commande à ce besoin et prévient quand le total commandé le dépasse.</p>
          @if (!p.rows.length) { <p><strong>Aucun besoin écrit pour l'instant.</strong></p> }
          <ul>
            @for (r of p.rows; track r.id) {
              <li><span><strong>{{ r.item }}</strong> : {{ qty(r.quantity) }} {{ r.unit }}
                <small>{{ r.articleId ? qty(r.perUnit) + ' ' + r.unit + ' × ' + qty(r.articleQuantity) + ' ' + r.articleUnit + ' de ' + r.article : 'quantité saisie' }} · déjà commandé {{ qty(r.ordered) }}</small></span>
                <hydra-button kind="quiet" icon="remove" label="Retirer" [busy]="busy()" (press)="remove(r)" /></li>
            }
          </ul>
          <h3>Ajouter un besoin</h3>
          <hydra-field label="Article du stock" for="in-item"><hydra-pick inputId="in-item" [options]="items()" [chosen]="item()?.label ?? ''" (picked)="item.set(find(p.items, $event?.id))" /></hydra-field>
          <hydra-field label="Pour un article du bordereau" for="in-art" [optional]="true" help="Vide : vous écrivez la quantité totale.">
            <hydra-pick inputId="in-art" [options]="articles()" [chosen]="article()?.label ?? ''" (picked)="article.set(find(p.articles, $event?.id))" /></hydra-field>
          <hydra-field [label]="ask()" for="in-qty"><input #q id="in-qty" class="hy-input" inputmode="decimal" [value]="typed()" (input)="typed.set(q.value)" /></hydra-field>
        } @else { <hydra-loading shape="small" /> }
      </div>
      <hydra-button foot kind="main" icon="add" label="Ajouter ce besoin" [busy]="busy()" [disabled]="!item() || !(amount() > 0)" why="Choisissez l'article et la quantité." (press)="add()" />
    </hydra-panel>
  `,
  styles: `
    .form { display: grid; gap: var(--hy-4); }
    p, h3, ul { margin: 0; }
    p, small { color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    small { display: block; }
    ul { display: grid; gap: var(--hy-2); padding: 0; list-style: none; }
    li { display: flex; justify-content: space-between; align-items: center; gap: var(--hy-3); padding: var(--hy-2) var(--hy-3); border: 1px solid var(--hy-line); border-radius: var(--hy-r); }
  `,
})
export class ItemNeedsComponent {
  readonly project = input.required<string>();
  readonly name = input('');
  readonly open = model(false);
  readonly changed = output<void>();
  private readonly http = inject(HttpClient);
  private readonly msgs = inject(MessageService);
  protected readonly page = signal<{ rows: Row[]; items: Choice[]; articles: Choice[] } | null>(null);
  protected readonly failed = signal(false);
  protected readonly busy = signal(false);
  protected readonly item = signal<Choice | undefined>(undefined);
  protected readonly article = signal<Choice | undefined>(undefined);
  protected readonly typed = signal('');
  protected readonly qty = qtyText;
  protected readonly amount = computed(() => Number(this.typed().replace(/\s/g, '').replace(',', '.')));
  protected readonly items = computed(() => (this.page()?.items ?? []).map(i => ({ id: i.id, label: i.label, detail: i.unit })));
  protected readonly articles = computed(() => (this.page()?.articles ?? []).map(i => ({ id: i.id, label: i.label, detail: i.unit })));
  protected readonly ask = computed(() => {
    const u = this.item()?.unit ?? '', a = this.article();
    return a ? `Combien${u ? ' de ' + u : ''} pour 1 ${a.unit}` : `Quantité nécessaire en tout${u ? ' (' + u + ')' : ''}`;
  });

  constructor() { effect(() => { if (this.open()) untracked(() => this.load()); }); }

  protected find(list: Choice[], id: string | undefined): Choice | undefined { return list.find(c => c.id === id); }

  protected load(): void {
    this.failed.set(false);
    this.http.get<{ rows: Row[]; items: Choice[]; articles: Choice[] }>('/api/item-needs', { params: { projectId: this.project() } }).subscribe({ next: p => this.page.set(p), error: () => this.failed.set(true) });
  }

  protected add(): void {
    const a = this.article();
    this.busy.set(true);
    this.http.post('/api/item-needs', { projectId: this.project(), itemId: this.item()!.id, articleId: a?.id ?? null, perUnit: a ? this.amount() : null, quantity: a ? null : this.amount() })
      .subscribe({ next: () => { this.item.set(undefined); this.article.set(undefined); this.typed.set(''); this.done(); }, error: e => this.fail(e) });
  }

  protected remove(r: Row): void {
    this.busy.set(true);
    this.http.delete(`/api/item-needs/${r.id}`).subscribe({ next: () => this.done(), error: e => this.fail(e) });
  }

  private done(): void { this.busy.set(false); this.load(); this.changed.emit(); }

  private fail(e: unknown): void {
    this.busy.set(false);
    this.msgs.add({ severity: 'error', summary: 'Non enregistré', detail: serverMessage(e, 'Réessayez.'), life: 10000 });
  }
}
