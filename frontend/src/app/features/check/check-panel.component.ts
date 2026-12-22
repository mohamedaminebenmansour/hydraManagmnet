import { ChangeDetectionStrategy, Component, computed, inject, model, output, signal, viewChild } from '@angular/core';
import { RouterLink } from '@angular/router';
import { AuthService } from '@app/core/auth.service';
import { PERM } from '@app/core/permissions';
import { ErrorComponent } from '@app/shared/ui/error.component';
import { MoneyComponent } from '@app/shared/ui/money.component';
import { PanelComponent } from '@app/shared/ui/panel.component';
import { CheckDecisionComponent } from './check-decision.component';
import { CheckApi, CheckDetail, CheckLine, CheckProof, checkLook } from './check.api';

/** `2026-12-22` → `22/12/2026`. */
const frDay = (d: string | null): string => d ? d.split('-').reverse().join('/') : '';

/** One line of a control: the two proofs side by side, each paper with its date, its amount and its page (spec §8.3). */
@Component({
  selector: 'app-check-panel',
  imports: [CheckDecisionComponent, ErrorComponent, MoneyComponent, PanelComponent, RouterLink],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-panel title="Les deux preuves" [(open)]="open" [dirty]="writing()">
      @if (shown(); as l) {
        <div class="all">
          <div><h3>{{ l.label }}</h3><p class="soft">{{ l.who }}@if (l.projectName) { · {{ l.projectName }} }</p></div>
          <p class="result" [style.--c]="look(l.state).color" [style.--s]="look(l.state).soft">
            <i class="pi" [class]="look(l.state).icon" aria-hidden="true"></i>
            <strong>{{ look(l.state).label }}</strong>
            @if (l.gap != null) { <strong class="gap"><hydra-money [value]="l.gap" [unit]="true" /></strong> }
          </p>
          @if (failed()) { <hydra-error text="Les preuves ne peuvent pas être lues." (retry)="show(code, l)" /> }
          @else if (detail(); as d) {
            @for (side of [{ n: 1, words: d.sideA, papers: d.proofsA, total: d.line.amountA }, { n: 2, words: d.sideB, papers: d.proofsB, total: d.line.amountB }]; track side.n) {
              <section [attr.aria-label]="'Preuve ' + side.n">
                <header><span><small>Preuve {{ side.n }}</small>{{ side.words }}</span>
                  <strong>@if (side.total == null) { Inconnu } @else { <hydra-money [value]="side.total" [unit]="true" /> }</strong></header>
                <ul>
                  @for (p of side.papers; track $index) {
                    <li>
                      <span>@if (opens(p)) { <a [routerLink]="p.link">{{ p.label }}</a> } @else { {{ p.label }} }
                        @if (p.date || p.detail) { <small>{{ day(p.date) }}@if (p.date && p.detail) { · }{{ p.detail }}</small> }</span>
                      <hydra-money [value]="p.amount" />
                    </li>
                  } @empty { <li class="soft">Aucun document.</li> }
                </ul>
              </section>
            }
            <p class="soft">Règle : {{ d.rule }}</p>
            <app-check-decision [code]="code" [detail]="d" (done)="open.set(false); changed.emit()" />
          } @else { <p class="soft" role="status">Lecture des preuves…</p> }
        </div>
      }
    </hydra-panel>
  `,
  styles: `
    .all { display: grid; gap: var(--hy-4); }
    h3, p, ul { margin: 0; }
    h3 { font-size: var(--hy-text-l); }
    .soft, small { color: var(--hy-ink-2); }
    small { display: block; font-size: var(--hy-text-s); font-weight: 400; }
    .result { display: flex; align-items: center; gap: var(--hy-2); padding: var(--hy-3) var(--hy-4); border-radius: var(--hy-r); background: var(--s); color: var(--c); }
    .gap { margin-left: auto; font-size: var(--hy-text-l); }
    section { border: 1px solid var(--hy-line); border-radius: var(--hy-r-l); overflow: hidden; }
    header, li { display: flex; justify-content: space-between; align-items: baseline; gap: var(--hy-4); padding: var(--hy-3) var(--hy-4); }
    header { background: var(--hy-ground); font-weight: 600; }
    header strong { white-space: nowrap; }
    ul { padding: 0; list-style: none; }
    li { border-top: 1px solid var(--hy-line); }
    a { color: var(--hy-brand); font-weight: 600; }
  `,
})
export class CheckPanelComponent {
  readonly open = model(false);
  readonly changed = output<void>();
  private readonly api = inject(CheckApi);
  private readonly seesInvoices = inject(AuthService).can(PERM.INVOICE_READ);
  protected readonly look = checkLook;
  protected readonly day = frDay;
  protected readonly line = signal<CheckLine | null>(null);
  protected readonly detail = signal<CheckDetail | null>(null);
  /** The panel reads the line again: its state may have changed since the list was read. */
  protected readonly shown = computed(() => this.detail()?.line ?? this.line());
  private readonly decision = viewChild(CheckDecisionComponent);
  protected readonly writing = computed(() => !!this.decision()?.reason().trim());
  protected readonly failed = signal(false);
  protected code = '';

  show(code: string, line: CheckLine): void {
    this.code = code;
    this.line.set(line);
    this.detail.set(null);
    this.failed.set(false);
    this.open.set(true);
    this.api.line(code, line.key).subscribe({
      // Another line may have been opened while this one was read.
      next: d => { if (this.line() === line) this.detail.set(d); },
      error: () => { if (this.line() === line) this.failed.set(true); },
    });
  }

  /** No link towards a page that would refuse this person. */
  protected opens(p: CheckProof): boolean {
    return !!p.link && (this.seesInvoices || !p.link.startsWith('/stock/factures/'));
  }
}
