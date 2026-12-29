import { ChangeDetectionStrategy, Component, DestroyRef, inject, output, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { MessageService } from 'primeng/api';
import { Observable, forkJoin } from 'rxjs';
import { serverMessage } from '@app/core/services/bank.service';
import { FieldComponent } from '@app/shared/forms/field.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { ErrorComponent } from '@app/shared/ui/error.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { PanelComponent } from '@app/shared/ui/panel.component';
import { VoiceKeepComponent } from './voice-keep.component';
import { VoiceApi, VoicePerson, VoiceSettings } from './voice.api';
import { LoadingComponent } from '@app/shared/ui/loading.component';

/** T176 « Qui écoute ? »: one person for the company, another one where a chantier needs it, and after how long a message is late. */
@Component({
  selector: 'app-voice-settings',
  imports: [LoadingComponent, ButtonComponent, ErrorComponent, FieldComponent, IconComponent, PanelComponent, VoiceKeepComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-panel title="Qui écoute ?" [(open)]="open" [dirty]="dirty()">
      @if (failed()) { <hydra-error [text]="failed()" (retry)="show()" /> }
      @else if (s(); as s) {
        <div class="form">
          <p class="hint"><hydra-icon name="info" /> Chaque message a toujours quelqu'un. Personne n'est nommé, ou la personne est absente : tous ceux qui ont le droit « Écouter les messages du chantier » le voient dans « À faire ».</p>
          <hydra-field label="Pour l'entreprise" for="listener">
            <select id="listener" class="hy-input" [disabled]="!s.mine" (change)="set({ listenerId: $any($event.target).value || null })">
              <option value="" [selected]="!s.listenerId">Tous ceux qui ont le droit</option>
              @for (p of s.people; track p.id) { <option [value]="p.id" [selected]="p.id === s.listenerId">{{ p.name }}</option> }
            </select></hydra-field>
          <div class="two">
            <hydra-field label="Urgent, en retard après (heures)" for="late-urgent"><input id="late-urgent" class="hy-input" type="number" min="1" max="240" [disabled]="!s.mine" [value]="s.urgentHours" (input)="set({ urgentHours: +$any($event.target).value })" /></hydra-field>
            <hydra-field label="Les autres, après (heures)" for="late-usual"><input id="late-usual" class="hy-input" type="number" min="1" max="240" [disabled]="!s.mine" [value]="s.usualHours" (input)="set({ usualHours: +$any($event.target).value })" /></hydra-field>
          </div>
          <hydra-field label="« Peut-être déjà demandé » regarde les (jours)" for="again-days"><input id="again-days" class="hy-input" type="number" min="1" max="60" [disabled]="!s.mine" [value]="s.againDays" (input)="set({ againDays: +$any($event.target).value })" /></hydra-field>
          @if (s.sites.length) {
            <h3>Une autre personne pour un chantier</h3>
            @for (c of s.sites; track c.projectId) {
              <hydra-field [label]="c.name" [for]="'listener-' + c.projectId">
                <select [id]="'listener-' + c.projectId" class="hy-input" [disabled]="!c.mine" (change)="setSite(c.projectId, $any($event.target).value || null)">
                  <option value="" [selected]="!c.listenerId">Comme l'entreprise</option>
                  @for (p of with(c.people, c.listenerId); track p.id) { <option [value]="p.id" [selected]="p.id === c.listenerId">{{ p.name }}</option> }
                </select></hydra-field>
            }
          }
          @if (s.gerant) { <app-voice-keep (typed)="months = $event; monthsTyped = true; dirty.set(true)" /> }
          @if (problem()) { <p class="bad" role="alert"><hydra-icon name="refused" /> {{ problem() }}</p> }
        </div>
      } @else { <hydra-loading shape="small" /> }
      @if (mayChange()) { <hydra-button foot kind="main" icon="ok" label="Enregistrer" [busy]="busy()" [disabled]="!dirty()" why="Changez un réglage pour enregistrer." (press)="save()" /> }
    </hydra-panel>
  `,
  styles: `
    .form { display: grid; gap: var(--hy-4); }
    .two { display: grid; grid-template-columns: repeat(auto-fit, minmax(200px, 1fr)); gap: var(--hy-3); align-items: end; }
    h3, p { margin: 0; } h3 { font-size: var(--hy-text); }
    .hint { color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    .bad { color: var(--hy-bad); font-weight: 600; }
  `,
})
export class VoiceSettingsComponent {
  private readonly api = inject(VoiceApi);
  private readonly msgs = inject(MessageService);
  private readonly gone = inject(DestroyRef);
  readonly saved = output<void>();
  protected readonly open = signal(false);
  protected readonly s = signal<VoiceSettings | null>(null);
  protected readonly dirty = signal(false);
  protected readonly busy = signal(false);
  protected readonly failed = signal('');
  protected readonly problem = signal('');
  private company = false;
  protected months: number | null = null;
  protected monthsTyped = false;
  private readonly sites = new Set<string>();

  show(): void {
    this.s.set(null); this.dirty.set(false); this.failed.set(''); this.problem.set('');
    this.company = false; this.monthsTyped = false; this.sites.clear();
    this.open.set(true);
    this.api.settings().pipe(takeUntilDestroyed(this.gone)).subscribe({ next: s => this.s.set(s), error: e => this.failed.set(serverMessage(e, 'Impossible de lire ce réglage.')) });
  }

  protected mayChange(): boolean { const s = this.s(); return !!s && (s.mine || s.sites.some(c => c.mine)); }
  /** The person named before may have lost the right: the name stays visible until another one is chosen. */
  protected with(people: VoicePerson[], id: string | null): VoicePerson[] { return !id || people.some(p => p.id === id) ? people : [...people, { id, name: 'Personne qui n\'a plus ce droit' }]; }
  protected set(change: Partial<VoiceSettings>): void { this.company = true; this.s.update(s => s && { ...s, ...change }); this.dirty.set(true); }
  protected setSite(id: string, listenerId: string | null): void { this.sites.add(id); this.s.update(s => s && { ...s, sites: s.sites.map(c => c.projectId === id ? { ...c, listenerId } : c) }); this.dirty.set(true); }

  protected save(): void {
    const s = this.s();
    if (!s || this.busy()) return;
    const calls: Observable<unknown>[] = [...(this.company ? [this.api.setCompany({ listenerId: s.listenerId, urgentHours: s.urgentHours, usualHours: s.usualHours, againDays: s.againDays })] : []),
      ...s.sites.filter(c => this.sites.has(c.projectId)).map(c => this.api.setSite(c.projectId, c.listenerId)),
      ...(this.monthsTyped ? [this.api.setKeep(this.months)] : [])];
    this.busy.set(true); this.problem.set('');
    forkJoin(calls).pipe(takeUntilDestroyed(this.gone)).subscribe({
      next: () => { this.busy.set(false); this.dirty.set(false); this.open.set(false); this.msgs.add({ severity: 'success', summary: 'Enregistré', detail: 'Les messages qui attendent changent de main tout de suite.' }); this.saved.emit(); },
      error: e => { this.busy.set(false); this.problem.set(serverMessage(e, 'Rien n\'a changé. Réessayez.')); },
    });
  }
}
