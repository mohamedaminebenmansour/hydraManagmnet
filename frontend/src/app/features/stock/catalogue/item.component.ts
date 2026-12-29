import { ChangeDetectionStrategy, Component, computed, inject, signal, viewChild } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { ActivatedRoute, Router } from '@angular/router';
import { MessageService } from 'primeng/api';
import { Observable, map } from 'rxjs';
import { AuthService } from '@app/core/auth.service';
import { ItemAlias } from '@app/core/models/stock.model';
import { PERM } from '@app/core/permissions';
import { serverMessage } from '@app/core/services/bank.service';
import { StockService } from '@app/core/services/stock.service';
import { Unsaved } from '@app/shared/forms/leave.guard';
import { HistoryComponent } from '@app/shared/history/history.component';
import { AskService } from '@app/shared/ui/ask.service';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { ErrorComponent } from '@app/shared/ui/error.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { PageComponent } from '@app/shared/ui/page.component';
import { PanelComponent } from '@app/shared/ui/panel.component';
import { StatusComponent } from '@app/shared/ui/status.component';
import { CatalogueApi, ItemSheet, OtherItem } from './catalogue.api';
import { ItemFormComponent } from './item-form.component';
import { LoadingComponent } from '@app/shared/ui/loading.component';

/** One article (T136): what it is, our code, what the suppliers call it. New, read or corrected on the same page. */
@Component({
  selector: 'app-item',
  imports: [LoadingComponent, ButtonComponent, ErrorComponent, HistoryComponent, IconComponent, ItemFormComponent, PageComponent, PanelComponent, StatusComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { '(window:beforeunload)': 'dirty() && $event.preventDefault()' },
  template: `
    @if (failed()) { <hydra-error [text]="failed()" (retry)="load()" /> }
    @else if (!id()) {
      <hydra-page title="Nouvel article" sub="Dites ce que c'est : HYDRA écrit le nom et le code.">
        <section class="box"><app-item-form (saved)="created($event)" (existing)="go($event)" (cancelled)="back()" /></section>
      </hydra-page>
    } @else if (item(); as i) {
      <hydra-page [title]="i.name" [sub]="(i.code ? 'Code ' + i.code + ' · ' : '') + 'en ' + i.unit + (i.familyName ? ' · ' + i.familyName : '')">
        @if (!i.active) { <hydra-status action tone="off" label="Retiré" /> }
        @else if (!i.familyId) { <hydra-status action tone="info" label="Sans famille" /> }
        @else if (i.toComplete) { <hydra-status action tone="wait" label="À compléter" /> }
        @if (editing()) {
          <section class="box"><app-item-form [item]="i" (saved)="corrected($event)" (existing)="go($event)" (cancelled)="editing.set(false)" /></section>
        } @else {
          <div class="stack">
            @if (!i.familyId) { <p class="say"><hydra-icon name="info" /> <span>Cet article n'a qu'un nom. Avec une famille et ses caractéristiques, HYDRA le reconnaît sur les devis et évite les doublons.</span></p> }
            @if (i.traits.length) {
              <section class="box" aria-label="Caractéristiques"><dl>
                @for (t of i.traits; track t.traitId) {
                  <div><dt>{{ t.label }}</dt><dd [class.wait]="t.missing">{{ t.shown ?? (t.missing ? 'À compléter' : 'Non précisé') }}</dd></div>
                }
                @if (i.brand) { <div><dt>Marque imposée</dt><dd>{{ i.brand }}<small>{{ i.brandReason }}</small></dd></div> }
                @if (i.oldCodes.length) { <div><dt>Anciens codes, toujours reconnus</dt><dd>{{ i.oldCodes.join(', ') }}</dd></div> }
              </dl></section>
            }
            <div class="acts">
              @if (writes) {
                <hydra-button [kind]="i.familyId && !i.toComplete ? 'plain' : 'main'" icon="sign" [label]="i.familyId ? 'Corriger' : 'Donner une famille'" (press)="editing.set(true)" />
                <hydra-button icon="sign" label="Changer le code" (press)="code.set(i.code ?? ''); refused.set(''); coding.set(true)" />
                @if (i.active) { <hydra-button kind="quiet" icon="remove" label="Retirer de la liste" (press)="stop(i)" /> }
                @else { <hydra-button icon="redo" label="Remettre dans la liste" (press)="act(api.active(i.id, true), 'Article remis')" /> }
              }
              <hydra-button kind="quiet" icon="history" label="Historique" (press)="history.set(true)" />
            </div>
            @if (refused() && !coding()) { <p class="bad" role="alert"><hydra-icon name="refused" /> {{ refused() }}</p> }

            @if (i.supplierNames; as all) {
              <section class="box"><h2>Chez les fournisseurs</h2>
                @if (!all.length) { <p class="hint">Aucun pour l'instant. HYDRA retient le nom quand vous vérifiez un devis.</p> }
                <ul>@for (n of all; track $index) {
                  <li><strong>{{ n.supplier }}</strong><span>{{ n.name }}</span><small>1 {{ n.unit || i.unit }} = {{ n.factor.replace('.', ',') }} {{ i.unit }}</small></li> }</ul>
              </section>
            }
            <section class="box"><h2>Autres noms sur le chantier</h2>
              <p class="hint">Avec ces mots, on retrouve aussi cet article.</p>
              <ul>@for (a of aliases(); track a.id) {
                <li><span>{{ a.alias }}</span>@if (names) { <hydra-button kind="quiet" icon="close" [label]="'Enlever « ' + a.alias + ' »'" (press)="unname(a)" /> }</li> }</ul>
              @if (names) {
                <div class="line"><label for="i-alias">Ajouter un nom</label><input #x id="i-alias" class="hy-input" maxlength="120" autocomplete="off" (keydown.enter)="name(x)" /><hydra-button icon="add" label="Ajouter" (press)="name(x)" /></div>
              }
            </section>
          </div>
        }
      </hydra-page>
      <hydra-panel title="Changer le code" kind="window" [(open)]="coding">
        <div class="coding"><label for="i-code">Code</label><input #c id="i-code" class="hy-input" maxlength="40" autocomplete="off" [value]="code()" (input)="code.set(c.value)" />
          <p class="hint">L'ancien code retrouve toujours cet article et n'est jamais donné à un autre.</p>
          @if (refused()) { <p class="bad" role="alert"><hydra-icon name="refused" /> {{ refused() }}</p> }</div>
        <hydra-button foot label="Annuler" (press)="coding.set(false)" />
        <hydra-button foot kind="main" icon="approve" label="Changer" [busy]="busy()" [disabled]="code().trim().length < 2" why="Écrivez au moins 2 lettres." (press)="act(api.code(i.id, code()), 'Code changé')" />
      </hydra-panel>
      <hydra-panel [title]="'Historique : ' + i.name" [(open)]="history"><hydra-history kind="ITEM" [id]="i.id" [open]="history()" /></hydra-panel>
    } @else { <hydra-loading shape="page" /> }
  `,
  styles: `
    .stack { display: grid; grid-template-columns: minmax(0, 1fr); gap: var(--hy-4); max-width: 900px; }
    .box { display: grid; gap: var(--hy-3); max-width: 900px; padding: var(--hy-4); border: 1px solid var(--hy-line); border-radius: var(--hy-r); background: var(--hy-surface); }
    h2, p, dl, dd, ul { margin: 0; }
    h2 { font-size: var(--hy-text-l); }
    dl { display: grid; grid-template-columns: repeat(auto-fill, minmax(min(190px, 100%), 1fr)); gap: var(--hy-3) var(--hy-4); }
    dt, small, .hint { color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    dd { font-weight: 600; overflow-wrap: anywhere; }
    small { display: block; font-weight: 400; }
    ul { display: grid; padding: 0; list-style: none; }
    li { display: flex; flex-wrap: wrap; align-items: center; gap: var(--hy-1) var(--hy-3); min-height: var(--hy-touch); border-top: 1px solid var(--hy-line); }
    li span { flex: 1 1 200px; overflow-wrap: anywhere; }
    .acts, .line { display: flex; flex-wrap: wrap; align-items: center; gap: var(--hy-2); }
    .line input { flex: 1 1 200px; }
    .coding { display: grid; gap: var(--hy-2); }
    .say, .bad { display: flex; gap: var(--hy-2); }
    .wait { color: var(--hy-wait); }
    .bad { color: var(--hy-bad); font-weight: 600; }
  `,
})
export class ItemComponent implements Unsaved {
  protected readonly api = inject(CatalogueApi);
  private readonly stock = inject(StockService);
  private readonly auth = inject(AuthService);
  private readonly router = inject(Router);
  private readonly asker = inject(AskService);
  private readonly msgs = inject(MessageService);
  private readonly form = viewChild(ItemFormComponent);

  protected readonly writes = this.auth.can(PERM.ITEM_WRITE);
  protected readonly names = this.writes || this.auth.can(PERM.STOCK_ADMIN);
  protected readonly id = toSignal(inject(ActivatedRoute).paramMap.pipe(map(p => { const id = p.get('id'); queueMicrotask(() => this.load()); return id; })), { initialValue: null });
  protected readonly item = signal<ItemSheet | null>(null);
  protected readonly aliases = signal<ItemAlias[]>([]);
  protected readonly editing = signal(false);
  protected readonly coding = signal(false);
  protected readonly history = signal(false);
  protected readonly code = signal('');
  protected readonly busy = signal(false);
  protected readonly failed = signal('');
  protected readonly refused = signal('');
  private readonly typing = computed(() => this.form()?.touched() ?? false);

  dirty(): boolean { return this.typing(); }

  protected load(): void {
    const id = this.id();
    this.item.set(null);
    this.failed.set('');
    this.refused.set('');
    this.editing.set(false);
    if (!id) return;
    this.api.one(id).subscribe({ next: i => this.item.set(i), error: e => this.failed.set(serverMessage(e, 'Impossible de lire cet article.')) });
    this.stock.listAliases(id).subscribe(a => this.aliases.set(a));
  }

  protected created(i: ItemSheet): void { this.stock.loadItems(true).subscribe(); this.said('Article créé', i.name); this.go(i); }
  protected corrected(i: ItemSheet): void {
    this.item.set(i);
    this.editing.set(false);
    this.stock.loadItems(true).subscribe();
    this.stock.listAliases(i.id).subscribe(a => this.aliases.set(a));
    this.said('Article corrigé', i.name);
  }
  protected go(o: OtherItem | ItemSheet): void { void this.router.navigate(['/stock/articles', o.id]); }
  protected back(): void { void this.router.navigate(['/stock/articles']); }

  protected async stop(i: ItemSheet): Promise<void> {
    if (await this.asker.ask({ title: 'Retirer cet article ?', text: 'Il ne sera plus proposé. Son stock, ses commandes et ses prix restent, et vous pouvez le remettre.', yes: 'Oui, retirer', danger: true })) this.act(this.api.active(i.id, false), 'Article retiré');
  }

  protected act(call: Observable<ItemSheet>, said: string): void {
    if (this.busy()) return;
    this.busy.set(true);
    this.refused.set('');
    call.subscribe({
      next: i => { this.busy.set(false); this.coding.set(false); this.item.set(i); this.stock.loadItems(true).subscribe(); this.said(said, i.name); },
      error: e => { this.busy.set(false); this.refused.set(serverMessage(e, 'Action impossible. Réessayez dans un instant.')); },
    });
  }

  protected name(box: HTMLInputElement): void {
    const alias = box.value.trim();
    if (alias) this.stock.createAlias(this.id()!, { alias }).subscribe(a => { if (a) { this.aliases.update(all => [...all, a]); box.value = ''; } });
  }
  protected unname(a: ItemAlias): void { this.stock.deleteAlias(this.id()!, a.id).subscribe(ok => { if (ok) this.aliases.update(all => all.filter(x => x.id !== a.id)); }); }

  private said(summary: string, detail: string): void { this.msgs.add({ severity: 'success', summary, detail }); }
}
