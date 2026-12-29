import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { MessageService } from 'primeng/api';
import { AuthService } from '@app/core/auth.service';
import { serverMessage } from '@app/core/services/bank.service';
import { SecondStepPerson, SecondStepRule, SecondStepService, Who } from '@app/core/services/second-step.service';
import { FieldComponent } from '@app/shared/forms/field.component';
import { AskService } from '@app/shared/ui/ask.service';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { ErrorComponent } from '@app/shared/ui/error.component';
import { StatusComponent, Tone } from '@app/shared/ui/status.component';
import { PhonesComponent } from './phones.component';
import { LoadingComponent } from '@app/shared/ui/loading.component';

const CHOICES: { who: Who; label: string; help: string }[] = [
  { who: 'NOBODY', label: 'Chacun choisit', help: "Personne n'est obligé. Chacun peut l'activer dans « Mon compte »." },
  { who: 'SENSITIVE', label: "Obligatoire pour l'argent et l'administration", help: "Ceux qui peuvent payer, voir les comptes en banque, saisir des factures ou gérer les personnes. Conseillé." },
  { who: 'ALL', label: 'Obligatoire pour tout le monde', help: 'Aussi le personnel de chantier : chacun doit avoir un téléphone.' },
];
const DAYS = [0, 7, 14, 30, 60, 90];

/** T121: « Connexion » of the page Entreprise: who must sign in with a code, and who already does. */
@Component({
  selector: 'app-second-step-rule',
  imports: [LoadingComponent, ButtonComponent, ErrorComponent, FieldComponent, PhonesComponent, StatusComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (failed()) { <hydra-error text="Impossible de lire le réglage de la connexion." (retry)="load()" /> }
    @else if (saved(); as s) {
      <section>
        <h2>Connexion en deux étapes</h2>
        <p>Après le mot de passe, HYDRA demande un code affiché sur le téléphone de la personne. Un mot de passe volé ne suffit plus.</p>
        <fieldset>
          <legend>Qui doit l'utiliser</legend>
          @for (c of choices; track c.who) {
            <label class="on"><input type="radio" name="who" [checked]="who() === c.who" (change)="who.set(c.who)" /><span><strong>{{ c.label }}</strong><small>{{ c.help }}</small></span></label>
          }
        </fieldset>
        <hydra-field label="Ne plus demander sur un appareil reconnu" for="ss-days" help="Chacun choisit de faire reconnaître son appareil. Un nouveau mot de passe les oublie tous.">
          <select #d id="ss-days" class="hy-input" (change)="days.set(+d.value)">
            @for (x of options(); track x) { <option [value]="x" [selected]="x === days()">{{ x ? 'Pendant ' + x + ' jours' : 'Demander à chaque connexion' }}</option> }
          </select>
        </hydra-field>
        @if (who() !== 'NOBODY' && who() !== s.who) { <p class="warn">Chaque personne concernée devra l'activer à sa prochaine connexion. Prévenez-les : il faut le téléphone à côté.</p> }
        <div class="acts"><hydra-button kind="main" icon="ok" label="Enregistrer" [busy]="busy()" [disabled]="!changed()" why="Changez un choix pour enregistrer." (press)="save()" /></div>
      </section>
      <section>
        <h2>Les personnes</h2>
        <p>{{ count() }}</p>
        <ul>
          @for (p of s.people; track p.id) {
            <li><span class="name">{{ p.name }}</span><hydra-status [tone]="state(p)[0]" [label]="state(p)[1]" />
              @if (p.canReset && mayReset) { <hydra-button label="Téléphone perdu" kind="quiet" [busy]="resetting() === p.id" (press)="reset(p)" /> }</li>
          }
        </ul>
      </section>
      @if (mayReset) { <app-phones /> }
    } @else { <hydra-loading shape="small" /> }
  `,
  styles: `
    :host { display: grid; grid-template-columns: repeat(auto-fit, minmax(min(320px, 100%), 1fr)); gap: var(--hy-5); align-items: start; }
    section { display: grid; gap: var(--hy-3); min-width: 0; }
    h2 { margin: 0; font-size: var(--hy-text-l); }
    p { margin: 0; color: var(--hy-ink-2); }
    fieldset { display: grid; gap: var(--hy-2); margin: 0; padding: 0; border: 0; }
    legend { padding: 0; font-weight: 600; }
    .on { display: flex; align-items: flex-start; gap: var(--hy-3); min-height: var(--hy-touch); cursor: pointer; }
    .on input { flex: none; width: 20px; height: 20px; margin: 2px 0 0; accent-color: var(--hy-brand); }
    .on span { display: grid; }
    small { font-size: var(--hy-text-s); color: var(--hy-ink-2); }
    select { max-width: 320px; }
    .warn { padding: var(--hy-2) var(--hy-3); border-radius: var(--hy-r); background: var(--hy-wait-soft); color: var(--hy-wait); }
    .acts { display: flex; }
    ul { margin: 0; padding: 0; list-style: none; }
    li { display: flex; flex-wrap: wrap; align-items: center; gap: var(--hy-3); min-height: var(--hy-touch); border-bottom: 1px solid var(--hy-line); }
    .name { flex: 1; min-width: 140px; }
  `,
})
export class SecondStepRuleComponent {
  private readonly api = inject(SecondStepService);
  private readonly asker = inject(AskService);
  private readonly msgs = inject(MessageService);
  protected readonly mayReset = inject(AuthService).can('USER_UPDATE');
  protected readonly choices = CHOICES;
  protected readonly saved = signal<SecondStepRule | null>(null);
  protected readonly failed = signal(false);
  protected readonly busy = signal(false);
  protected readonly resetting = signal<string | null>(null);
  protected readonly who = signal<Who>('NOBODY');
  protected readonly days = signal(30);
  protected readonly options = computed(() => [...new Set([...DAYS, this.saved()?.deviceDays ?? 30])].sort((a, b) => a - b));
  protected readonly changed = computed(() => this.saved()?.who !== this.who() || this.saved()?.deviceDays !== this.days());
  protected readonly count = computed(() => {
    const people = this.saved()?.people ?? [], must = people.filter(p => p.required), missing = must.filter(p => !p.on).length;
    const on = `${people.filter(p => p.on).length} sur ${people.length} l'ont activée.`;
    return must.length ? `${on} ${missing ? `Il en manque ${missing} parmi les personnes obligées.` : 'Toutes les personnes obligées sont en règle.'}` : on;
  });

  constructor() { this.load(); }

  protected state(p: SecondStepPerson): [Tone, string] {
    return p.on ? ['ok', 'Activée'] : p.required ? ['wait', 'À activer à la prochaine connexion'] : ['off', 'Non activée'];
  }

  protected load(): void {
    this.failed.set(false);
    this.api.rule().subscribe({ next: r => this.show(r), error: () => this.failed.set(true) });
  }

  protected save(): void {
    this.busy.set(true);
    this.api.change(this.who(), this.days()).subscribe({
      next: r => { this.busy.set(false); this.show(r); this.msgs.add({ severity: 'success', summary: 'Réglage de la connexion enregistré' }); },
      error: err => { this.busy.set(false); this.msgs.add({ severity: 'error', summary: 'Enregistrement impossible', detail: serverMessage(err, 'Réessayez.'), life: 10000 }); },
    });
  }

  protected async reset(p: SecondStepPerson): Promise<void> {
    if (!await this.asker.ask({ title: `Remettre à zéro la connexion de ${p.name} ?`, yes: 'Oui, remettre à zéro', danger: true,
      text: "Faites-le seulement après avoir parlé à la personne, de vive voix ou au téléphone. Elle sera déconnectée partout et entrera avec son mot de passe seul, puis activera son nouveau téléphone." })) return;
    this.resetting.set(p.id);
    this.api.reset(p.id).subscribe({
      next: () => { this.resetting.set(null); this.load(); this.msgs.add({ severity: 'success', summary: 'Remis à zéro', detail: `${p.name} peut entrer avec son mot de passe.` }); },
      error: err => { this.resetting.set(null); this.msgs.add({ severity: 'error', summary: 'Remise à zéro impossible', detail: serverMessage(err, 'Réessayez.') }); },
    });
  }

  private show(r: SecondStepRule): void {
    this.saved.set(r);
    this.who.set(r.who);
    this.days.set(r.deviceDays);
  }
}
