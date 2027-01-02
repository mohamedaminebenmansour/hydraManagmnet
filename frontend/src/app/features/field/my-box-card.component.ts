import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, DestroyRef, computed, effect, inject, input, output, signal, untracked } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { RouterLink } from '@angular/router';
import { CountDialogComponent } from '@app/features/cash/count/count-dialog.component';
import { ArabicComponent } from '@app/shared/ui/arabic.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { ErrorComponent } from '@app/shared/ui/error.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { MoneyComponent, moneyText } from '@app/shared/ui/money.component';
import { StatusComponent } from '@app/shared/ui/status.component';
import { MyBox, MyBoxApi, MyBoxLine, MyBoxLines } from './my-box.api';
import { MyBoxTodoComponent } from './my-box-todo.component';

/** The words of one line: who was paid, else what for. Another account is never named. */
export function lineWords(l: MyBoxLine): { title: string; detail: string } {
  if (l.transfer) return { title: l.amount < 0 ? 'Argent rendu ou envoyé' : 'Argent reçu', detail: '' };
  const title = l.who ?? l.label ?? (l.amount < 0 ? 'Dépense' : 'Argent reçu');
  return { title, detail: l.label && l.label !== title ? l.label : '' };
}

/** One box I hold: what waits for me, the count, and the lines, twenty at a time. */
@Component({
  selector: 'app-my-box-card',
  imports: [DatePipe, RouterLink, ArabicComponent, ButtonComponent, CountDialogComponent, ErrorComponent, IconComponent, MoneyComponent, MyBoxTodoComponent, StatusComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <section [attr.aria-label]="box().name">
      <header>
        <h2>{{ box().name }}</h2>
        @if (box().siteName && !box().name.includes(box().siteName!)) { <span class="soft">{{ box().siteName }}</span> }
      </header>
      @if (box().countFirst) {
        <div class="sum"><hydra-status tone="wait" icon="count" label="À compter d'abord" />
          <p class="soft">Le reste et les lignes s'affichent après le comptage.</p></div>
      } @else {
        <div class="sum">
          <span class="soft">Doit être dans la caisse</span>
          <strong><hydra-money [value]="box().inDrawer ?? box().left" [unit]="true" /></strong>
          @if (box().waiting) { <p><hydra-icon name="waiting" /> <hydra-money [value]="box().waiting" [unit]="true" /> de tickets envoyés attendent le bureau. Reste à justifier : <hydra-money [value]="box().left" [unit]="true" /></p> }
          @if (box().ownMoney) { <p><hydra-icon name="person" /> Vous avez payé <hydra-money [value]="box().ownMoney!" [unit]="true" /> de votre poche.</p> }
          @if (box().toReceive) { <p><hydra-icon name="receive" /> <hydra-money [value]="box().toReceive" [unit]="true" /> en route vers votre caisse</p> }
        </div>
      }
      <div class="count">
        <span [class.soft]="!box().untouched">{{ box().untouched ? "Quel était l'argent au départ ? Comptez-le." : box().lastCountAt ? 'Dernier comptage : ' + (box().lastCountAt | date: 'dd/MM/yyyy') : 'Caisse jamais comptée' }}</span>
        @if (cashPages()) { <hydra-button icon="count" label="Compter ma caisse" [link]="'/tresorerie/caisses/' + box().id" [params]="{ compter: '1' }" /> }
        @else { <hydra-button icon="count" label="Compter ma caisse" (press)="counting.set(true)" /> }
      </div>
      <app-my-box-todo [box]="box()" (changed)="changed.emit()" />
      @if (!box().countFirst) {
        <h3>Entrées et sorties<hydra-ar of="Entrées et sorties" /></h3>
        @if (error()) { <hydra-error text="Impossible de charger les lignes." (retry)="load(page())" /> }
        @if (lines(); as p) {
          <ul [attr.aria-busy]="loading()">
            @for (l of rows(); track l.id) {
              <li>
                <span class="who"><b>{{ l.title }}</b><small>{{ l.date | date: 'dd/MM/yyyy' }}{{ l.detail ? ' · ' + l.detail : '' }}</small>
                  @if (l.onTheWay) { <hydra-status tone="wait" label="Pas encore reçu" /> }
                  @if (l.entryId) { <a [routerLink]="['/terrain', l.entryId]"><hydra-icon name="photo" /> Voir le ticket</a> }</span>
                <strong>{{ text(l.amount, true) }}</strong>
              </li>
            } @empty { <li class="soft">Rien n'est encore entré ni sorti.</li> }
          </ul>
          @if (p.total > p.size) {
            <nav aria-label="Pages">
              <span class="soft">{{ p.page * p.size + 1 }} à {{ p.page * p.size + p.items.length }} sur {{ p.total }}</span>
              <hydra-button label="Plus récent" [disabled]="page() === 0 || loading()" (press)="load(page() - 1)" />
              <hydra-button label="Plus ancien" [disabled]="(page() + 1) * p.size >= p.total || loading()" (press)="load(page() + 1)" />
            </nav>
          }
        }
      }
    </section>
    @if (!cashPages()) { <app-count-dialog [potId]="box().id" [mine]="true" [(visible)]="counting" (counted)="changed.emit()" /> }
  `,
  styles: `
    section { border: 1px solid var(--hy-line); border-radius: var(--hy-r-l); background: var(--hy-surface); overflow: hidden; }
    header { padding: var(--hy-4) var(--hy-4) 0; }
    h2, h3 { margin: 0; font-size: var(--hy-text-l); }
    h3 { padding: var(--hy-4) var(--hy-4) var(--hy-2); border-top: 1px solid var(--hy-line); }
    p { margin: var(--hy-2) 0 0; }
    .soft, small { color: var(--hy-ink-2); }
    small { display: block; font-size: var(--hy-text-s); }
    .sum { padding: var(--hy-3) var(--hy-4); }
    .sum strong { display: block; font-size: var(--hy-title-l); line-height: 1.2; }
    .sum p { display: flex; flex-wrap: wrap; align-items: center; gap: var(--hy-1) var(--hy-2); }
    .count { display: flex; flex-wrap: wrap; align-items: center; justify-content: space-between; gap: var(--hy-2); padding: 0 var(--hy-4) var(--hy-4); font-size: var(--hy-text-s); }
    ul { margin: 0; padding: 0; list-style: none; }
    ul[aria-busy='true'] { opacity: .5; }
    li { display: flex; align-items: center; justify-content: space-between; gap: var(--hy-3); padding: var(--hy-3) var(--hy-4); border-top: 1px solid var(--hy-line); }
    li > strong { white-space: nowrap; } /* not red: spending is the use of a box, not a problem */
    .who { min-width: 0; overflow-wrap: anywhere; }
    a { display: inline-flex; align-items: center; gap: var(--hy-1); min-height: var(--hy-touch); color: var(--hy-brand); font-weight: 600; text-decoration: none; }
    a:focus-visible { outline: 3px solid var(--hy-focus); outline-offset: 2px; }
    nav { display: flex; flex-wrap: wrap; align-items: center; gap: var(--hy-2); padding: var(--hy-3) var(--hy-4); border-top: 1px solid var(--hy-line); }
    nav span { flex: 1; }
  `,
})
export class MyBoxCardComponent {
  readonly box = input.required<MyBox>();
  /** Who may read the cash pages counts there, with the whole history of the box; the others count here (T99). */
  readonly cashPages = input(false);
  readonly changed = output<void>();
  protected readonly counting = signal(false);
  private readonly api = inject(MyBoxApi);
  private readonly destroyRef = inject(DestroyRef);
  protected readonly text = moneyText;
  protected readonly lines = signal<MyBoxLines | null>(null);
  protected readonly page = signal(0);
  protected readonly loading = signal(false);
  protected readonly error = signal(false);
  protected readonly rows = computed(() => (this.lines()?.items ?? []).map(l => ({ ...l, ...lineWords(l) })));

  constructor() {
    effect(() => {
      const first = this.box().countFirst;
      untracked(() => { if (!first) this.load(0); });
    });
  }

  protected load(page: number): void {
    this.page.set(page);
    this.loading.set(true);
    this.error.set(false);
    this.api.lines(this.box().id, page).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: p => { this.lines.set(p); this.loading.set(false); },
      error: () => { this.error.set(true); this.loading.set(false); },
    });
  }
}
