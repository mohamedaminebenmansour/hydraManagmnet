import { ChangeDetectionStrategy, Component, computed, inject, output, signal } from '@angular/core';
import { MessageService } from 'primeng/api';
import { Observable } from 'rxjs';
import { AuthService } from '@app/core/auth.service';
import { PERM } from '@app/core/permissions';
import { serverMessage } from '@app/core/services/bank.service';
import { DateInputComponent } from '@app/shared/forms/date-input.component';
import { FieldComponent } from '@app/shared/forms/field.component';
import { FileInputComponent } from '@app/shared/forms/file-input.component';
import { HistoryComponent } from '@app/shared/history/history.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { PanelComponent } from '@app/shared/ui/panel.component';
import { StatusComponent } from '@app/shared/ui/status.component';
import { DelayApi, Stop, StopFileKind } from './delay.api';
import { FILE_KINDS, STOP_STATES, shown, stopNext, stopPeriod, tunisToday } from './delay-words';

type Step = '' | 'request' | 'refuse' | 'cancel' | 'file';

/** T94 (DA7 to DA9): one stop: what happened, its proof, and the one next step with the client. */
@Component({
  selector: 'app-stop-panel',
  imports: [ButtonComponent, DateInputComponent, FieldComponent, FileInputComponent, HistoryComponent, IconComponent, PanelComponent, StatusComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-panel [title]="stop()?.cause ?? 'Arrêt'" [(open)]="open" [dirty]="!!step() && dirty()">
      @if (stop(); as s) {
        <div class="body">
          <div class="top"><hydra-status [tone]="states[s.state].tone" [label]="states[s.state].label" /><strong>{{ period(s) }}</strong><span>{{ s.projectName }}{{ s.place ? ' · ' + s.place : '' }}</span></div>
          <p class="next" [class.late]="s.late"><hydra-icon [name]="s.late ? 'late' : 'info'" /> {{ next(s) }}</p>
          @if (s.askedLate && s.state !== 'ACCEPTED') { <p class="next late"><hydra-icon name="late" /> Demandé après le délai du contrat : le client peut refuser pour cette raison.</p> }
          @if (s.proof) { <p class="next late"><hydra-icon name="photo" /> {{ s.proof }}.</p> }
          @if (s.overlap) { <p class="next late"><hydra-icon name="info" /> Un autre arrêt couvre les mêmes jours : {{ s.overlap }}. Vérifiez que ce n'est pas un doublon.</p> }
          <dl>
            @if (s.rainMm !== null) { <div><dt>Pluie</dt><dd>{{ num(s.rainMm) }} mm</dd></div> }
            @if (s.windKmh !== null) { <div><dt>Vent</dt><dd>{{ num(s.windKmh) }} km/h</dd></div> }
            @if (s.note) { <div><dt>Ce qui s'est passé</dt><dd>{{ s.note }}</dd></div> }
            <div><dt>Déclaré par</dt><dd>{{ s.by ?? '—' }}</dd></div>
          </dl>

          <h3>Fichiers</h3>
          @if (!s.files.length) { <p class="hint">Aucun fichier.</p> }
          <ul>
            @for (f of s.files; track f.id) {
              <li>@if (f.image) { <a [href]="url(s, f.id)" target="_blank" rel="noopener"><img [src]="url(s, f.id)" [alt]="kinds[f.kind]" loading="lazy" /></a> } @else { <hydra-icon name="pdf" /> }
                <a [href]="url(s, f.id)" target="_blank" rel="noopener">{{ kinds[f.kind] }}</a>
                @if (s.canWrite || (s.canDeclare && f.kind === 'PROOF' && !s.requestedOn)) { <button type="button" (click)="run(api.removeFile(s.id, f.id), 'Fichier retiré')" [attr.aria-label]="'Retirer : ' + kinds[f.kind]"><hydra-icon name="close" /></button> }</li>
            }
          </ul>

          @switch (step()) {
            @case ('file') {
              <section class="step"><h3>Ajouter un fichier</h3>
                @if (s.canWrite) {
                  <hydra-field label="C'est" for="sp-kind"><select #k id="sp-kind" class="hy-input" (change)="fileKind.set($any(k.value))">
                    @for (o of kindList; track o[0]) { <option [value]="o[0]" [selected]="o[0] === fileKind()">{{ o[1] }}</option> }</select></hydra-field>
                }
                <hydra-file-input inputId="sp-add" [(file)]="file" />
                <div class="acts"><hydra-button kind="main" icon="ok" label="Ajouter" [disabled]="!file()" why="Choisissez un fichier." [busy]="busy()" (press)="run(api.addFile(s.id, fileKind(), file()!), 'Fichier ajouté')" /><hydra-button label="Annuler" (press)="step.set('')" /></div></section>
            }
            @case ('cancel') {
              <section class="step"><h3>Annuler cet arrêt</h3>
                <hydra-field label="Pourquoi ?" for="sp-why"><input #w id="sp-why" class="hy-input" maxlength="300" [value]="text()" (input)="text.set(w.value); typing.set(true)" /></hydra-field>
                <div class="acts"><hydra-button kind="danger" icon="remove" label="Annuler l'arrêt" [disabled]="text().trim().length < 3" why="Écrivez le motif." [busy]="busy()" (press)="remove(s)" /><hydra-button label="Garder" (press)="step.set('')" /></div></section>
            }
            @case ('request') {
              <section class="step"><h3>Demande faite au client</h3>
                <div class="two"><hydra-field label="Demandé le" for="sp-on"><hydra-date-input inputId="sp-on" [value]="on()" (valueChange)="on.set($event); typing.set(true)" /></hydra-field>
                  <hydra-field label="N° de la lettre" for="sp-ref" [optional]="true"><input #r id="sp-ref" class="hy-input" maxlength="60" [value]="text()" (input)="text.set(r.value); typing.set(true)" /></hydra-field></div>
                <hydra-field label="La lettre avec le cachet du client" for="sp-paper" [optional]="true" help="Sans le cachet, la demande n'est pas prouvée."><hydra-file-input inputId="sp-paper" [(file)]="file" /></hydra-field>
                <div class="acts"><hydra-button kind="main" icon="send" label="Enregistrer la demande" [disabled]="!on()" why="Choisissez la date." [busy]="busy()" (press)="run(api.request(s.id, answer(s), file()), 'Demande enregistrée')" /><hydra-button label="Annuler" (press)="step.set('')" /></div></section>
            }
            @case ('refuse') {
              <section class="step"><h3>Le client a refusé</h3>
                <div class="two"><hydra-field label="Refusé le" for="sp-on2"><hydra-date-input inputId="sp-on2" [value]="on()" (valueChange)="on.set($event); typing.set(true)" /></hydra-field>
                  <hydra-field label="Sa raison" for="sp-text2" [optional]="true"><input #t id="sp-text2" class="hy-input" maxlength="500" [value]="text()" (input)="text.set(t.value); typing.set(true)" /></hydra-field></div>
                <hydra-field label="Sa réponse" for="sp-paper2" [optional]="true"><hydra-file-input inputId="sp-paper2" [(file)]="file" /></hydra-field>
                <div class="acts"><hydra-button kind="main" icon="refused" label="Enregistrer le refus" [disabled]="!on()" why="Choisissez la date." [busy]="busy()" (press)="run(api.refuse(s.id, answer(s), file()), 'Refus enregistré')" /><hydra-button label="Annuler" (press)="step.set('')" /></div></section>
            }
          }
          <hydra-history kind="STOP" [id]="s.id" [mark]="s" />
        </div>
      }
      @if (!step() && stop(); as s) {
        <div foot class="acts">
          @if (s.canWrite && s.state === 'TO_REQUEST') {
            @if (letters) { <hydra-button kind="main" icon="document" label="Préparer la lettre" link="/courriers" [params]="{ modele: 'STOP', arret: s.id }" /> }
            <hydra-button [kind]="letters ? 'plain' : 'main'" icon="send" label="Demande faite au client" (press)="start('request')" />
          }
          @if (s.canWrite && (s.state === 'WAITING' || s.state === 'TO_REQUEST' || s.state === 'REFUSED') && s.marketId) { <hydra-button [kind]="s.state === 'WAITING' ? 'main' : 'plain'" icon="ok" label="Accepté par un ordre" (press)="accept(s)" /> }
          @if (s.canWrite && s.state === 'WAITING') { <hydra-button icon="refused" label="Refusé" (press)="start('refuse')" /> }
          @if (s.canWrite && s.requestedOn && s.state !== 'ACCEPTED') { <hydra-button kind="quiet" icon="redo" label="Annuler la dernière étape" [busy]="busy()" (press)="run(api.undo(s.id, s.version), 'Étape annulée')" /> }
          @if (s.canWrite || s.canDeclare) {
            <hydra-button icon="photo" label="Ajouter un fichier" (press)="start('file')" />
            @if (s.state !== 'ACCEPTED' && s.state !== 'REFUSED') { <hydra-button icon="sign" [label]="s.open ? 'Fin de l\\'arrêt, modifier' : 'Modifier'" (press)="edit.emit(s); open.set(false)" /> }
            @if (s.state !== 'ACCEPTED' && (s.canWrite || !s.requestedOn)) { <hydra-button kind="quiet" icon="remove" label="Annuler l'arrêt" (press)="start('cancel')" /> }
          }
        </div>
      }
    </hydra-panel>
  `,
  styles: `
    .body { display: grid; gap: var(--hy-3); }
    .top { display: grid; justify-items: start; gap: var(--hy-1); }
    .top strong { font-size: var(--hy-text-l); }
    p, h3, dl, dd, ul { margin: 0; }
    h3 { font-size: var(--hy-text); }
    .next { padding: var(--hy-2) var(--hy-3); border-radius: var(--hy-r); color: var(--hy-info); background: var(--hy-info-soft); font-weight: 600; }
    .next.late { color: var(--hy-wait); background: var(--hy-wait-soft); }
    dl { display: grid; gap: var(--hy-2); }
    dt { color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    ul { display: flex; flex-wrap: wrap; gap: var(--hy-3); padding: 0; list-style: none; }
    li { display: flex; align-items: center; gap: var(--hy-2); }
    li img { width: 72px; height: 72px; object-fit: cover; border: 1px solid var(--hy-line); border-radius: var(--hy-r); }
    li button { min-width: var(--hy-touch); min-height: var(--hy-touch); border: 0; background: none; color: var(--hy-ink-2); cursor: pointer; }
    .step { display: grid; gap: var(--hy-3); padding: var(--hy-3); border: 1px solid var(--hy-line); border-radius: var(--hy-r-l); }
    .two { display: grid; grid-template-columns: 1fr 1fr; gap: var(--hy-3); align-items: start; }
    .acts { display: flex; flex-wrap: wrap; gap: var(--hy-2); }
    .hint { color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    @media (max-width: 600px) { .two { grid-template-columns: 1fr; } }
  `,
})
export class StopPanelComponent {
  readonly changed = output<void>();
  readonly edit = output<Stop>();
  /** The client accepts: the service order is typed in its own form. */
  readonly accepted = output<Stop>();
  protected readonly api = inject(DelayApi);
  private readonly msgs = inject(MessageService);
  /** T95: the letter of the request takes its number in the register, and its stamp says the request here by itself. */
  protected readonly letters = inject(AuthService).can(PERM.LETTER_WRITE);
  protected readonly states = STOP_STATES;
  protected readonly kinds = FILE_KINDS;
  protected readonly kindList = Object.entries(FILE_KINDS);
  protected readonly period = stopPeriod;
  protected readonly next = stopNext;
  protected readonly num = shown;
  protected readonly open = signal(false);
  protected readonly stop = signal<Stop | null>(null);
  protected readonly step = signal<Step>('');
  protected readonly on = signal('');
  protected readonly text = signal('');
  protected readonly file = signal<File | null>(null);
  protected readonly fileKind = signal<StopFileKind>('PROOF');
  protected readonly typing = signal(false);
  protected readonly busy = signal(false);
  protected readonly dirty = computed(() => this.typing() || !!this.file());

  show(s: Stop): void { this.stop.set(s); this.step.set(''); this.busy.set(false); this.open.set(true); }

  protected url(s: Stop, file: string): string { return this.api.fileUrl(s.id, file); }

  protected start(step: Step): void {
    this.on.set(tunisToday());
    this.text.set('');
    this.file.set(null);
    this.fileKind.set('PROOF');
    this.typing.set(false);
    this.step.set(step);
  }

  protected answer(s: Stop) { return { on: this.on(), text: this.text().trim() || null, version: s.version }; }

  protected accept(s: Stop): void { this.open.set(false); this.accepted.emit(s); }

  protected run(call: Observable<Stop>, done: string): void {
    if (this.busy()) return;
    this.busy.set(true);
    call.subscribe({
      next: s => { this.busy.set(false); this.stop.set(s); this.step.set(''); this.file.set(null); this.msgs.add({ severity: 'success', summary: done }); this.changed.emit(); },
      error: e => this.fail(e),
    });
  }

  protected remove(s: Stop): void {
    this.busy.set(true);
    this.api.cancel(s.id, this.text().trim(), s.version).subscribe({
      next: () => { this.busy.set(false); this.open.set(false); this.msgs.add({ severity: 'success', summary: 'Arrêt annulé' }); this.changed.emit(); },
      error: e => this.fail(e),
    });
  }

  private fail(e: unknown): void {
    this.busy.set(false);
    this.msgs.add({ severity: 'error', summary: 'Non enregistré', detail: serverMessage(e, 'Réessayez dans un instant.'), life: 9000 });
  }
}
