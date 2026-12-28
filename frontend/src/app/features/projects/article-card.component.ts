import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, input, output, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { Observable } from 'rxjs';
import { BordereauLine } from '@app/core/models/bordereau.model';
import { serverMessage } from '@app/core/services/bank.service';
import { FieldComponent } from '@app/shared/forms/field.component';
import { MoneyInputComponent } from '@app/shared/forms/money-input.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { moneyText } from '@app/shared/ui/money.component';
import { PanelComponent } from '@app/shared/ui/panel.component';
import { ArticleHandApi, ArticleMark, HandResult, qtyText } from './article-hand.api';

/** T91: one article of the bordereau: what is recorded on it, its price, and « Retirer » (never used) or « Arrêter » (already used). */
@Component({
  selector: 'app-article-card',
  imports: [ButtonComponent, FieldComponent, IconComponent, MoneyInputComponent, PanelComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-panel [title]="line()?.articleNo ? 'Article ' + line()!.articleNo : 'Article'" [(open)]="open">
      @if (line(); as l) { @if (mark(); as m) {
        <div class="stack">
          <header>
            <strong>{{ l.designation }}</strong>
            <small>{{ l.sectionPath.join(' / ') }} · {{ l.quantity == null ? 'sans quantité' : qty(l.quantity) + ' ' + (l.unit ?? l.unitRaw ?? '') }}@if (l.unitPrice != null) { à {{ money(l.unitPrice) }} TND HT }</small>
          </header>
          @if (m.stoppedOn) {
            <p class="state"><hydra-icon name="refused" /> <span>Arrêté le {{ day(m.stoppedOn) }} : {{ m.stopReason }}</span></p>
          }
          <p class="uses">{{ uses() }}</p>
          <div><hydra-button icon="read" label="Tout voir sur cet article" [link]="'/projects/' + projectId() + '/articles/' + m.articleId" /></div>
          @if (canWrite()) {
            <section>
              <h3>{{ m.provisional ? 'Prix provisoire' : 'Prix unitaire' }}</h3>
              <p class="hint">{{ m.provisional ? 'Le client ne l\\'a pas encore signé : son montant reste hors du marché.' : 'Les décomptes déjà émis gardent leur prix.' }}</p>
              <hydra-field label="Prix unitaire HT" for="art-card-price"><hydra-money-input inputId="art-card-price" [(value)]="price" (unreadable)="badPrice.set($event)" /></hydra-field>
              <div class="row">
                <hydra-button [kind]="m.provisional ? 'main' : 'plain'" icon="sign" [label]="m.provisional ? 'Prix signé par le client' : 'Changer le prix'" [disabled]="noPrice() || (!m.provisional && price() === l.unitPrice)" [why]="noPrice() ? 'Écrivez un prix.' : 'Le prix n\\'a pas changé.'" [busy]="busy()" (press)="setPrice(false)" />
                <hydra-button [label]="m.provisional ? 'Garder provisoire' : 'Mettre en prix provisoire'" [disabled]="noPrice() || (m.provisional && price() === l.unitPrice)" [why]="noPrice() ? 'Écrivez un prix.' : 'Le prix n\\'a pas changé.'" [busy]="busy()" (press)="setPrice(true)" />
              </div>
            </section>
            <section>
              @if (m.stoppedOn) {
                <h3>Reprendre</h3>
                <p class="hint">L'article est de nouveau proposé sur le chantier, dans les dépenses et les contrats.</p>
                <hydra-button icon="redo" label="Reprendre l'article" [busy]="busy()" (press)="resume()" />
              } @else if (m.uses.used) {
                <h3>Arrêter l'article</h3>
                <p class="hint">Il a une histoire, donc il ne se supprime pas. Arrêté : tout reste compté et facturable, mais il n'est plus proposé pour une saisie, une dépense ou un contrat.</p>
                <hydra-field label="Pourquoi" for="art-stop"><input id="art-stop" class="hy-input" maxlength="300" placeholder="Ex. : supprimé par le client" [value]="reason()" (input)="reason.set($any($event.target).value)" /></hydra-field>
                <hydra-button icon="refused" label="Arrêter l'article" [disabled]="reason().trim().length < 3" why="Écrivez le motif." [busy]="busy()" (press)="stop()" />
              } @else {
                <h3>Retirer l'article</h3>
                <p class="hint">{{ active() ? 'Il n\\'a jamais servi. Il sort du prochain bordereau, préparé en brouillon ; l\\'ancienne version le garde.' : 'Il n\\'a jamais servi. Il sort de ce brouillon.' }}</p>
                <hydra-button icon="remove" label="Retirer du bordereau" [busy]="busy()" (press)="remove()" />
              }
            </section>
          }
          @if (error()) { <p class="bad" role="alert"><hydra-icon name="late" /> {{ error() }}</p> }
        </div>
      } }
    </hydra-panel>
  `,
  styles: `
    .stack, section, header { display: grid; gap: var(--hy-2); justify-items: start; }
    .stack { gap: var(--hy-4); }
    .stack > *, hydra-field { justify-self: stretch; }
    section { padding-block-start: var(--hy-3); border-block-start: 1px solid var(--hy-line); }
    header strong { font-size: var(--hy-text-l); overflow-wrap: anywhere; }
    small, .hint { color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    h3, p { margin: 0; }
    h3 { font-size: var(--hy-text); }
    .uses { padding: var(--hy-2) var(--hy-3); border-radius: var(--hy-r); background: var(--hy-ground); }
    .state, .bad { display: flex; gap: var(--hy-2); font-weight: 600; }
    .state { padding: var(--hy-2) var(--hy-3); border-radius: var(--hy-r); background: var(--hy-wait-soft); color: var(--hy-wait); }
    .bad { color: var(--hy-bad); }
    .row { display: flex; flex-wrap: wrap; gap: var(--hy-2); }
  `,
})
export class ArticleCardComponent {
  readonly projectId = input.required<string>();
  readonly canWrite = input(false);
  /** The version shown is the active one: a change goes in a draft. */
  readonly active = input(false);
  /** The version to show, or null when only the marks changed. */
  readonly changed = output<HandResult | null>();

  private readonly api = inject(ArticleHandApi);
  private readonly gone = inject(DestroyRef);

  protected readonly open = signal(false);
  protected readonly line = signal<BordereauLine | null>(null);
  protected readonly mark = signal<ArticleMark | null>(null);
  protected readonly price = signal<number | null>(null);
  protected readonly badPrice = signal(false);
  protected readonly reason = signal('');
  protected readonly busy = signal(false);
  protected readonly error = signal('');
  protected readonly money = moneyText;
  protected readonly qty = qtyText;
  protected readonly noPrice = computed(() => this.badPrice() || this.price() == null);
  protected readonly uses = computed(() => {
    const u = this.mark()?.uses, l = this.line(), unit = l?.unit ?? l?.unitRaw ?? '';
    if (!u?.used) return 'Jamais utilisé : ni décompte, ni saisie de chantier, ni dépense, ni contrat.';
    const said = [u.billed ? `${qtyText(u.billed)} ${unit} décomptés` : '', u.laid ? `${qtyText(u.laid)} ${unit} acceptés sur le chantier` : '',
      u.expenses ? (u.expenses === 1 ? '1 dépense' : `${u.expenses} dépenses`) : '', u.contracts ? (u.contracts === 1 ? '1 contrat de sous-traitance' : `${u.contracts} contrats de sous-traitance`) : '']
      .filter(Boolean).join(', ');
    return said ? `Déjà utilisé : ${said}.` : 'Déjà utilisé dans une saisie de chantier.';
  });

  show(line: BordereauLine, mark: ArticleMark): void {
    this.line.set(line);
    this.mark.set(mark);
    this.price.set(line.unitPrice == null ? null : Number(line.unitPrice));
    this.badPrice.set(false);
    this.reason.set('');
    this.error.set('');
    this.open.set(true);
  }

  protected day(iso: string): string { return iso.split('-').reverse().join('/'); }
  protected setPrice(provisional: boolean): void {
    this.run(this.api.price(this.projectId(), { versionId: this.line()!.versionId, lineId: this.line()!.id, unitPrice: this.price()!, provisional }));
  }
  protected remove(): void { this.run(this.api.remove(this.projectId(), this.line()!.versionId, this.line()!.id)); }
  protected stop(): void { this.run(this.api.stop(this.projectId(), this.mark()!.articleId, this.reason().trim())); }
  protected resume(): void { this.run(this.api.resume(this.projectId(), this.mark()!.articleId)); }

  private run(call: Observable<HandResult | void>): void {
    this.busy.set(true);
    this.error.set('');
    call.pipe(takeUntilDestroyed(this.gone)).subscribe({
      next: r => { this.busy.set(false); this.open.set(false); this.changed.emit(r || null); },
      error: e => { this.busy.set(false); this.error.set(serverMessage(e, 'Rien n\'est changé. Réessayez.')); },
    });
  }
}
