import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { MessageService } from 'primeng/api';
import { serverMessage } from '@app/core/services/bank.service';
import { NoticeService, PushSettings, hour } from '@app/core/services/notice.service';
import { FieldComponent } from '@app/shared/forms/field.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { ErrorComponent } from '@app/shared/ui/error.component';
import { StatusComponent } from '@app/shared/ui/status.component';

/** T184, PT4: the notices of the company, allowed or not, and their hours. Each person says yes alone, in « Mon compte ». */
@Component({
  selector: 'app-push-settings',
  imports: [ButtonComponent, ErrorComponent, FieldComponent, StatusComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (failed()) { <hydra-error text="Impossible de lire le réglage des notifications." (retry)="load()" /> }
    @else if (saved(); as s) {
      <div class="title"><h2>Notifications sur les appareils</h2><hydra-status [tone]="s.on && s.ready ? 'ok' : 'off'" [label]="s.on && s.ready ? 'Permises' : 'Arrêtées'" /></div>
      @if (!s.ready) { <p class="warn">Aucune notification ne peut partir de ce serveur pour l'instant : sa clé n'est pas réglée. Vous pouvez déjà choisir.</p> }
      <p>Message urgent, question, paiement à décider, « C'est à vous », « Votre demande a une réponse ». Chaque personne dit oui elle-même dans « Mon compte ». {{ people(s.people) }}</p>
      <label class="on"><input type="checkbox" [checked]="on()" (change)="on.set(!on())" /><strong>Permettre les notifications</strong></label>
      @if (on()) {
        <div class="hours">
          <hydra-field label="À partir de" for="pu-from"><select #f id="pu-from" class="hy-input" (change)="from.set(f.value)">
            @for (x of hours; track x) { <option [value]="x" [selected]="x === from()">{{ x }}</option> }</select></hydra-field>
          <hydra-field label="Jusqu'à" for="pu-to"><select #t id="pu-to" class="hy-input" (change)="to.set(t.value)">
            @for (x of ends; track x) { <option [value]="x" [selected]="x === to()">{{ x }}</option> }</select></hydra-field>
        </div>
        @if (from() >= to()) { <p class="bad" role="alert">L'heure de fin doit être après l'heure de début.</p> }
        <label class="on"><input type="checkbox" [checked]="sunday()" (change)="sunday.set(!sunday())" />Aussi le dimanche</label>
        <p>En dehors de ces heures, la notification attend l'ouverture. Seul un message « danger » part à toute heure.</p>
      }
      <hydra-button kind="main" icon="ok" label="Enregistrer" [busy]="busy()" [disabled]="!changed() || from() >= to()" [why]="from() >= to() ? 'Corrigez les heures.' : 'Changez un réglage pour enregistrer.'" (press)="save()" />
    }
  `,
  styles: `
    :host { display: grid; gap: var(--hy-3); justify-items: start; margin-bottom: var(--hy-5); padding-bottom: var(--hy-5); border-bottom: 1px solid var(--hy-line); }
    .title, .hours { display: flex; flex-wrap: wrap; align-items: center; gap: var(--hy-3); }
    h2 { margin: 0; font-size: var(--hy-text-l); }
    p { margin: 0; color: var(--hy-ink-2); }
    .warn { padding: var(--hy-2) var(--hy-3); border-radius: var(--hy-r); background: var(--hy-wait-soft); color: var(--hy-wait); }
    .bad { color: var(--hy-bad); font-weight: 600; }
    .on { display: flex; align-items: center; gap: var(--hy-3); min-height: var(--hy-touch); cursor: pointer; }
    .on input { flex: none; width: 20px; height: 20px; margin: 0; accent-color: var(--hy-brand); }
  `,
})
export class PushSettingsComponent {
  private readonly api = inject(NoticeService);
  private readonly msgs = inject(MessageService);
  /** Every half hour. The day ends at 23:59: the server has no 24:00. */
  protected readonly hours = Array.from({ length: 48 }, (_, i) => `${String(Math.floor(i / 2)).padStart(2, '0')}:${i % 2 ? '30' : '00'}`);
  protected readonly ends = [...this.hours.slice(1), '23:59'];
  protected readonly saved = signal<PushSettings | null>(null);
  protected readonly failed = signal(false);
  protected readonly busy = signal(false);
  protected readonly on = signal(true);
  protected readonly from = signal('07:00');
  protected readonly to = signal('19:00');
  protected readonly sunday = signal(false);
  protected readonly changed = computed(() => {
    const s = this.saved();
    return !!s && (s.on !== this.on() || hour(s.from) !== this.from() || hour(s.to) !== this.to() || s.sunday !== this.sunday());
  });

  constructor() { this.load(); }

  protected people(n: number): string {
    return n === 0 ? 'Personne ne l\'a encore fait.' : n === 1 ? '1 personne l\'a fait.' : `${n} personnes l'ont fait.`;
  }

  protected load(): void {
    this.failed.set(false);
    this.api.pushSettings().subscribe({ next: s => this.show(s), error: () => this.failed.set(true) });
  }

  private show(s: PushSettings): void {
    this.saved.set(s);
    this.on.set(s.on);
    this.from.set(hour(s.from));
    this.to.set(hour(s.to));
    this.sunday.set(s.sunday);
  }

  protected save(): void {
    this.busy.set(true);
    this.api.changePush({ on: this.on(), from: this.from(), to: this.to(), sunday: this.sunday() }).subscribe({
      next: s => { this.busy.set(false); this.show(s); this.msgs.add({ severity: 'success', summary: 'Réglage des notifications enregistré' }); },
      error: err => { this.busy.set(false); this.msgs.add({ severity: 'error', summary: 'Enregistrement impossible', detail: serverMessage(err, 'Réessayez.') }); },
    });
  }
}
