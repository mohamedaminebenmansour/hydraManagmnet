import { HttpClient } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, DestroyRef, OnInit, inject, input, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { MessageService } from 'primeng/api';
import { Observable, map } from 'rxjs';
import { WorkChecker } from '@app/core/models/site-entry.model';
import { ProjectMember } from '@app/core/models/project.model';
import { ProcessService } from '@app/core/services/process.service';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { LoadingComponent } from '@app/shared/ui/loading.component';

const PLACE = 'WORK_CHECK';

/** T315: the one person who checks the work of the chantier. Nobody chosen: HYDRA takes one and says so. The others may still check. */
@Component({
  selector: 'app-site-checker',
  imports: [LoadingComponent, ButtonComponent, IconComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <h2>Qui vérifie les travaux</h2>
    <div class="box">
      <span class="ic"><hydra-icon name="ok" /></span>
      <span class="who">
        @if (who(); as w) { <strong>{{ w.name }}</strong><em>{{ w.named ? 'Reçoit seul les travaux du chantier à vérifier. Les autres peuvent aider.' : 'Choisi par HYDRA, car personne n\\'est nommé ou présent. Les autres peuvent aider.' }}</em> }
        @else if (read()) { <strong>Personne</strong><em>Donnez le droit « Vérifier les saisies de terrain » à une personne du chantier.</em> }
        @else { <hydra-loading shape="small" /> }
      </span>
      @if (canManage() && !editing()) { <hydra-button label="Modifier" icon="sign" kind="quiet" (press)="edit()" /> }
      @if (editing()) {
        <div class="edit">
          <label>Personne
            <select class="hy-input" (change)="person.set($any($event.target).value)"><option value="">HYDRA choisit</option>
              @for (m of members(); track m.userId) { <option [value]="m.userId" [selected]="m.userId === person()">{{ m.fullName }}</option> }</select></label>
          <label>Remplaçant
            <select class="hy-input" [disabled]="!person()" (change)="deputy.set($any($event.target).value)"><option value="">Personne</option>
              @for (m of members(); track m.userId) { @if (m.userId !== person()) { <option [value]="m.userId" [selected]="m.userId === deputy()">{{ m.fullName }}</option> } }</select></label>
          <div class="do"><hydra-button kind="main" icon="ok" label="Enregistrer" [busy]="busy()" (press)="save()" /><hydra-button kind="quiet" label="Annuler" (press)="editing.set(false)" /></div>
        </div>
      }
    </div>
  `,
  styles: `
    :host { display: block; }
    h2 { margin: 0 0 var(--hy-2); font-size: var(--hy-text-l); }
    .box { display: flex; flex-wrap: wrap; align-items: center; gap: var(--hy-1) var(--hy-3); padding: var(--hy-3) var(--hy-4); border: 1px solid var(--hy-line); border-radius: var(--hy-r-l); background: var(--hy-surface); }
    .ic { display: grid; place-items: center; flex: none; width: 40px; height: 40px; border-radius: var(--hy-r); background: var(--hy-brand-soft); color: var(--hy-brand-strong); }
    .who { flex: 1 1 180px; min-width: 0; overflow-wrap: anywhere; }
    em { display: block; font-size: var(--hy-text-s); font-style: normal; color: var(--hy-ink-2); }
    .edit { flex: 1 0 100%; display: grid; grid-template-columns: repeat(auto-fit, minmax(min(220px, 100%), 1fr)); gap: var(--hy-3); padding-top: var(--hy-2); }
    label { display: grid; gap: var(--hy-1); font-weight: 600; font-size: var(--hy-text-s); }
    .do { grid-column: 1 / -1; display: flex; gap: var(--hy-2); }
  `,
})
export class SiteCheckerComponent implements OnInit {
  private readonly http = inject(HttpClient);
  private readonly process = inject(ProcessService);
  private readonly msgs = inject(MessageService);
  private readonly gone = inject(DestroyRef);
  readonly siteId = input.required<string>();
  readonly members = input.required<ProjectMember[]>();
  /** The gérant or an administrator of the chantier: the rule of the server. */
  readonly canManage = input(false);
  protected readonly who = signal<WorkChecker | null>(null);
  protected readonly read = signal(false);
  protected readonly editing = signal(false);
  protected readonly person = signal('');
  protected readonly deputy = signal('');
  protected readonly busy = signal(false);

  ngOnInit(): void { this.load(); }

  private load(): void {
    this.http.get<WorkChecker | null>('/api/field-entries/work-checker', { params: { projectId: this.siteId() } }).pipe(takeUntilDestroyed(this.gone))
      .subscribe({ next: w => { this.who.set(w); this.read.set(true); }, error: () => this.read.set(false) });
  }

  protected edit(): void {
    this.process.listRoleAssignees(this.siteId()).pipe(takeUntilDestroyed(this.gone)).subscribe(l => {
      const named = l.find(a => a.roleCode === PLACE);
      this.person.set(named?.userId ?? '');
      this.deputy.set(named?.substituteUserId ?? '');
      this.editing.set(true);
    });
  }

  protected save(): void {
    const person = this.person(), deputy = this.deputy() === person ? '' : this.deputy();
    const sent: Observable<boolean> = person
      ? this.process.upsertRoleAssignees(this.siteId(), { items: [{ roleCode: PLACE, userId: person, substituteUserId: deputy || null }] }).pipe(map(l => !!l))
      : this.process.deleteRoleAssignee(this.siteId(), PLACE);
    this.busy.set(true);
    // The service says itself what went wrong; the form then stays open with what was chosen.
    sent.pipe(takeUntilDestroyed(this.gone)).subscribe(ok => {
      this.busy.set(false);
      if (!ok) return;
      this.editing.set(false);
      this.msgs.add({ severity: 'success', summary: 'Vérification des travaux enregistrée' });
      this.load();
    });
  }
}
