import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { MessageService } from 'primeng/api';
import { serverMessage } from '@app/core/services/bank.service';
import { ChoiceComponent, ChoiceOption } from '@app/shared/forms/choice.component';
import { FieldComponent } from '@app/shared/forms/field.component';
import { MoneyInputComponent } from '@app/shared/forms/money-input.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { ErrorComponent } from '@app/shared/ui/error.component';
import { LoadingComponent } from '@app/shared/ui/loading.component';
import { StatusComponent } from '@app/shared/ui/status.component';
import { moneyText } from '@app/shared/ui/money.component';
import { CircuitTryComponent } from './circuit-try.component';
import { LevelsComponent } from './levels.component';
import { Level, SizeChoice, SizeCircuitApi, SizeCode, SizeEffect, SizeModel, SizePage, WayCode } from './size-circuit.api';

const short = (n: number) => moneyText(n).replace(/,000$/, '');

/** « Chef de projet jusqu'à 10 000 TND, puis Gérant » */
export function levelsText(levels: Level[], label: (code: string) => string): string {
  return levels.map(l => label(l.role) + (l.upTo == null ? '' : ` jusqu'à ${short(l.upTo)} TND`)).join(', puis ');
}

export function orderEffect(e: SizeEffect): string {
  if (!e.orders) return 'Aucune commande ces 30 derniers jours : rien à comparer.';
  const one = e.orders === 1;
  return `Sur ${e.orders} commande${one ? '' : 's'} des 30 derniers jours, ${e.direct} sans visa et ${e.owner} jusqu'au gérant.`;
}

/** What is wrong in the levels, in words; the server checks the same. */
export function levelsProblem(free: number | null, levels: Level[]): string {
  if (free == null) return 'Écrivez jusqu\'à quel montant une commande part sans visa. 0 : toutes les commandes sont vues.';
  let before = free;
  for (const l of levels.slice(0, -1)) {
    if (!l.upTo || l.upTo <= before) return 'La limite de chaque niveau doit être plus grande que celle du niveau d\'avant.';
    before = l.upTo;
  }
  return new Set(levels.map(l => l.role)).size < levels.length ? 'Le même rôle est écrit deux fois.' : '';
}

/** T163 (docs/modules/process/circuit-par-taille.md): who decides of an order, and of a request of the chantier. Three sizes, one press; « Personnaliser » changes each level. */
@Component({
  selector: 'app-size-circuit',
  imports: [ButtonComponent, ChoiceComponent, CircuitTryComponent, ErrorComponent, FieldComponent, LevelsComponent, LoadingComponent, MoneyInputComponent, StatusComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (failed()) { <hydra-error text="Impossible de lire qui décide des commandes." (retry)="load()" /> }
    @else if (page(); as p) {
      <fieldset>
        <legend>Qui décide d'une commande ?</legend>
        <div class="cards">
          @for (m of p.models; track m.code) {
            <label class="card" [class.on]="size() === m.code">
              <span class="name"><input type="radio" name="size-circuit" [checked]="size() === m.code" (change)="pick(m)" /><strong>{{ m.label }}</strong>
                @if (p.size === m.code) { <hydra-status tone="ok" label="En place" /> }</span>
              <span>{{ m.help }}</span>
              <small>{{ text(p.size === m.code ? p.levels : m.levels) }}</small>
            </label>
          }
          @if (!p.size) {
            <p class="now"><hydra-status tone="ok" label="En place" /> Le circuit de HYDRA : chef de projet, puis direction, à partir de 5 000 TND. Une taille le remplace.</p>
          }
        </div>
      </fieldset>

      @if (size()) {
        <p class="sum"><strong>Sans visa jusqu'à {{ money(free() ?? 0) }} TND.</strong> Ensuite : {{ text(levels()) }}.</p>
        <p class="hint">Une demande du chantier (« J'ai besoin de… ») : {{ text(requests()) }}.</p>
        <div class="acts"><hydra-button icon="filter" [label]="own() ? 'Fermer' : 'Personnaliser'" (press)="own.set(!own())" />
          @if (p.size) { <hydra-button icon="back" label="Revenir au circuit de HYDRA" [busy]="busy()" (press)="save(true)" /> }</div>
        @if (own()) {
          <div class="own">
            <hydra-field label="Sans visa jusqu'à (TND)" for="sc-free" help="L'acheteur confirme seul. Compte le total du même fournisseur, sur le même chantier, en 30 jours.">
              <hydra-money-input inputId="sc-free" [value]="free()" (valueChange)="free.set($event); ask()" />
            </hydra-field>
            <hydra-choice label="Comment ça marche" [options]="ways" [value]="way()" (valueChange)="setWay($event)" />
            <p class="hint">{{ wayHelp[way()] }}</p>
            <h3>Une commande</h3>
            <app-levels inputId="sc" [roles]="p.roles" [free]="free() ?? 0" [levels]="levels()" (levelsChange)="levels.set($event); ask()" />
            <h3>Une demande du chantier, « J'ai besoin de… »</h3>
            <p class="hint">Selon la valeur connue de ce qui est demandé. Ce qui est déjà au dépôt du chantier ne passe par personne.</p>
            <app-levels inputId="sr" label="Les niveaux d'une demande du chantier" [roles]="p.roles" [levels]="requests()" (levelsChange)="requests.set($event)" />
          </div>
        }
        @if (problem(); as why) { <p class="bad" role="alert">{{ why }}</p> }
        @else if (effect(); as e) {
          <p class="effect" role="status">{{ effectText(e) }}</p>
          @for (h of e.empty; track h.roleLabel) {
            <p class="warn">{{ h.roleLabel }} : personne sur {{ h.sites }} chantier{{ h.sites === 1 ? '' : 's' }}. Ce niveau y sera passé, et c'est écrit.</p>
          }
        }
        <p class="hint">Sans réponse après 2 jours : rappel, puis le remplaçant, puis le niveau au-dessus. Le silence n'est jamais un oui. Une commande déjà envoyée garde son circuit.</p>
      }
      @if (p.own.length) { <p class="warn">Vos propres circuits passent d'abord : {{ p.own.join(', ') }}. Ils se règlent dans « Modèles ».</p> }
      @if (size()) {
        <div class="acts"><hydra-button kind="main" icon="ok" label="Enregistrer" [busy]="busy()" [disabled]="!changed() || !!problem()" [why]="problem() ? 'Corrigez la ligne en rouge.' : 'Changez un choix pour enregistrer.'" (press)="save()" /></div>
        <app-circuit-try [circuit]="problem() ? null : choice()" />
      }
    } @else { <hydra-loading /> }
  `,
  styles: `
    :host { display: grid; gap: var(--hy-4); }
    fieldset { margin: 0; padding: 0; border: 0; min-width: 0; }
    legend { padding: 0 0 var(--hy-3); font-size: var(--hy-text-l); font-weight: 600; }
    .cards { display: grid; grid-template-columns: repeat(auto-fit, minmax(min(240px, 100%), 1fr)); gap: var(--hy-3); }
    .card { display: grid; gap: var(--hy-2); align-content: start; padding: var(--hy-3) var(--hy-4); border: 1px solid var(--hy-line); border-radius: var(--hy-r); background: var(--hy-surface); color: var(--hy-ink-2); cursor: pointer; }
    .card.on { border-color: var(--hy-brand); box-shadow: inset 0 0 0 1px var(--hy-brand); }
    .card small { font-size: var(--hy-text-s); color: var(--hy-ink); }
    .name { display: flex; flex-wrap: wrap; align-items: center; gap: var(--hy-2); min-height: var(--hy-touch); color: var(--hy-ink); }
    input[type=radio] { flex: none; width: 20px; height: 20px; margin: 0; accent-color: var(--hy-brand); }
    p { margin: 0; }
    .now { grid-column: 1 / -1; color: var(--hy-ink-2); }
    .own { display: grid; gap: var(--hy-4); padding: var(--hy-4); border: 1px solid var(--hy-line); border-radius: var(--hy-r); background: var(--hy-surface); }
    h3 { margin: 0; font-size: var(--hy-text); }
    .hint { color: var(--hy-ink-2); }
    .effect { font-weight: 600; }
    .bad { color: var(--hy-bad); font-weight: 600; }
    .warn { padding: var(--hy-2) var(--hy-3); border-radius: var(--hy-r); background: var(--hy-wait-soft); color: var(--hy-wait); }
    .acts { display: flex; flex-wrap: wrap; gap: var(--hy-2); }
  `,
})
export class SizeCircuitComponent {
  private readonly api = inject(SizeCircuitApi);
  private readonly msgs = inject(MessageService);
  protected readonly page = signal<SizePage | null>(null);
  protected readonly failed = signal(false);
  protected readonly busy = signal(false);
  protected readonly own = signal(false);
  protected readonly size = signal<SizeCode | null>(null);
  protected readonly way = signal<WayCode>('HYBRID');
  protected readonly free = signal<number | null>(null);
  protected readonly levels = signal<Level[]>([]);
  /** Of « J'ai besoin de… » (T164). */
  protected readonly requests = signal<Level[]>([]);
  protected readonly effect = signal<SizeEffect | null>(null);
  protected readonly ways: ChoiceOption[] = [{ value: 'HYBRID', label: 'Le premier qui peut décider', icon: 'approve' }, { value: 'MANUAL', label: 'Chaque niveau signe', icon: 'sign' }];
  protected readonly wayHelp: Record<WayCode, string> = {
    HYBRID: 'La demande s\'arrête au premier qui peut décider de ce montant. Un doute signalé par les contrôles la fait monter.',
    MANUAL: 'Chaque niveau tenu signe, quel que soit le montant.',
  };
  protected readonly choice = computed<SizeChoice>(() => ({ size: this.size(), way: this.way(), freeUpTo: this.free(), levels: this.levels(), requests: this.requests() }));
  protected readonly problem = computed(() => this.size() ? levelsProblem(this.free(), this.levels()) || levelsProblem(0, this.requests()) : '');
  protected readonly changed = computed(() => {
    const p = this.page();
    return !!p && JSON.stringify(this.choice()) !== JSON.stringify({ size: p.size, way: p.way, freeUpTo: p.freeUpTo, levels: p.levels, requests: p.requests });
  });
  protected readonly effectText = orderEffect;
  protected readonly money = short;

  constructor() { this.load(); }

  protected text(levels: Level[]): string { return levelsText(levels, code => this.page()?.roles.find(r => r.code === code)?.label ?? code); }

  protected pick(m: SizeModel): void {
    const p = this.page()!, mine = p.size === m.code;
    this.fill(m.code, mine ? p.way! : 'HYBRID', mine ? p.freeUpTo! : m.freeUpTo, mine ? p.levels : m.levels, mine ? p.requests : m.requests);
    this.ask();
  }

  protected setWay(way: string): void { this.way.set(way as WayCode); this.ask(); }

  protected load(): void {
    this.failed.set(false);
    this.api.page().subscribe({ next: p => this.show(p), error: () => this.failed.set(true) });
  }

  protected save(back = false): void {
    this.busy.set(true);
    this.api.choose(back ? { size: null } : this.choice()).subscribe({
      next: p => { this.busy.set(false); this.show(p); this.msgs.add({ severity: 'success', summary: 'Enregistré', detail: 'Compte dès la prochaine demande.' }); },
      error: err => { this.busy.set(false); this.msgs.add({ severity: 'error', summary: 'Enregistrement impossible', detail: serverMessage(err, 'Réessayez.') }); },
    });
  }

  private show(p: SizePage): void {
    this.page.set(p);
    this.effect.set(null);
    if (p.size) { this.fill(p.size, p.way!, p.freeUpTo!, p.levels, p.requests); this.ask(); }
    else { this.size.set(null); this.own.set(false); }
  }

  private fill(size: SizeCode, way: WayCode, free: number, levels: Level[], requests: Level[]): void {
    this.size.set(size);
    this.way.set(way);
    this.free.set(free);
    this.levels.set(levels);
    this.requests.set(requests);
  }

  /** The effect of an older choice must not be shown under a newer one. */
  protected ask(): void {
    this.effect.set(null);
    if (!this.size() || this.problem()) return;
    const asked = this.choice();
    this.api.effect(asked).subscribe({ next: e => { if (asked === this.choice()) this.effect.set(e); }, error: () => this.effect.set(null) });
  }
}
