import { ChangeDetectionStrategy, Component, inject, output, signal } from '@angular/core';
import { MessageService } from 'primeng/api';
import { Observable } from 'rxjs';
import { AuthService } from '@app/core/auth.service';
import { PERM } from '@app/core/permissions';
import { serverMessage } from '@app/core/services/bank.service';
import { qty } from '@app/features/field/site-day-words';
import { dateText } from '@app/shared/forms/date-text';
import { FieldComponent } from '@app/shared/forms/field.component';
import { FileInputComponent } from '@app/shared/forms/file-input.component';
import { MoneyInputComponent } from '@app/shared/forms/money-input.component';
import { HistoryComponent } from '@app/shared/history/history.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { MoneyComponent } from '@app/shared/ui/money.component';
import { PanelComponent } from '@app/shared/ui/panel.component';
import { StatusComponent } from '@app/shared/ui/status.component';
import { Extra, ExtraApi } from './extra.api';
import { STATES, extraNext, isOpen, lateNote } from './extra-words';

type Step = '' | 'price' | 'file' | 'drop' | 'cancel';

/** T122: one work in addition: its proof, its price for who may see it, and the one next step. */
@Component({
  selector: 'app-extra-panel',
  imports: [ButtonComponent, FieldComponent, FileInputComponent, HistoryComponent, IconComponent, MoneyComponent, MoneyInputComponent, PanelComponent, StatusComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-panel [title]="extra()?.what ?? 'Travail en plus'" [(open)]="open" [dirty]="typing()">
      @if (extra(); as e) {
        <div class="body">
          <div class="top"><hydra-status [tone]="states[e.state].tone" [label]="states[e.state].label" />
            @if (e.amount !== null) { <strong><hydra-money [value]="e.amount" /></strong> }
            <span>{{ e.projectName }} · {{ day(e.day) }}</span></div>
          <p class="next" [class.late]="e.late"><hydra-icon [name]="e.late ? 'late' : 'info'" /> {{ next(e) }}</p>
          @if (!e.orderRef && !['CANCELLED', 'DROPPED', 'ACCEPTED'].includes(e.state)) { <p class="next late"><hydra-icon name="document" /> Aucun ordre écrit : demandez-le au client et joignez-le ici.</p> }
          <dl>
            <div><dt>Quantité</dt><dd>{{ num(e.quantity) }} {{ e.unit }}</dd></div>
            <div><dt>Pourquoi</dt><dd>{{ e.cause }}</dd></div>
            <div><dt>Demandé par</dt><dd>{{ e.askedBy ?? 'Personne, trouvé sur place' }}</dd></div>
            @if (e.orderRef) { <div><dt>Ordre écrit</dt><dd>{{ e.orderRef }}</dd></div> }
            <div><dt>Article</dt><dd>{{ e.article ?? 'Pas dans le bordereau' }}</dd></div>
            @if (e.price !== null) { <div><dt>Prix unitaire HT</dt><dd><hydra-money [value]="e.price" />{{ e.ownPrice ? '' : ' (prix de l\\'article)' }}</dd></div> }
            @if (e.place) { <div><dt>Lieu</dt><dd>{{ e.place }}</dd></div> }
            <div><dt>Fait par</dt><dd>{{ e.party ?? 'Notre équipe' }}</dd></div>
            @if (e.note) { <div><dt>Note</dt><dd>{{ e.note }}</dd></div> }
            <div><dt>Noté par</dt><dd>{{ e.author }}@if (after(e); as a) { <small>{{ a }}</small> }</dd></div>
          </dl>
          @if (e.files.length) { <div class="photos">@for (f of e.files; track f; let i = $index) {
            <a [href]="api.file(e.id, f)" target="_blank" rel="noopener"><img [src]="api.file(e.id, f)" [alt]="'Fichier ' + (i + 1)" loading="lazy" (error)="$any($event.target).hidden = true" /><span>Fichier {{ i + 1 }}</span></a> }</div>
          } @else { <p class="hint">Aucune photo.</p> }

          @switch (step()) {
            @case ('price') {
              <section class="step"><hydra-field label="Prix d'une unité, hors taxes" for="xp-price" [help]="'Pour 1 ' + e.unit + '. Il partira dans la demande au client.'"><hydra-money-input inputId="xp-price" [value]="price()" (valueChange)="price.set($event); typing.set(true)" /></hydra-field></section>
            }
            @case ('file') {
              <section class="step">
                <hydra-field label="N° de l'ordre du client" for="xp-ref" [optional]="true" help="Laissez vide pour une photo."><input #r id="xp-ref" class="hy-input" maxlength="80" [value]="text()" (input)="put(r.value)" /></hydra-field>
                <hydra-file-input inputId="xp-file" [(file)]="file" />
              </section>
            }
            @case ('drop') { <section class="step"><hydra-field label="Pourquoi ne pas le demander ?" for="xp-why" help="La raison reste visible. Vous pourrez changer d'avis."><input #w id="xp-why" class="hy-input" maxlength="300" [value]="text()" (input)="put(w.value)" /></hydra-field></section> }
            @case ('cancel') { <section class="step"><hydra-field label="Pourquoi l'annuler ?" for="xp-no" help="Pour une ligne notée par erreur. Elle reste dans la liste, sans compter."><input #c id="xp-no" class="hy-input" maxlength="300" [value]="text()" (input)="put(c.value)" /></hydra-field></section> }
          }
          <hydra-history kind="EXTRA" [id]="e.id" [mark]="e" />
        </div>
      }
      @if (mine(); as e) {
        <div foot class="acts">
          @switch (step()) {
            @case ('price') { <hydra-button kind="main" icon="ok" label="Enregistrer le prix" [disabled]="!price()" why="Écrivez le prix." [busy]="busy()" (press)="run(api.price(e.id, price(), e.version), 'Prix enregistré')" /><hydra-button label="Retour" (press)="go('')" /> }
            @case ('file') { <hydra-button kind="main" icon="ok" label="Ajouter" [disabled]="!file()" why="Choisissez un fichier." [busy]="busy()" (press)="run(api.addFile(e.id, file()!, text().trim() || null), 'Fichier ajouté')" /><hydra-button label="Retour" (press)="go('')" /> }
            @case ('drop') { <hydra-button kind="main" icon="ok" label="Ne pas demander" [disabled]="short()" why="Écrivez le motif." [busy]="busy()" (press)="run(api.drop(e.id, text().trim(), e.version), 'Décision enregistrée')" /><hydra-button label="Retour" (press)="go('')" /> }
            @case ('cancel') { <hydra-button kind="danger" icon="remove" label="Annuler ce travail" [disabled]="short()" why="Écrivez le motif." [busy]="busy()" (press)="run(api.cancel(e.id, text().trim(), e.version), 'Travail annulé')" /><hydra-button label="Garder" (press)="go('')" /> }
            @default {
              @if (e.canFollow && prices && e.state === 'TO_PRICE') { <hydra-button kind="main" icon="count" label="Fixer le prix" (press)="go('price')" /> }
              @if (e.canFollow && e.state === 'TO_ASK' && e.marketId) { <hydra-button kind="main" icon="money" label="Demander au client" link="/a-reclamer" [params]="{ kind: 'EXTRA_WORK', project: e.projectName }" /> }
              @if (e.claimId && reads) { <hydra-button [kind]="e.state === 'LETTER' ? 'main' : 'plain'" icon="money" label="Voir la demande" link="/a-reclamer" [params]="{ reclamation: e.claimId }" /> }
              <hydra-button icon="photo" [label]="e.orderRef ? 'Ajouter un fichier' : 'Ajouter l\\'ordre écrit'" (press)="go('file')" />
              @if (canChange(e)) {
                @if (e.canWrite && writes) { <hydra-button icon="sign" label="Corriger" (press)="edit.emit(e)" /> }
                @if (e.canFollow && prices && e.state === 'TO_ASK') { <hydra-button icon="count" label="Changer le prix" (press)="go('price')" /> }
                @if (e.canFollow) { <hydra-button kind="quiet" icon="close" label="Ne pas demander" (press)="go('drop')" /> }
                <hydra-button kind="quiet" icon="remove" label="Annuler" (press)="go('cancel')" />
              }
              @if (e.canFollow && e.state === 'DROPPED' && !e.claimId) { <hydra-button icon="redo" label="Changer d'avis" [busy]="busy()" (press)="run(api.takeBack(e.id, e.version), 'Travail à demander')" /> }
            }
          }
        </div>
      }
    </hydra-panel>
  `,
  styles: `
    .body { display: grid; gap: var(--hy-3); }
    .top { display: grid; justify-items: start; gap: var(--hy-1); }
    .top strong { font-size: var(--hy-text-l); }
    p, dl, dd { margin: 0; }
    .next { padding: var(--hy-2) var(--hy-3); border-radius: var(--hy-r); color: var(--hy-info); background: var(--hy-info-soft); font-weight: 600; }
    .next.late { color: var(--hy-wait); background: var(--hy-wait-soft); }
    dl { display: grid; gap: var(--hy-2); }
    dt, small, .hint { color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    dd { overflow-wrap: anywhere; }
    small { display: block; }
    .photos { display: grid; grid-template-columns: repeat(auto-fill, minmax(130px, 1fr)); gap: var(--hy-2); }
    .photos a { display: grid; gap: var(--hy-1); font-size: var(--hy-text-s); }
    img { width: 100%; aspect-ratio: 4 / 3; object-fit: cover; border-radius: var(--hy-r); }
    img[hidden] { display: none; }
    .step { display: grid; gap: var(--hy-3); padding: var(--hy-3); border: 1px solid var(--hy-line); border-radius: var(--hy-r-l); }
    .acts { display: flex; flex-wrap: wrap; gap: var(--hy-2); }
  `,
})
export class ExtraPanelComponent {
  readonly changed = output<void>();
  readonly edit = output<Extra>();
  protected readonly api = inject(ExtraApi);
  private readonly msgs = inject(MessageService);
  private readonly auth = inject(AuthService);
  protected readonly prices = this.auth.can(PERM.CLIENT_PRICE_READ);
  protected readonly reads = this.auth.can(PERM.MARKET_READ);
  protected readonly writes = this.auth.can(PERM.EXTRA_WRITE);
  protected readonly states = STATES;
  protected readonly next = extraNext;
  protected readonly after = lateNote;
  protected readonly canChange = isOpen;
  protected readonly day = dateText;
  protected readonly num = qty;
  protected readonly open = signal(false);
  protected readonly extra = signal<Extra | null>(null);
  protected readonly step = signal<Step>('');
  protected readonly text = signal('');
  protected readonly price = signal<number | null>(null);
  protected readonly file = signal<File | null>(null);
  protected readonly typing = signal(false);
  protected readonly busy = signal(false);

  show(e: Extra): void { this.extra.set(e); this.busy.set(false); this.go(''); this.open.set(true); }
  close(): void { this.typing.set(false); this.open.set(false); }

  /** The one who may do something here; a cancelled line has no button. */
  protected mine(): Extra | null { const e = this.extra(); return e && (e.canWrite || e.canFollow) && e.state !== 'CANCELLED' ? e : null; }
  protected short(): boolean { return this.text().trim().length < 3; }
  protected put(v: string): void { this.text.set(v); this.typing.set(true); }

  protected go(step: Step): void {
    this.text.set('');
    this.file.set(null);
    this.price.set(this.extra()?.price ?? null);
    this.typing.set(false);
    this.step.set(step);
  }

  protected run(call: Observable<Extra>, done: string): void {
    if (this.busy()) return;
    this.busy.set(true);
    call.subscribe({
      next: e => { this.busy.set(false); this.extra.set(e); this.go(''); this.msgs.add({ severity: 'success', summary: done }); this.changed.emit(); },
      error: err => { this.busy.set(false); this.msgs.add({ severity: 'error', summary: 'Non enregistré', detail: serverMessage(err, 'Réessayez dans un instant.'), life: 9000 }); },
    });
  }
}
