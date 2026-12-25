import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, input, output, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { MessageService } from 'primeng/api';
import { serverMessage } from '@app/core/services/bank.service';
import { FieldComponent } from '@app/shared/forms/field.component';
import { HistoryComponent } from '@app/shared/history/history.component';
import { AskService } from '@app/shared/ui/ask.service';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { PanelComponent } from '@app/shared/ui/panel.component';
import { num, qty } from './site-day-words';
import { NewTeam, SiteTeam, SiteTeamApi, TeamPage } from './site-team.api';

interface Row { name: string; quantity: string }
/** Ready words shown to touch; the others are found by typing. */
const OFFERED = 12;

/** T162: create or change a team. A name, who leads it, who replaces them, trades with numbers. The place of the chef may stay empty. */
@Component({
  selector: 'app-site-team-panel',
  imports: [ButtonComponent, FieldComponent, HistoryComponent, IconComponent, PanelComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-panel [title]="team()?.name ?? 'Nouvelle équipe'" [(open)]="open" [dirty]="dirty()">
      <div class="form" (input)="dirty.set(true)">
        <hydra-field label="Nom de l'équipe" for="team-name"><input id="team-name" class="hy-input" maxlength="60" autocomplete="off" placeholder="Ex. : Pose PEHD" [value]="name()" (input)="name.set($any($event.target).value)" /></hydra-field>
        <hydra-field label="Chef d'équipe" for="team-chief" help="Cette personne écrit la fiche du jour de l'équipe.">
          <select id="team-chief" class="hy-input" (change)="chief.set($any($event.target).value)">
            <option value="">Place libre</option>
            @for (p of people(); track p.id) { <option [value]="p.id" [selected]="p.id === chief()">{{ p.name }}</option> }
          </select>
        </hydra-field>
        <hydra-field label="Remplaçant" for="team-deputy" [optional]="true">
          <select id="team-deputy" class="hy-input" (change)="deputy.set($any($event.target).value)">
            <option value="">Personne</option>
            @for (p of people(); track p.id) { @if (p.id !== chief()) { <option [value]="p.id" [selected]="p.id === deputy()">{{ p.name }}</option> } }
          </select>
        </hydra-field>
        <p class="hint"><hydra-icon name="info" /> Quelqu'un manque dans ces listes ? Ajoutez-le d'abord aux membres du chantier, avec « Peut déposer des documents ».</p>
        <section>
          <h3>Métiers de l'équipe</h3>
          <p class="hint">Un métier et un nombre, jamais un nom. Ils remplissent la fiche du jour.</p>
          <datalist id="team-trades">@for (t of page()?.trades ?? []; track t) { <option [value]="t"></option> }</datalist>
          @for (r of rows(); track $index; let i = $index) {
            <div class="row" role="group" [attr.aria-label]="(r.name || 'Métier') + ', ligne ' + (i + 1)">
              <input class="hy-input" list="team-trades" maxlength="60" aria-label="Métier" placeholder="Poseur, maçon…" [value]="r.name" (input)="patch(i, { name: $any($event.target).value })" />
              <span class="count">
                <button type="button" aria-label="Un de moins" (click)="step(i, -1)">−</button>
                <input class="hy-input" inputmode="numeric" aria-label="Nombre" [value]="r.quantity" (input)="patch(i, { quantity: $any($event.target).value })" />
                <button type="button" aria-label="Un de plus" (click)="step(i, 1)">+</button>
              </span>
              <button type="button" class="drop" [attr.aria-label]="'Retirer ' + (r.name || 'la ligne')" (click)="drop(i)"><hydra-icon name="close" /></button>
            </div>
          }
          @if (words().length) { <div class="words" role="group" aria-label="Métiers à ajouter">@for (t of words(); track t) { <button type="button" (click)="add(t)"><hydra-icon name="add" /> {{ t }}</button> }</div> }
          <div><hydra-button kind="quiet" icon="add" label="Un autre métier" (press)="add('')" /></div>
        </section>
        @if (problem()) { <p class="bad" role="alert"><hydra-icon name="refused" /> {{ problem() }}</p> }
        @if (team(); as t) {
          <div><hydra-button kind="quiet" icon="remove" label="Retirer cette équipe" (press)="archive(t)" /></div>
          <hydra-history kind="SITE_TEAM" [id]="t.id" [mark]="t" />
        }
      </div>
      <hydra-button foot kind="main" icon="ok" label="Enregistrer l'équipe" [busy]="busy()" (press)="save()" />
    </hydra-panel>
  `,
  styles: `
    .form { display: grid; gap: var(--hy-4); }
    section { display: grid; gap: var(--hy-2); }
    h3, p { margin: 0; }
    h3 { font-size: var(--hy-text); }
    .hint { color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    .row { display: grid; grid-template-columns: minmax(0, 1fr) auto var(--hy-touch); gap: var(--hy-2); align-items: center; }
    .count { display: flex; }
    .count input { width: 48px; padding: 0; border-radius: 0; text-align: center; }
    .count button, .drop { width: var(--hy-touch); min-height: var(--hy-touch); border: 1px solid var(--hy-field-line); background: var(--hy-surface); color: var(--hy-ink); font: 600 var(--hy-text-l)/1 var(--hy-font); cursor: pointer; }
    .count button:first-child { border-radius: var(--hy-r) 0 0 var(--hy-r); border-inline-end: 0; }
    .count button:last-child { border-radius: 0 var(--hy-r) var(--hy-r) 0; border-inline-start: 0; }
    .drop { border: 0; color: var(--hy-ink-2); }
    .words { display: flex; flex-wrap: wrap; gap: var(--hy-2); }
    .words button { display: inline-flex; align-items: center; gap: var(--hy-1); min-height: var(--hy-touch); padding: 0 var(--hy-3); border: 1px solid var(--hy-field-line); border-radius: var(--hy-r); background: var(--hy-surface); color: var(--hy-ink); font: inherit; cursor: pointer; }
    button:focus-visible { outline: 3px solid var(--hy-focus); outline-offset: 1px; }
    .bad { color: var(--hy-bad); font-weight: 600; }
    @media (max-width: 420px) { .row { grid-template-columns: minmax(0, 1fr) var(--hy-touch); } .count { grid-row: 2; } }
  `,
})
export class SiteTeamPanelComponent {
  private readonly api = inject(SiteTeamApi);
  private readonly msgs = inject(MessageService);
  private readonly asker = inject(AskService);
  private readonly gone = inject(DestroyRef);
  readonly siteId = input.required<string>();
  readonly page = input.required<TeamPage | null>();
  readonly saved = output<void>();

  protected readonly open = signal(false);
  protected readonly team = signal<SiteTeam | null>(null);
  protected readonly name = signal('');
  protected readonly chief = signal('');
  protected readonly deputy = signal('');
  protected readonly rows = signal<Row[]>([]);
  protected readonly dirty = signal(false);
  protected readonly busy = signal(false);
  protected readonly problem = signal('');
  /** Who may lead, and who leads today even if they may no longer. */
  protected readonly people = computed(() => {
    const t = this.team(), all = new Map((this.page()?.people ?? []).map(p => [p.id, p.name]));
    if (t?.chiefId) all.set(t.chiefId, t.chiefName ?? '');
    if (t?.deputyId) all.set(t.deputyId, t.deputyName ?? '');
    return [...all].map(([id, name]) => ({ id, name }));
  });
  protected readonly words = computed(() => { const used = new Set(this.rows().map(r => r.name.trim().toLowerCase())); return (this.page()?.trades ?? []).filter(t => !used.has(t.toLowerCase())).slice(0, OFFERED); });

  show(team: SiteTeam | null): void {
    this.team.set(team);
    this.name.set(team?.name ?? '');
    this.chief.set(team?.chiefId ?? '');
    this.deputy.set(team?.deputyId ?? '');
    this.rows.set((team?.trades ?? []).map(t => ({ name: t.name, quantity: qty(t.quantity) })));
    this.problem.set('');
    this.dirty.set(false);
    this.open.set(true);
  }

  protected add(name: string): void { this.rows.update(all => [...all, { name, quantity: '1' }]); this.dirty.set(true); }
  protected drop(i: number): void { this.rows.update(all => all.filter((_, x) => x !== i)); this.dirty.set(true); }
  protected patch(i: number, change: Partial<Row>): void { this.rows.update(all => all.map((r, x) => x === i ? { ...r, ...change } : r)); this.dirty.set(true); }
  protected step(i: number, by: number): void { this.patch(i, { quantity: String(Math.max(1, (num(this.rows()[i].quantity) || 0) + by)) }); }

  protected save(): void {
    const rows = this.rows().filter(r => r.name.trim());
    const wrong = rows.find(r => { const q = num(r.quantity); return q == null || !(q > 0 && q <= 500); });
    this.problem.set(this.name().trim().length < 2 ? 'Donnez un nom à l\'équipe.' : wrong ? `« ${wrong.name} » : indiquez combien ils sont (1 à 500).` : '');
    if (this.problem()) return;
    const body: NewTeam = { name: this.name().trim(), chiefId: this.chief() || null, deputyId: this.deputy() === this.chief() ? null : this.deputy() || null,
      trades: rows.map(r => ({ name: r.name.trim(), quantity: num(r.quantity)! })), version: this.team()?.version ?? null };
    this.busy.set(true);
    this.api.save(this.siteId(), this.team()?.id ?? null, body).pipe(takeUntilDestroyed(this.gone)).subscribe({
      next: () => this.done('Équipe enregistrée', body.name),
      error: e => { this.busy.set(false); this.problem.set(serverMessage(e, 'L\'équipe n\'est pas enregistrée. Réessayez.')); },
    });
  }

  protected async archive(t: SiteTeam): Promise<void> {
    if (!await this.asker.ask({ title: 'Retirer cette équipe', text: `« ${t.name} » n'est plus proposée. Ses fiches du jour restent.`, yes: 'Oui, retirer', danger: true })) return;
    this.busy.set(true);
    this.api.archive(t.id, t.version).pipe(takeUntilDestroyed(this.gone)).subscribe({
      next: () => this.done('Équipe retirée', t.name),
      error: e => { this.busy.set(false); this.problem.set(serverMessage(e, 'Rien n\'a changé. Réessayez.')); },
    });
  }

  private done(summary: string, detail: string): void {
    this.busy.set(false); this.dirty.set(false); this.open.set(false);
    this.saved.emit();
    this.msgs.add({ severity: 'success', summary, detail });
  }
}
