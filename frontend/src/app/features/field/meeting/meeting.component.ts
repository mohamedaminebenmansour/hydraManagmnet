import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ActivatedRoute, Router } from '@angular/router';
import { MessageService } from 'primeng/api';
import { Subscription } from 'rxjs';
import { serverMessage } from '@app/core/services/bank.service';
import { dateText } from '@app/shared/forms/date-text';
import { FieldComponent } from '@app/shared/forms/field.component';
import { saveFile } from '@app/shared/list/list-state';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { EmptyComponent } from '@app/shared/ui/empty.component';
import { ErrorComponent } from '@app/shared/ui/error.component';
import { ListRowComponent } from '@app/shared/ui/list-row.component';
import { PageComponent } from '@app/shared/ui/page.component';
import { StatusComponent } from '@app/shared/ui/status.component';
import { WeekApi, WeekPage } from '../week/week.api';
import { RESULTS, blockLine, mondayOf, weekSay } from '../week/week-words';
import { DecideComponent } from './decide.component';
import { DecisionsComponent } from './decisions.component';
import { Decision, MeetingApi, MeetingPage } from './meeting.api';
import { LoadingComponent } from '@app/shared/ui/loading.component';

/** T229 « Réunion de chantier » (docs/modules/field/reunion.md): one page, in the order people speak: what was decided, the week, what blocks, the reserves, what we decide now. */
@Component({
  selector: 'app-meeting',
  imports: [LoadingComponent, ButtonComponent, DecideComponent, DecisionsComponent, EmptyComponent, ErrorComponent, FieldComponent, ListRowComponent, PageComponent, StatusComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-page title="Réunion de chantier" sub="Une page pour la réunion. Chaque décision a une personne et une date.">
      <ng-container ngProjectAs="[action]">
        @if (page()?.projectId) {
          <hydra-button icon="export" label="Exporter Excel" [busy]="exporting()" (press)="excel()" />
          <hydra-button icon="document" label="Imprimer" (press)="print()" />
        }
      </ng-container>
      @if (failed()) { <hydra-error text="Impossible de lire la réunion." (retry)="load()" /> }
      @else if (page(); as p) {
        @if (!p.projectId) { <hydra-empty icon="site" text="Aucun chantier en cours pour vous." /> }
        @else {
          <div class="pick">
            <hydra-field label="Chantier" for="mt-site"><select #s id="mt-site" class="hy-input" (change)="go({ chantier: s.value, jour: null })">@for (x of p.sites; track x.id) { <option [value]="x.id" [selected]="x.id === p.projectId">{{ x.name }}</option> }</select></hydra-field>
            <hydra-field label="Réunion du" for="mt-day"><select #d id="mt-day" class="hy-input" (change)="go({ jour: d.value })">@for (x of days(); track x.day) { <option [value]="x.day" [selected]="x.day === p.day">{{ x.label }}</option> }</select></hydra-field>
          </div>

          <section class="card" aria-labelledby="mt-1"><h2 id="mt-1">1. Décidé avant, pas encore fait</h2>
            @if (p.before.length) { <app-decisions [list]="p.before" [earlier]="true" [busy]="busy()" (close)="close($event)" /> } @else { <p>Rien ne reste des réunions d'avant.</p> }</section>

          <section class="card" aria-labelledby="mt-2"><h2 id="mt-2">2. La semaine</h2>
            @if (week(); as w) {
              @if (w.tasks.length) {
                <p>{{ say(w) }}</p>
                <ul>@for (t of w.tasks; track t.id) { <li><span><strong><bdi>{{ t.what }}</bdi></strong><small>{{ t.who ?? 'Personne n\\'est choisi' }}{{ t.missing && t.result !== 'DONE' ? '. Il manque : ' + t.missing : '' }}</small></span>
                  @if (t.result) { <hydra-status [tone]="results[t.result].tone" [label]="results[t.result].label" /> }</li> }</ul>
              } @else { <p>Rien d'écrit pour cette semaine.</p> }
              @for (b of blocks(); track b.id) { <hydra-list-row [icon]="b.icon" [title]="b.title" [detail]="b.detail" [late]="b.late" [link]="b.link" /> }
              <div class="link"><hydra-button kind="quiet" icon="month" label="Ouvrir la semaine" link="/semaine" [params]="{ chantier: p.projectId, semaine: w.week }" /></div>
            } @else if (weekFailed()) { <p>La semaine ne se lit pas maintenant.</p> } @else { <hydra-loading shape="small" /> }</section>

          @if (p.problems) {
            <section class="card" aria-labelledby="mt-3"><h2 id="mt-3">3. Réserves et problèmes ouverts</h2>
              @for (x of p.problems; track x.id) { <hydra-list-row icon="problem" [title]="x.title" [detail]="detail(x)" [late]="x.late ? 'En retard' : ''" [link]="'/tickets/' + x.id" /> } @empty { <p>Aucun.</p> }
              @if (p.problemCount > p.problems.length) { <div class="link"><hydra-button kind="quiet" icon="problem" [label]="'Voir les ' + p.problemCount" link="/tickets" [params]="{ projectId: p.projectId }" /></div> }</section>
          }

          <section class="card" aria-labelledby="mt-4"><h2 id="mt-4">{{ p.problems ? '4' : '3' }}. Décidé {{ p.day === p.today ? 'aujourd\\'hui' : 'le ' + date(p.day) }}</h2>
            <app-decisions [list]="p.decisions" [busy]="busy()" (close)="close($event)" />
            @if (!p.decisions.length && !p.mayWrite) { <p>Rien d'écrit.</p> }
            @if (p.mayWrite) { <app-decide [page]="p" (added)="load()" /> }</section>

          <section class="card words" aria-labelledby="mt-5"><h2 id="mt-5">Présents et notes</h2>
            @if (p.mayWrite) {
              <div class="edit">
                <hydra-field label="Présents" for="mt-present" [optional]="true"><input #r id="mt-present" class="hy-input" maxlength="1000" placeholder="Ex. : chef de chantier, représentant du client" [value]="present()" (input)="write(r.value, null)" /></hydra-field>
                <hydra-field label="Notes" for="mt-notes" [optional]="true"><textarea #n id="mt-notes" class="hy-input" rows="4" maxlength="4000" [value]="notes()" (input)="write(null, n.value)"></textarea></hydra-field>
                @if (dirty()) { <div><hydra-button kind="main" icon="ok" label="Enregistrer" [busy]="busy() === 'words'" (press)="save()" /></div> }
              </div>
            }
            <p class="read" [class.only]="!p.mayWrite"><b>Présents :</b> {{ present() || '…' }}</p><p class="read notes" [class.only]="!p.mayWrite">{{ notes() }}</p></section>
          <p class="sign">Signatures :</p>
        }
      } @else { <hydra-loading shape="page" /> }
    </hydra-page>
  `,
  styleUrl: './meeting.component.scss',
})
export class MeetingComponent {
  private readonly api = inject(MeetingApi);
  private readonly weeks = inject(WeekApi);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly msgs = inject(MessageService);
  private readonly gone = inject(DestroyRef);
  private request?: Subscription;
  private weekRequest?: Subscription;
  private asked: Record<string, string> = {};
  protected readonly page = signal<MeetingPage | null>(null);
  protected readonly week = signal<WeekPage | null>(null);
  protected readonly weekFailed = signal(false);
  protected readonly failed = signal(false);
  protected readonly exporting = signal(false);
  protected readonly busy = signal('');
  protected readonly present = signal('');
  protected readonly notes = signal('');
  protected readonly dirty = signal(false);
  protected readonly results = RESULTS;
  protected readonly date = dateText;
  protected readonly blocks = computed(() => (this.week()?.sees ?? []).map(blockLine));
  /** Today first, then the days that have a meeting. */
  protected readonly days = computed(() => { const p = this.page()!, past = p.past.filter(x => x.heldOn !== p.today).map(x => ({ day: x.heldOn, label: dateText(x.heldOn) }));
    const all = [{ day: p.today, label: 'Aujourd\'hui, ' + dateText(p.today) }, ...past]; return all.some(x => x.day === p.day) ? all : [...all, { day: p.day, label: dateText(p.day) }]; });

  constructor() {
    this.route.queryParamMap.pipe(takeUntilDestroyed()).subscribe(q => {
      const site = q.get('chantier'), day = q.get('jour') ?? '';
      this.asked = { ...(site ? { projectId: site } : {}), ...(/^\d{4}-\d{2}-\d{2}$/.test(day) && !Number.isNaN(Date.parse(day)) ? { day } : {}) };
      this.dirty.set(false);
      this.load();
    });
  }

  protected go(params: Record<string, string | null>): void { void this.router.navigate([], { relativeTo: this.route, queryParams: params, queryParamsHandling: 'merge' }); }
  protected say(w: WeekPage): string { return weekSay(w.tasks) + '.'; }
  protected detail(x: NonNullable<MeetingPage['problems']>[number]): string { return [x.type === 'RESERVE' ? 'Réserve' : 'Problème', x.who, x.dueOn ? 'pour le ' + dateText(x.dueOn) : ''].filter(Boolean).join(', '); }

  protected load(): void {
    this.failed.set(false);
    this.request?.unsubscribe();
    this.request = this.api.page(this.asked).pipe(takeUntilDestroyed(this.gone)).subscribe({
      next: p => {
        this.page.set(p);
        if (!this.dirty()) { this.present.set(p.meeting?.present ?? ''); this.notes.set(p.meeting?.notes ?? ''); }
        this.readWeek(p);
      },
      error: () => this.failed.set(true),
    });
  }
  private readWeek(p: MeetingPage): void {
    const week = mondayOf(p.day);
    if (!p.projectId || this.week()?.projectId === p.projectId && this.week()?.week === week) return;
    this.week.set(null);
    this.weekFailed.set(false);
    this.weekRequest?.unsubscribe();
    this.weekRequest = this.weeks.page({ projectId: p.projectId, week }).pipe(takeUntilDestroyed(this.gone)).subscribe({ next: w => this.week.set(w), error: () => this.weekFailed.set(true) });
  }

  protected write(present: string | null, notes: string | null): void { if (present !== null) this.present.set(present); if (notes !== null) this.notes.set(notes); this.dirty.set(true); }
  protected save(): void {
    const p = this.page()!;
    this.busy.set('words');
    this.api.save(p.projectId!, p.day, this.present(), this.notes(), p.meeting?.version ?? null).pipe(takeUntilDestroyed(this.gone)).subscribe({
      next: () => { this.busy.set(''); this.dirty.set(false); this.msgs.add({ severity: 'success', summary: 'Réunion enregistrée' }); this.load(); }, error: err => this.refused(err) });
  }
  protected close(d: Decision): void {
    this.busy.set(d.id);
    this.api.done(d.id, !d.done).pipe(takeUntilDestroyed(this.gone)).subscribe({ next: () => { this.busy.set(''); this.load(); }, error: err => this.refused(err) });
  }
  private refused(err: unknown): void { this.busy.set(''); this.msgs.add({ severity: 'error', summary: serverMessage(err, 'Rien n\'est enregistré. Réessayez.') }); }

  protected print(): void { window.print(); }
  protected excel(): void {
    this.exporting.set(true);
    this.api.export(this.page()!.projectId!).pipe(takeUntilDestroyed(this.gone)).subscribe({ next: b => { this.exporting.set(false); saveFile(b, 'decisions.xlsx'); }, error: () => { this.exporting.set(false); this.msgs.add({ severity: 'error', summary: 'L\'Excel n\'a pas pu être fait. Réessayez.' }); } });
  }
}
