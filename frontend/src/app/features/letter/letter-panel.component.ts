import { ChangeDetectionStrategy, Component, computed, inject, output, signal } from '@angular/core';
import { MessageService } from 'primeng/api';
import { Observable } from 'rxjs';
import { serverMessage } from '@app/core/services/bank.service';
import { dateText } from '@app/shared/forms/date-text';
import { DateInputComponent } from '@app/shared/forms/date-input.component';
import { FieldComponent } from '@app/shared/forms/field.component';
import { FileInputComponent } from '@app/shared/forms/file-input.component';
import { HistoryComponent } from '@app/shared/history/history.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { PanelComponent } from '@app/shared/ui/panel.component';
import { StatusComponent } from '@app/shared/ui/status.component';
import { Letter, LetterApi } from './letter.api';
import { CHANNELS, FILES, letterNext, remindPlace, stateOf, tunisToday } from './letter-words';

type Step = '' | 'stamp' | 'file' | 'close' | 'cancel';

/** T95 (LR1 to LR5): one letter: where it is, its papers, and the one next step. */
@Component({
  selector: 'app-letter-panel',
  imports: [ButtonComponent, DateInputComponent, FieldComponent, FileInputComponent, HistoryComponent, IconComponent, PanelComponent, StatusComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-panel [title]="title()" [(open)]="open" [dirty]="!!step() && (typing() || !!file())">
      @if (letter(); as l) {
        <div class="body">
          <div class="top"><hydra-status [tone]="look(l).tone" [label]="look(l).label" /><strong>{{ l.subject }}</strong>
            <span>{{ l.direction === 'OUT' ? 'À' : 'De' }} {{ l.partyName }} · {{ l.projectName }}</span></div>
          <p class="next" [class.late]="l.late"><hydra-icon [name]="l.late ? 'late' : 'info'" /> {{ next(l) }}</p>
          @if (l.direction === 'OUT' && l.state === 'DONE' && !l.proven && !l.cancelReason && !l.aboutKind) { <p class="next late"><hydra-icon name="late" /> Aucune copie avec cachet : l'envoi n'est pas prouvé.</p> }
          <dl>
            <div><dt>Daté du</dt><dd>{{ day(l.datedOn) }}</dd></div>
            @if (l.receivedOn) { <div><dt>{{ l.direction === 'OUT' ? 'Date du cachet' : 'Reçu le' }}</dt><dd>{{ day(l.receivedOn) }}</dd></div> }
            <div><dt>Moyen</dt><dd>{{ channels[l.channel] }}</dd></div>
            @if (l.theirRef) { <div><dt>Leur référence</dt><dd>{{ l.theirRef }}</dd></div> }
            @if (l.replyTo) { <div><dt>Répond à</dt><dd>{{ l.replyTo }}</dd></div> }
            @if (l.link) { <div><dt>Au sujet de</dt><dd>{{ l.link }}</dd></div> }
            <div><dt>Écrit par</dt><dd>{{ l.by ?? '—' }}</dd></div>
          </dl>
          @if (l.body) { <details><summary>Lire le texte</summary><p class="text" [attr.dir]="l.lang === 'AR' ? 'rtl' : null">{{ l.body }}</p></details> }

          <h3>Fichiers</h3>
          @if (!l.files.length) { <p class="hint">Aucun fichier.</p> }
          <ul>
            @for (f of l.files; track f.id) {
              <li>@if (f.image) { <a [href]="api.fileUrl(l.id, f.id)" target="_blank" rel="noopener"><img [src]="api.fileUrl(l.id, f.id)" [alt]="kinds[f.kind]" loading="lazy" /></a> } @else { <hydra-icon name="pdf" /> }
                <a [href]="api.fileUrl(l.id, f.id)" target="_blank" rel="noopener">{{ kinds[f.kind] }}</a>
                @if (l.canWrite && !l.cancelReason) { <button type="button" (click)="run(api.removeFile(l.id, f.id), 'Fichier retiré')" [attr.aria-label]="'Retirer : ' + kinds[f.kind]"><hydra-icon name="close" /></button> }</li>
            }
          </ul>

          @switch (step()) {
            @case ('stamp') {
              <section class="step"><h3>La copie avec le cachet</h3>
                <hydra-field label="La copie tamponnée" for="lp-scan" help="Ou l'accusé de réception de la poste."><hydra-file-input inputId="lp-scan" [(file)]="file" /></hydra-field>
                <hydra-field label="Date écrite sur le cachet" for="lp-on" help="C'est elle qui fait partir le délai de réponse."><hydra-date-input inputId="lp-on" [value]="on()" (valueChange)="on.set($event); typing.set(true)" /></hydra-field>
                <div class="acts"><hydra-button kind="main" icon="ok" label="Enregistrer le cachet" [disabled]="!on() || !file()" [why]="file() ? 'Écrivez la date du cachet.' : 'Ajoutez la copie tamponnée.'" [busy]="busy()" (press)="run(api.stamp(l.id, on(), l.version, file()), 'Envoi prouvé')" /><hydra-button label="Retour" (press)="step.set('')" /></div></section>
            }
            @case ('file') {
              <section class="step"><h3>Ajouter un fichier</h3><hydra-file-input inputId="lp-add" [(file)]="file" />
                <div class="acts"><hydra-button kind="main" icon="ok" label="Ajouter" [disabled]="!file()" why="Choisissez un fichier." [busy]="busy()" (press)="run(api.addFile(l.id, file()!), 'Fichier ajouté')" /><hydra-button label="Retour" (press)="step.set('')" /></div></section>
            }
            @case ('close') {
              <section class="step"><h3>Terminer sans courrier de réponse</h3>
                <hydra-field label="Pourquoi ?" for="lp-why" help="Par exemple : réponse donnée par téléphone."><input #w id="lp-why" class="hy-input" maxlength="300" [value]="text()" (input)="text.set(w.value); typing.set(true)" /></hydra-field>
                <div class="acts"><hydra-button kind="main" icon="ok" label="Terminer" [disabled]="text().trim().length < 3" why="Écrivez le motif." [busy]="busy()" (press)="run(api.close(l.id, text().trim(), l.version), 'Courrier terminé')" /><hydra-button label="Retour" (press)="step.set('')" /></div></section>
            }
            @case ('cancel') {
              <section class="step"><h3>Annuler ce courrier</h3>
                <hydra-field label="Pourquoi ?" for="lp-why2" [help]="cancelHelp(l)"><input #x id="lp-why2" class="hy-input" maxlength="300" [value]="text()" (input)="text.set(x.value); typing.set(true)" /></hydra-field>
                <div class="acts"><hydra-button kind="danger" icon="remove" label="Annuler le courrier" [disabled]="text().trim().length < 3" why="Écrivez le motif." [busy]="busy()" (press)="run(api.cancel(l.id, text().trim(), l.version), 'Courrier annulé')" /><hydra-button label="Garder" (press)="step.set('')" /></div></section>
            }
          }
          <hydra-history kind="LETTER" [id]="l.id" [mark]="l" />
        </div>
      }
      @if (!step() && letter(); as l) {
        <div foot class="acts">
          @if (l.canWrite && !l.cancelReason) {
            @if (l.state === 'DRAFT') { <hydra-button kind="main" icon="ok" label="Donner le numéro" [busy]="busy()" (press)="run(api.issue(l.id, l.version), 'Courrier numéroté')" /> }
            @if (l.state === 'TO_PROVE') { <hydra-button kind="main" icon="photo" label="Copie avec cachet" (press)="start('stamp')" /> }
            @if (l.state === 'TO_SEND') { @if (place(l); as p) { <hydra-button kind="main" icon="send" label="Dire qu'elle est partie" [link]="p[0]" [params]="p[1]" /> } }
            @if (l.state === 'TO_ANSWER') { <hydra-button kind="main" icon="send" label="Répondre" (press)="reply.emit(l); open.set(false)" /> }
            @if (l.state === 'WAITING') { <hydra-button kind="main" icon="todo" label="Enregistrer leur réponse" (press)="reply.emit(l); open.set(false)" /> }
          }
          @if (l.direction === 'OUT') { <a class="print" [href]="api.pdfUrl(l.id)" target="_blank" rel="noopener"><hydra-icon name="pdf" /> {{ l.number ? 'Imprimer' : 'Voir le projet' }}</a> }
          @if (l.canWrite && !l.cancelReason) {
            @if (l.state === 'DRAFT' || l.direction === 'IN') { <hydra-button icon="sign" label="Modifier" (press)="edit.emit(l); open.set(false)" /> }
            <hydra-button icon="photo" label="Ajouter un fichier" (press)="start('file')" />
            @if (l.state === 'WAITING' || l.state === 'TO_ANSWER' || l.state === 'TO_PROVE') { <hydra-button kind="quiet" icon="ok" label="Terminer" (press)="start('close')" /> }
            @if (l.closeNote) { <hydra-button kind="quiet" icon="redo" label="Rouvrir" [busy]="busy()" (press)="run(api.close(l.id, null, l.version), 'Courrier rouvert')" /> }
            <hydra-button kind="quiet" icon="remove" label="Annuler" (press)="start('cancel')" />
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
    dl { display: grid; grid-template-columns: 1fr 1fr; gap: var(--hy-2) var(--hy-3); }
    dt { color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    summary { min-height: var(--hy-touch); display: flex; align-items: center; color: var(--hy-brand); font-weight: 600; cursor: pointer; }
    .text { padding: var(--hy-3); border: 1px solid var(--hy-line); border-radius: var(--hy-r); white-space: pre-line; }
    ul { display: flex; flex-wrap: wrap; gap: var(--hy-3); padding: 0; list-style: none; }
    li { display: flex; align-items: center; gap: var(--hy-2); }
    li img { width: 72px; height: 72px; object-fit: cover; border: 1px solid var(--hy-line); border-radius: var(--hy-r); }
    li button { min-width: var(--hy-touch); min-height: var(--hy-touch); border: 0; background: none; color: var(--hy-ink-2); cursor: pointer; }
    .step { display: grid; gap: var(--hy-3); padding: var(--hy-3); border: 1px solid var(--hy-line); border-radius: var(--hy-r-l); }
    .acts { display: flex; flex-wrap: wrap; gap: var(--hy-2); }
    .print { display: inline-flex; align-items: center; gap: var(--hy-2); min-height: var(--hy-touch); padding: 0 var(--hy-4); border: 1px solid var(--hy-line); border-radius: var(--hy-r); color: var(--hy-ink); font-weight: 600; text-decoration: none; }
    .hint { color: var(--hy-ink-2); font-size: var(--hy-text-s); }
  `,
})
export class LetterPanelComponent {
  readonly changed = output<void>();
  readonly edit = output<Letter>();
  readonly reply = output<Letter>();
  protected readonly api = inject(LetterApi);
  private readonly msgs = inject(MessageService);
  protected readonly channels = CHANNELS;
  protected readonly kinds = FILES;
  protected readonly look = stateOf;
  protected readonly next = letterNext;
  protected readonly place = (l: Letter) => remindPlace(l.aboutKind, l.aboutId, l.aboutMarketId);
  protected readonly day = dateText;
  protected readonly open = signal(false);
  protected readonly letter = signal<Letter | null>(null);
  protected readonly step = signal<Step>('');
  protected readonly on = signal('');
  protected readonly text = signal('');
  protected readonly file = signal<File | null>(null);
  protected readonly typing = signal(false);
  protected readonly busy = signal(false);
  protected readonly title = computed(() => { const l = this.letter(); return l?.number ? `Courrier ${l.number}` : 'Brouillon de courrier'; });

  show(l: Letter): void { this.letter.set(l); this.step.set(''); this.file.set(null); this.typing.set(false); this.busy.set(false); this.open.set(true); }

  protected cancelHelp(l: Letter): string {
    if (!l.number) return '';
    const kept = 'Le numéro reste dans le registre, avec cette raison.';
    return l.proven && l.direction === 'OUT' && l.link ? `${kept} La demande faite par cette lettre est annulée aussi (${l.link}), sauf si le client a déjà répondu.` : kept;
  }

  protected start(step: Step): void { this.on.set(tunisToday()); this.text.set(''); this.file.set(null); this.typing.set(false); this.step.set(step); }

  protected run(call: Observable<Letter>, done: string): void {
    if (this.busy()) return;
    this.busy.set(true);
    call.subscribe({
      next: l => { this.busy.set(false); this.show(l); this.msgs.add({ severity: 'success', summary: done, detail: l.number ?? '' }); this.changed.emit(); },
      error: e => { this.busy.set(false); this.msgs.add({ severity: 'error', summary: 'Non enregistré', detail: serverMessage(e, 'Réessayez dans un instant.'), life: 9000 }); },
    });
  }
}
