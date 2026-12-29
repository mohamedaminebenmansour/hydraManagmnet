import { ChangeDetectionStrategy, Component, computed, inject, input, output, signal } from '@angular/core';
import { rowText } from '@app/features/entreprise/pay-circuit.component';
import { levelsText } from '@app/features/entreprise/size-circuit.component';
import { SizeCode } from '@app/features/entreprise/size-circuit.api';
import { AuthService } from '@app/core/auth.service';
import { PERM } from '@app/core/permissions';
import { roleLabel } from '@app/core/models/process.model';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { StatusComponent } from '@app/shared/ui/status.component';
import { StartPage, StartSize } from './start.api';

/** T157 (ME-5): the size of the company. What the press writes is read before it, in four sentences; each one is changed later on its own page. */
@Component({
  selector: 'app-size-start',
  imports: [ButtonComponent, StatusComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <fieldset>
      <legend>Quelle est la taille de votre entreprise ?</legend>
      <div class="cards">
        @for (s of page().sizes; track s.code) {
          <label class="card" [class.on]="picked()?.code === s.code">
            <span class="name"><input type="radio" name="start-size" [checked]="picked()?.code === s.code" (change)="asked.set(s.code)" /><strong>{{ s.label }}</strong>
              @if (page().chosen === s.code) { <hydra-status tone="ok" label="En place" /> }</span>
            <span>{{ who[s.code] }}</span>
          </label>
        }
      </div>
    </fieldset>
    @if (picked(); as s) {
      <dl>
        <dt>Une commande</dt><dd>{{ levels(s.orders) }}.</dd>
        <dt>« J'ai besoin de… »</dt><dd>{{ levels(s.requests) }}.</dd>
        <dt>Un paiement</dt><dd>@for (r of s.pay; track r.upTo) { <span>{{ row(r, $index ? s.pay[$index - 1] : undefined) }} : {{ steps(r) }}.</span> }</dd>
        <dt>Contrôles</dt><dd>{{ s.reasons.length ? 'HYDRA demande un motif : ' + s.reasons.join(', ').toLowerCase() + '. Pour le reste, il prévient.' : 'HYDRA prévient, sans bloquer.' }}</dd>
        <dt>Rôles à tenir</dt><dd>@for (r of s.roles; track r.code) { <span><strong>{{ r.label }}</strong> : {{ r.people.join(', ') || 'personne pour l\\'instant' }}</span> }</dd>
      </dl>
      @if (s.code === 'PETITE') { <p class="hint">Le gérant commande lui-même : celui qui achète n'est pas celui qui paie. Une même personne peut tenir deux autres rôles.</p> }
      @if (page().kept.length) { <p class="hint">Gardé comme vous l'avez réglé : {{ page().kept.join(', ').toLowerCase() }}.</p> }
      @if (page().replaced.length && s.code !== page().chosen) { <p class="warn">Vous aviez changé : {{ page().replaced.join(', ').toLowerCase() }}. Ce choix l'écrit de nouveau.</p> }
      @if (!profiled()) { <p class="warn">Complétez d'abord la fiche de l'entreprise : le choix y est écrit.</p> }
      @if (s.code !== page().chosen) {
        <div><hydra-button kind="main" icon="ok" [label]="'Mettre en place : ' + s.label" [busy]="busy()" [disabled]="!profiled() || !may" [why]="may ? 'Complétez la fiche de la société.' : 'Demandez à qui règle les circuits.'" (press)="choose.emit(s.code)" /></div>
        @if (!may) { <p class="hint">Seule une personne qui règle les circuits peut choisir.</p> }
      }
      <p class="hint">Tout se change ensuite dans « Entreprise » : Commandes, Paiements, Contrôles. Une demande déjà envoyée garde son circuit.</p>
    }
  `,
  styles: `
    :host { display: grid; gap: var(--hy-4); padding: var(--hy-4); border-top: 1px solid var(--hy-line); }
    fieldset { margin: 0; padding: 0; border: 0; min-width: 0; }
    legend { padding: 0 0 var(--hy-3); font-weight: 600; }
    .cards { display: grid; grid-template-columns: repeat(auto-fit, minmax(min(200px, 100%), 1fr)); gap: var(--hy-3); }
    .card { display: grid; gap: var(--hy-1); align-content: start; padding: var(--hy-3); border: 1px solid var(--hy-line); border-radius: var(--hy-r); color: var(--hy-ink-2); cursor: pointer; }
    .card.on { border-color: var(--hy-brand); box-shadow: inset 0 0 0 1px var(--hy-brand); }
    .name { display: flex; flex-wrap: wrap; align-items: center; gap: var(--hy-2); min-height: var(--hy-touch); color: var(--hy-ink); }
    input[type=radio] { flex: none; width: 20px; height: 20px; margin: 0; accent-color: var(--hy-brand); }
    dl { display: grid; grid-template-columns: minmax(130px, auto) minmax(0, 1fr); gap: var(--hy-2) var(--hy-4); margin: 0; }
    dt { color: var(--hy-ink-2); }
    dd { display: grid; margin: 0; overflow-wrap: anywhere; }
    p { margin: 0; }
    .hint { color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    .warn { padding: var(--hy-2) var(--hy-3); border-radius: var(--hy-r); background: var(--hy-wait-soft); color: var(--hy-wait); }
    @media (max-width: 640px) { dl { grid-template-columns: minmax(0, 1fr); gap: 0; } dd { margin-bottom: var(--hy-3); } }
  `,
})
export class SizeStartComponent {
  readonly page = input.required<StartPage>();
  readonly busy = input(false);
  readonly choose = output<SizeCode>();
  protected readonly may = inject(AuthService).can(PERM.PROCESS_ADMIN);
  protected readonly asked = signal<SizeCode | null>(null);
  protected readonly picked = computed<StartSize | undefined>(() => this.page().sizes.find(s => s.code === (this.asked() ?? this.page().chosen)));
  protected readonly profiled = computed(() => !this.page().lines[0].needs.some(n => n.code === 'PROFILE' && n.names.includes('raison sociale')));
  protected readonly who: Record<SizeCode, string> = { PETITE: '1 à 5 personnes au bureau.', MOYENNE: '6 à 30 personnes.', STRUCTUREE: 'Plus de 30, ou une direction entre le gérant et les chantiers.' };
  protected readonly row = rowText;

  /** The words of the company for its roles. */
  private readonly label = (code: string) => this.page().sizes.flatMap(s => s.roles).find(r => r.code === code)?.label ?? roleLabel(code);

  protected levels(l: StartSize['orders']): string { return levelsText(l, this.label); }
  protected steps(r: StartSize['pay'][number]): string { return r.steps.map(s => `${this.label(s.role)} (${s.name.toLowerCase()})`).join(', puis '); }
}
