import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, output, signal } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { MessageService } from 'primeng/api';
import { Observable, switchMap } from 'rxjs';
import { serverMessage } from '@app/core/services/bank.service';
import { DateInputComponent } from '@app/shared/forms/date-input.component';
import { dateText } from '@app/shared/forms/date-text';
import { FieldComponent } from '@app/shared/forms/field.component';
import { PAPER_LOST, PaperComponent, sendPaper } from '@app/shared/forms/paper.component';
import { HistoryComponent } from '@app/shared/history/history.component';
import { AskService } from '@app/shared/ui/ask.service';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { PanelComponent } from '@app/shared/ui/panel.component';
import { ALL_KINDS, DatedPaper, KINDS, PaperApi, Site, leftText } from './papers.api';

/** One paper: which, of whom, until when. Renewed = its new day. A caution or a guarantee is only read here: a button opens its page. */
@Component({
  selector: 'app-paper-panel',
  imports: [ButtonComponent, DateInputComponent, FieldComponent, HistoryComponent, PanelComponent, PaperComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-panel [title]="row() ? names[row()!.kind] : 'Nouveau papier à renouveler'" [(open)]="open" [dirty]="dirty()">
      <div class="form" (input)="dirty.set(true)">
        @if (row(); as r) { <p class="hint">{{ left(r.days) }} · {{ r.project ?? 'toute l\\'entreprise' }}</p> }
        @if (reads()) {
          @if (row(); as r) { <dl><dt>De qui</dt><dd>{{ r.who }}</dd><dt>Numéro</dt><dd>{{ r.reference || '—' }}</dd><dt>Finit le</dt><dd>{{ day(r.endsOn) }}</dd><dt>Note</dt><dd>{{ r.note || '—' }}</dd></dl>
            @if (r.source === 'CAUTION') { <hydra-button icon="open" label="Ouvrir le marché" [link]="'/marches/' + r.targetId" [params]="{ onglet: 'attendu' }" /> }
            @if (r.source === 'GUARANTEE') { <hydra-button icon="open" label="Ouvrir le contrat" [link]="'/sous-traitants/' + r.targetId" /> } }
        } @else {
          <hydra-field label="Quel papier ?" for="dp-kind"><select id="dp-kind" class="hy-input" (change)="kind.set($any($event.target).value)">
            @if (!kind()) { <option value="">Choisir…</option> }
            @for (k of kinds; track k[0]) { <option [value]="k[0]" [selected]="k[0] === kind()">{{ k[1] }}</option> }</select></hydra-field>
          <hydra-field label="De qui ?" for="dp-who" help="Votre entreprise, un engin, un fournisseur ou un sous-traitant. Avec le nom exact d'un fournisseur ou d'un sous-traitant, HYDRA le dit avant de le payer."><input #w id="dp-who" class="hy-input" maxlength="120" list="dp-names" autocomplete="off" [value]="who()" (input)="who.set(w.value)" />
            <datalist id="dp-names">@for (n of parties(); track n) { <option [value]="n"></option> }</datalist></hydra-field>
          <hydra-field [label]="row() ? 'Finit le (nouvelle date s\\'il est renouvelé)' : 'Finit le'" for="dp-end"><hydra-date-input inputId="dp-end" [value]="end()" (valueChange)="end.set($event ?? ''); dirty.set(true)" /></hydra-field>
          <hydra-field label="Chantier" for="dp-site" [optional]="true"><select id="dp-site" class="hy-input" (change)="site.set($any($event.target).value)">
            <option value="">Toute l'entreprise</option>
            @for (s of sites(); track s.id) { <option [value]="s.id" [selected]="s.id === site()">{{ s.name }}</option> }</select></hydra-field>
          <hydra-field label="Prévenir combien de jours avant ?" for="dp-days"><input #d id="dp-days" class="hy-input" inputmode="numeric" maxlength="3" [value]="remind()" (input)="remind.set(d.value)" /></hydra-field>
          <hydra-field label="Numéro" for="dp-ref" [optional]="true"><input #n id="dp-ref" class="hy-input" maxlength="60" [value]="reference()" (input)="reference.set(n.value)" /></hydra-field>
          <hydra-field label="Note" for="dp-note" [optional]="true"><input #t id="dp-note" class="hy-input" maxlength="300" [value]="note()" (input)="note.set(t.value)" /></hydra-field>
        }
        <hydra-paper inputId="dp-file" [url]="'/api/dated-papers/' + row()?.id + '/paper'" [has]="!!row()?.hasPaper" [canWrite]="!reads()" [(file)]="file" (fileChange)="dirty.set(true)" />
        @if (problem()) { <p class="bad" role="alert">{{ problem() }}</p> }
        @if (row()?.source === 'OWN') { <hydra-history kind="DATED_PAPER" [id]="row()!.id" [mark]="row()" /> }
      </div>
      <ng-container ngProjectAs="[foot]">
        @if (!reads()) {
          @if (row()) { <hydra-button kind="quiet" icon="remove" label="Ne plus suivre" (press)="stop()" /> }
          <hydra-button kind="main" icon="ok" label="Enregistrer" [busy]="busy()" (press)="save()" />
        }
      </ng-container>
    </hydra-panel>
  `,
  styles: `
    .form { display: grid; gap: var(--hy-4); }
    p, dl, dd { margin: 0; }
    .hint, dt { color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    dl { display: grid; gap: var(--hy-1); } dd { margin-bottom: var(--hy-2); }
    .bad { color: var(--hy-bad); font-weight: 600; }
  `,
})
export class PaperPanelComponent {
  readonly saved = output<void>();
  private readonly api = inject(PaperApi);
  private readonly ask = inject(AskService);
  private readonly msgs = inject(MessageService);
  private readonly gone = inject(DestroyRef);
  protected readonly names = ALL_KINDS;
  protected readonly kinds = Object.entries(KINDS);
  protected readonly left = leftText;
  protected readonly day = dateText;
  protected readonly open = signal(false);
  protected readonly dirty = signal(false);
  protected readonly busy = signal(false);
  protected readonly problem = signal('');
  protected readonly row = signal<DatedPaper | null>(null);
  protected readonly reads = computed(() => !!this.row() && !this.row()!.canWrite);
  protected readonly sites = signal<Site[]>([]);
  protected readonly parties = signal<string[]>([]);
  protected readonly site = signal('');
  protected readonly kind = signal('');
  protected readonly who = signal('');
  protected readonly end = signal('');
  protected readonly remind = signal('30');
  protected readonly reference = signal('');
  protected readonly note = signal('');
  protected readonly file = signal<File | null>(null);
  private readonly http = inject(HttpClient);
  private id = '';

  show(r: DatedPaper | null, sites: Site[], parties: string[] = []): void {
    this.parties.set(parties);
    this.row.set(r);
    this.id = r?.id ?? crypto.randomUUID();
    this.sites.set(sites);
    this.site.set(r?.projectId ?? '');
    this.kind.set(r?.kind ?? '');
    this.who.set(r?.who ?? '');
    this.end.set(r?.endsOn ?? '');
    this.remind.set(String(r?.remindDays ?? 30));
    this.reference.set(r?.reference ?? '');
    this.note.set(r?.note ?? '');
    this.problem.set('');
    this.file.set(null);
    this.dirty.set(false);
    this.open.set(true);
  }

  protected save(): void {
    const days = Number(this.remind());
    const wrong = !this.kind() ? 'Choisissez quel papier.' : this.who().trim().length < 2 ? 'Dites de qui est ce papier.' : !this.end() ? 'Dites quel jour ce papier finit.'
      : !Number.isInteger(days) || days < 1 || days > 180 ? 'Prévenir de 1 à 180 jours avant.' : '';
    if (wrong) { this.problem.set(wrong); return; }
    const r = this.row(), p = { id: this.id, projectId: this.site() || null, kind: this.kind(), who: this.who().trim(), reference: this.reference().trim() || null, endsOn: this.end(), remindDays: days, note: this.note().trim() || null, version: r?.version ?? 0 };
    this.send(r ? this.api.change(p) : this.api.add(p), r && this.end() > r.endsOn ? 'Papier renouvelé' : 'Enregistré');
  }

  protected async stop(): Promise<void> {
    const r = this.row()!;
    if (await this.ask.ask({ title: 'Ne plus suivre ce papier ?', text: `${this.names[r.kind]}, ${r.who} : HYDRA ne préviendra plus.`, yes: 'Ne plus suivre', danger: true })) this.send(this.api.close(r), 'Papier plus suivi', false);
  }

  private send(call: Observable<void>, done: string, withFile = true): void {
    this.busy.set(true);
    this.problem.set('');
    call.pipe(switchMap(() => sendPaper(this.http, `/api/dated-papers/${this.id}/paper`, withFile ? this.file() : null)), takeUntilDestroyed(this.gone)).subscribe({
      next: kept => { this.busy.set(false); this.dirty.set(false); this.open.set(false); this.msgs.add(kept ? { severity: 'success', summary: done } : PAPER_LOST); this.saved.emit(); },
      error: e => { this.busy.set(false); this.problem.set(serverMessage(e, 'Rien n\'est enregistré. Réessayez.')); },
    });
  }
}
