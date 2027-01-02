import { ChangeDetectionStrategy, Component, ElementRef, inject, input, output, signal } from '@angular/core';
import { IconComponent } from '@app/shared/ui/icon.component';
import { MoneyComponent } from '@app/shared/ui/money.component';
import { StatusComponent, Tone } from '@app/shared/ui/status.component';

/**
 * One visible row. node: opens and closes; line: the last level, opens a panel; more: « Voir plus »; failed: try again.
 * share: % of the row above, with a bar. proven: % with a proof. A value that means nothing is null, never 0.
 */
export interface TreeRow {
  key: string;
  level: number;
  kind: 'node' | 'line' | 'more' | 'failed';
  label: string;
  sub?: string;
  amount?: number | null;
  share?: number | null;
  proven?: number | null;
  count?: number | null;
  todo?: number;
  open?: boolean;
  busy?: boolean;
  look?: { label: string; tone: Tone };
}

/**
 * A table whose rows open (T28): the name, an amount, its share, what is proven, what is left to check.
 * Keyboard as in the W3C tree grid: up and down move, right opens, left closes or goes up, Entrée opens, Début and Fin.
 * On a phone: the name, the amount and what is left to check; nothing is pushed out on the right.
 */
@Component({
  selector: 'hydra-tree-grid',
  imports: [IconComponent, MoneyComponent, StatusComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <table role="treegrid" [attr.aria-label]="label()">
      <thead><tr>
        <th scope="col">{{ nameLabel() }}</th><th scope="col" class="n">Montant (TND)</th><th scope="col" class="share">Part</th>
        <th scope="col" class="n wide">Prouvé</th><th scope="col" class="n wide">Opérations</th><th scope="col" class="n">À vérifier</th>
      </tr></thead>
      <tbody>
        @for (r of rows(); track r.key; let i = $index) {
          <tr [class]="r.kind" [class.top]="r.level === 1" [class.second]="r.level === 2" [attr.aria-level]="r.level" [attr.aria-expanded]="r.kind === 'node' ? !!r.open : null"
              [attr.aria-busy]="r.busy || null" [tabindex]="i === at() ? 0 : -1" (focus)="at.set(i)" (click)="act(r)" (keydown)="key($event, i)">
            @if (r.kind === 'more' || r.kind === 'failed') {
              <td colspan="6" [style.--l]="r.level"><span class="name"><hydra-icon [name]="r.busy ? 'busy' : r.kind === 'more' ? 'more' : 'retry'" /><span class="words">{{ r.label }}</span></span></td>
            } @else {
              <td [style.--l]="r.level">
                <span class="name">
                  @if (r.kind === 'node') { <hydra-icon class="turn" [class.open]="r.open && !r.busy" [name]="r.busy ? 'busy' : 'open'" /> }
                  <span class="words">{{ r.label }}@if (r.sub) { <small>{{ r.sub }}</small> }</span>
                </span>
              </td>
              <td class="n"><hydra-money [value]="r.amount" /></td>
              <td class="share">@if (r.share != null) { <span class="part"><i><b [style.width.%]="r.share"></b></i>{{ percent(r.share) }}</span> }</td>
              @if (r.look; as s) { <td class="n wide" colspan="2"><hydra-status [tone]="s.tone" [label]="s.label" /></td> }
              @else { <td class="n wide">{{ r.proven == null ? '—' : percent(r.proven) }}</td><td class="n wide">{{ r.count }}</td> }
              <td class="n check">
                @if (r.todo && r.kind === 'node') { <button type="button" tabindex="-1" [attr.aria-label]="r.todo + ' à vérifier dans ' + r.label" (click)="$event.stopPropagation(); todo.emit(r)">{{ r.todo }}</button> }
                @else if (r.todo) { <hydra-icon class="warn" name="late" /><span class="hidden">À vérifier</span> }
              </td>
            }
          </tr>
        }
      </tbody>
    </table>
  `,
  styles: `
    :host { position: relative; display: block; overflow: clip; border: 1px solid var(--hy-line); border-radius: var(--hy-r-l); background: var(--hy-surface); }
    table { width: 100%; border-collapse: collapse; }
    /* The titles stay when the tree is long: two columns hold percentages. */
    th { position: sticky; top: 0; z-index: 1; padding: var(--hy-3); background: var(--hy-surface); box-shadow: inset 0 -1px var(--hy-line); color: var(--hy-ink-2); font-size: var(--hy-text-s); font-weight: 600; text-align: left; white-space: nowrap; }
    td { height: 52px; padding: var(--hy-1) var(--hy-3); border-bottom: 1px solid var(--hy-line); }
    th:first-child { padding-left: var(--hy-4); } td:first-child { padding-left: calc(var(--hy-4) + (var(--l) - 1) * 22px); }
    tbody tr:last-child td { border-bottom: 0; }
    tr { cursor: pointer; } thead tr { cursor: default; }
    tbody tr:hover td { background: var(--hy-ground); }
    tbody tr:focus-visible { outline: 3px solid var(--hy-focus); outline-offset: -3px; }
    .top td { background: var(--hy-ground); font-size: var(--hy-text-l); font-weight: 700; } .second td { font-weight: 600; }
    .n { text-align: right; font-variant-numeric: tabular-nums; white-space: nowrap; }
    .name { display: flex; align-items: center; gap: var(--hy-2); min-width: 0; }
    .line .name { padding-left: 23px; }
    .words { min-width: 0; overflow-wrap: anywhere; }
    small { display: block; color: var(--hy-ink-2); font-size: var(--hy-text-s); font-weight: 400; }
    .turn { flex: none; color: var(--hy-brand); transition: transform .12s; } .turn.open { transform: rotate(90deg); }
    .more td, .failed td { color: var(--hy-brand-strong); font-weight: 600; } .failed td { color: var(--hy-bad); }
    .part { display: flex; align-items: center; gap: var(--hy-2); color: var(--hy-ink-2); font-size: var(--hy-text-s); font-weight: 500; font-variant-numeric: tabular-nums; white-space: nowrap; }
    .part i { flex: none; width: 72px; height: 8px; overflow: hidden; border-radius: 4px; background: var(--hy-line); } .part b { display: block; height: 100%; border-radius: 4px; background: var(--hy-brand); }
    .check button { min-width: 36px; min-height: 32px; padding: 0 var(--hy-2); border: 1px solid transparent; border-radius: var(--hy-r-s); background: var(--hy-wait-soft); color: var(--hy-wait); font: inherit; font-size: var(--hy-text-s); font-weight: 700; cursor: pointer; }
    .check button:hover { border-color: var(--hy-wait); } .warn { color: var(--hy-wait); }
    .hidden { position: absolute; width: 1px; height: 1px; overflow: hidden; clip-path: inset(50%); }
    @media (max-width: 900px) { .share { display: none; } }
    @media (max-width: 640px) {
      :host { overflow-x: auto; }
      .wide { display: none; }
      th, td { padding-inline: var(--hy-2); } td:first-child { padding-left: calc(var(--hy-3) + (var(--l) - 1) * 10px); } th:first-child { padding-left: var(--hy-3); } .top td { font-size: var(--hy-text); }
      .line .name { padding-left: var(--hy-2); }
    }
    @media (prefers-reduced-motion: reduce) { .turn { transition: none; } }
  `,
})
export class TreeGridComponent {
  readonly rows = input.required<TreeRow[]>();
  readonly label = input.required<string>();
  readonly nameLabel = input('Nom');
  /** Open or close a node; « Voir plus »; try again. */
  readonly toggle = output<TreeRow>();
  readonly pick = output<TreeRow>();
  readonly todo = output<TreeRow>();

  protected readonly at = signal(0);
  private readonly host = inject<ElementRef<HTMLElement>>(ElementRef);

  protected percent(n: number): string { return n > 0 && n < 1 ? '< 1 %' : `${Math.round(n)} %`; }

  protected act(r: TreeRow): void { if (r.kind === 'line') this.pick.emit(r); else this.toggle.emit(r); }

  protected key(e: KeyboardEvent, i: number): void {
    const rows = this.rows();
    const r = rows[i];
    switch (e.key) {
      case 'ArrowDown': this.go(i + 1); break;
      case 'ArrowUp': this.go(i - 1); break;
      case 'Home': this.go(0); break;
      case 'End': this.go(rows.length - 1); break;
      case 'ArrowRight': if (r.kind === 'node') { if (r.open) this.go(i + 1); else this.toggle.emit(r); } break;
      case 'ArrowLeft':
        if (r.kind === 'node' && r.open) this.toggle.emit(r);
        else for (let j = i - 1; j >= 0; j--) if (rows[j].level < r.level) { this.go(j); break; }
        break;
      case 'Enter': case ' ': this.act(r); break;
      default: return;
    }
    e.preventDefault();
  }

  private go(i: number): void {
    const to = Math.max(0, Math.min(i, this.rows().length - 1));
    this.at.set(to);
    this.host.nativeElement.querySelectorAll<HTMLElement>('tbody tr')[to]?.focus();
  }
}
