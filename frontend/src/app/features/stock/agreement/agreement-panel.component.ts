import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, output, signal } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { MessageService } from 'primeng/api';
import { Observable, switchMap } from 'rxjs';
import { serverMessage } from '@app/core/services/bank.service';
import { todayInTunis } from '@app/features/field/site-day-words';
import { DateInputComponent } from '@app/shared/forms/date-input.component';
import { dateText } from '@app/shared/forms/date-text';
import { FieldComponent } from '@app/shared/forms/field.component';
import { PAPER_LOST, PaperComponent, sendPaper } from '@app/shared/forms/paper.component';
import { PickComponent, PickOption } from '@app/shared/forms/pick.component';
import { AskService } from '@app/shared/ui/ask.service';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { PanelComponent } from '@app/shared/ui/panel.component';
import { Agreement, AgreementApi, Answer, Item, Site } from './agreement.api';

const ANSWERS: { value: Answer | ''; label: string }[] = [
  { value: '', label: 'Pas encore' }, { value: 'ACCEPTED', label: 'Accepté' }, { value: 'NOTED', label: 'Avec remarques' }, { value: 'REFUSED', label: 'Refusé' }];

/** One material shown to the client: what, when it left, what the client said. A new line asks the chantier and the article only. */
@Component({
  selector: 'app-agreement-panel',
  imports: [ButtonComponent, DateInputComponent, FieldComponent, PanelComponent, PaperComponent, PickComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-panel [title]="row() ? row()!.item : 'Matériel à faire accepter'" [(open)]="open" [dirty]="dirty()">
      <div class="form" (input)="dirty.set(true)">
        @if (row(); as r) { <p class="hint">{{ r.project }}@if (r.days) { · chez le client depuis {{ r.days }} jour{{ r.days > 1 ? 's' : '' }} }</p> }
        @else {
          @if (sites().length > 1) {
            <hydra-field label="Chantier" for="ag-site"><select id="ag-site" class="hy-input" (change)="toSite($any($event.target).value)">
              @if (!site()) { <option value="">Choisir…</option> }
              @for (s of sites(); track s.id) { <option [value]="s.id" [selected]="s.id === site()">{{ s.name }}</option> }</select></hydra-field>
          }
          <hydra-field label="Matériel" for="ag-item"><hydra-pick inputId="ag-item" [options]="items()" [chosen]="item()?.label ?? ''" placeholder="Tuyau, vanne, ciment…" emptyText="Cet article n'est pas au catalogue."
            (picked)="item.set($event); dirty.set(true)" /></hydra-field>
        }
        @if (reads()) {
          <dl><dt>Marque ou fournisseur</dt><dd>{{ row()!.brand || '—' }}</dd><dt>Dossier</dt><dd>{{ row()!.reference || '—' }}</dd><dt>Envoyé le</dt><dd>{{ day(row()!.sentOn) || '—' }}</dd>
            <dt>Réponse le</dt><dd>{{ day(row()!.answeredOn) || '—' }}</dd><dt>Remarque</dt><dd>{{ row()!.note || '—' }}</dd></dl>
        } @else {
          <hydra-field label="Marque ou fournisseur" for="ag-brand" [optional]="true"><input #b id="ag-brand" class="hy-input" maxlength="120" [value]="brand()" (input)="brand.set(b.value)" /></hydra-field>
          <hydra-field label="Numéro du dossier" for="ag-ref" [optional]="true"><input #n id="ag-ref" class="hy-input" maxlength="60" [value]="reference()" (input)="reference.set(n.value)" /></hydra-field>
          <hydra-field label="Envoyé au client le" for="ag-sent" [optional]="true" help="Vide : le dossier est encore à envoyer."><hydra-date-input inputId="ag-sent" [value]="sent()" (valueChange)="sent.set($event ?? ''); dirty.set(true)" /></hydra-field>
          @if (row() && sent()) {
            <div class="answers" role="radiogroup" aria-label="Réponse du client"><span>Réponse du client</span>
              @for (a of answers; track a.value) { <button type="button" role="radio" [attr.aria-checked]="answer() === a.value" [class.on]="answer() === a.value" (click)="say(a.value)">{{ a.label }}</button> }</div>
            @if (answer()) { <hydra-field label="Réponse le" for="ag-day"><hydra-date-input inputId="ag-day" [value]="answered()" (valueChange)="answered.set($event ?? ''); dirty.set(true)" /></hydra-field> }
          }
          <hydra-field [label]="answer() === 'REFUSED' || answer() === 'NOTED' ? 'Ce que le client a dit' : 'Remarque'" for="ag-note" [optional]="answer() !== 'REFUSED' && answer() !== 'NOTED'">
            <textarea #t id="ag-note" class="hy-input" rows="3" maxlength="500" [value]="note()" (input)="note.set(t.value)"></textarea></hydra-field>
        }
        <hydra-paper inputId="ag-file" [url]="'/api/material-approvals/' + row()?.id + '/paper'" [has]="!!row()?.hasPaper" [canWrite]="!reads()" [(file)]="file" (fileChange)="dirty.set(true)" />
        @if (problem()) { <p class="bad" role="alert">{{ problem() }}</p> }
      </div>
      <ng-container ngProjectAs="[foot]">
        @if (!reads()) {
          @if (row() && !row()!.answeredOn) { <hydra-button kind="quiet" icon="remove" label="Retirer" (press)="remove()" /> }
          <hydra-button kind="main" icon="ok" label="Enregistrer" [busy]="busy()" (press)="save()" />
        }
      </ng-container>
    </hydra-panel>
  `,
  styles: `
    .form { display: grid; gap: var(--hy-4); }
    p, dl, dd { margin: 0; }
    .hint, dt, .answers span { color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    dl { display: grid; gap: var(--hy-1); } dd { margin-bottom: var(--hy-2); }
    .bad { color: var(--hy-bad); font-weight: 600; }
    .answers { display: grid; grid-template-columns: 1fr 1fr; gap: var(--hy-2); }
    .answers span { grid-column: 1 / -1; }
    .answers button { min-height: var(--hy-touch); border: 1px solid var(--hy-line); border-radius: var(--hy-r); background: var(--hy-surface); color: var(--hy-ink); font: inherit; cursor: pointer; }
    .answers button.on { border-color: var(--hy-brand); background: var(--hy-brand-soft); font-weight: 700; }
  `,
})
export class AgreementPanelComponent {
  readonly saved = output<void>();
  private readonly api = inject(AgreementApi);
  private readonly ask = inject(AskService);
  private readonly msgs = inject(MessageService);
  private readonly gone = inject(DestroyRef);
  protected readonly answers = ANSWERS;
  protected readonly day = dateText;
  protected readonly open = signal(false);
  protected readonly dirty = signal(false);
  protected readonly busy = signal(false);
  protected readonly problem = signal('');
  protected readonly row = signal<Agreement | null>(null);
  protected readonly reads = computed(() => !!this.row() && !this.row()!.canWrite);
  protected readonly sites = signal<Site[]>([]);
  protected readonly site = signal('');
  protected readonly items = signal<PickOption[]>([]);
  protected readonly item = signal<PickOption | null>(null);
  protected readonly brand = signal('');
  protected readonly reference = signal('');
  protected readonly sent = signal('');
  protected readonly answer = signal<Answer | ''>('');
  protected readonly answered = signal('');
  protected readonly note = signal('');
  protected readonly file = signal<File | null>(null);
  private readonly http = inject(HttpClient);
  private id = '';

  show(r: Agreement): void {
    this.start(r);
    this.brand.set(r.brand ?? '');
    this.reference.set(r.reference ?? '');
    this.sent.set(r.sentOn ?? '');
    this.answer.set(r.state === 'WAITING' || r.state === 'TO_SEND' ? '' : r.state);
    this.answered.set(r.answeredOn ?? '');
    this.note.set(r.note ?? '');
  }

  create(sites: Site[], site: string): void {
    this.start(null);
    this.id = crypto.randomUUID();
    this.sites.set(sites);
    this.toSite(sites.some(s => s.id === site) ? site : sites.length === 1 ? sites[0].id : '');
  }

  private start(r: Agreement | null): void {
    this.row.set(r);
    this.id = r?.id ?? '';
    for (const s of [this.brand, this.reference, this.sent, this.answered, this.note, this.problem]) s.set('');
    this.answer.set('');
    this.item.set(null);
    this.file.set(null);
    this.dirty.set(false);
    this.open.set(true);
  }

  protected toSite(id: string): void {
    this.site.set(id);
    if (!id) return;
    this.api.items(id).pipe(takeUntilDestroyed(this.gone)).subscribe({ next: (r: { items: Item[] }) => this.items.set(r.items.map(i => ({ id: i.id, label: i.label, detail: i.unit }))),
      error: () => this.problem.set('Le catalogue n\'est pas lu. Fermez et réessayez.') });
  }

  protected say(a: Answer | ''): void {
    this.answer.set(a);
    this.dirty.set(true);
    if (a && !this.answered()) this.answered.set(todayInTunis());
  }

  protected save(): void {
    const r = this.row(), same = { brand: this.brand() || null, reference: this.reference() || null, sentOn: this.sent() || null, note: this.note() || null }, a = this.sent() ? this.answer() : '';
    if (!r && (!this.site() || !this.item())) { this.problem.set(this.site() ? 'Choisissez le matériel.' : 'Choisissez le chantier.'); return; }
    this.send(r ? this.api.change(r.id, { ...same, answer: a || null, answeredOn: a ? this.answered() || null : null, version: r.version })
      : this.api.add({ id: this.id, projectId: this.site(), itemId: this.item()!.id, ...same }), 'Enregistré');
  }

  protected async remove(): Promise<void> {
    const r = this.row()!;
    if (await this.ask.ask({ title: 'Retirer ce matériel ?', text: `${r.item} ne sera plus suivi sur ${r.project}.`, yes: 'Retirer', danger: true })) this.send(this.api.remove(r.id, r.version), 'Retiré', false);
  }

  private send(call: Observable<void>, done: string, withFile = true): void {
    this.busy.set(true);
    this.problem.set('');
    call.pipe(switchMap(() => sendPaper(this.http, `/api/material-approvals/${this.id}/paper`, withFile ? this.file() : null)), takeUntilDestroyed(this.gone)).subscribe({
      next: kept => { this.busy.set(false); this.dirty.set(false); this.open.set(false); this.msgs.add(kept ? { severity: 'success', summary: done } : PAPER_LOST); this.saved.emit(); },
      error: e => { this.busy.set(false); this.problem.set(serverMessage(e, 'Rien n\'est enregistré. Réessayez.')); },
    });
  }
}
