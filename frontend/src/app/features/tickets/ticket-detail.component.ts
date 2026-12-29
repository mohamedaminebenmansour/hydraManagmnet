import { ChangeDetectionStrategy, Component, OnInit, computed, inject, signal } from '@angular/core';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { MessageService } from 'primeng/api';
import { Observable } from 'rxjs';
import { AuthService } from '@app/core/auth.service';
import { PERM } from '@app/core/permissions';
import { TicketService, PhotoResponse, TimelineEntry } from '@app/core/services/ticket.service';
import { Ticket } from '@app/core/models/ticket.model';
import { FieldComponent } from '@app/shared/forms/field.component';
import { HistoryComponent } from '@app/shared/history/history.component';
import { roleVisual } from '@app/shared/hydra-design';
import { AskService } from '@app/shared/ui/ask.service';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { EmptyComponent } from '@app/shared/ui/empty.component';
import { ErrorComponent } from '@app/shared/ui/error.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { PageComponent } from '@app/shared/ui/page.component';
import { StatusComponent } from '@app/shared/ui/status.component';
import { statusTone, statusVisual, typeVisual } from './signalement-visual';
import { TicketGiveComponent } from '@app/shared/ticket-give.component';
import { TicketPhotosComponent } from './ticket-photos.component';
import { NOTE_MIN, TicketResolveComponent } from './ticket-resolve.component';
import { LoadingComponent } from '@app/shared/ui/loading.component';

type Refusal = { status?: number; error?: { message?: string } };

/** One signalement: its state, the one next action, the photos, the messages. The server says which actions the person may do. */
@Component({
    selector: 'app-ticket-detail',
    changeDetection: ChangeDetectionStrategy.OnPush,
    imports: [LoadingComponent, ButtonComponent, EmptyComponent, ErrorComponent, FieldComponent, HistoryComponent, IconComponent, PageComponent, RouterLink, StatusComponent,
        TicketGiveComponent, TicketPhotosComponent, TicketResolveComponent],
    templateUrl: './ticket-detail.component.html',
    styleUrl: './ticket-detail.component.scss'
})
export class TicketDetailComponent implements OnInit {
  private ticketService = inject(TicketService);
  private route = inject(ActivatedRoute);
  private router = inject(Router);
  private auth = inject(AuthService);
  private msgs = inject(MessageService);
  private asker = inject(AskService);

  ticket = signal<Ticket | null>(null);
  actions = signal<string[]>([]);
  timeline = signal<TimelineEntry[]>([]);
  photos = signal<PhotoResponse[]>([]);
  notFound = signal(false);
  problem = signal('');
  sending = signal(false);
  resolving = signal(false);
  giving = signal(false);
  canGive = computed(() => this.canWrite() && this.actions().includes('ASSIGN'));
  commentBody = signal('');
  commenting = signal(false);
  private ticketId = '';
  canWrite = computed(() => this.auth.can(PERM.TICKET_WRITE));

  isVisa = computed(() => this.ticket()?.type === 'VISA_DOCUMENT');
  primaryAction = computed(() => this.isVisa() ? null : ['VERIFY', 'RESOLVE', 'START'].find(x => this.actions().includes(x)) ?? null);
  secondaryActions = computed(() => this.isVisa() ? [] : this.actions().filter(x => x === 'REOPEN' || x === 'CANCEL'));
  visaTransitions = computed(() => this.isVisa() ? this.actions() : []);
  afterCount = computed(() => this.photos().filter(p => p.phase === 'AFTER').length);
  subtitle = computed(() => {
    const t = this.ticket(), who = this.timeline().find(e => e.kind === 'SYSTEM')?.authorName;
    return t ? [t.categoryLabel ?? t.category ?? typeVisual(t.type).label, `${who ? 'par ' + who + ', ' : ''}le ${this.fmtDate(t.createdAt)}`].join(' · ') : '';
  });
  /** Only what is known: an empty line teaches nothing on a phone. */
  facts = computed(() => {
    const t = this.ticket();
    if (!t) { return []; }
    const rows: [string, string | null | undefined, boolean?][] = [
      ['Chantier', t.projectName], ['Ouvrage', t.ouvrageName], ['Lieu / PK', t.locationText], ['Responsable', t.assignedToName ?? 'Personne pour le moment'],
      ['Responsable externe', t.responsiblePartyName], ['Échéance', t.dueAt ? this.relativeDue(t.dueAt, t.status) : null, t.overdue],
      ['Origine', t.type === 'RESERVE' && t.origin ? (t.origin === 'CLIENT' ? 'Visite client' : 'Contrôle interne') : null],
    ];
    return rows.filter(r => !!r[1]).map(([label, value, late]) => ({ label, value, late: !!late }));
  });

  readonly actionLabels: Record<string, string> = {
    START: 'Démarrer', RESOLVE: 'Marquer résolu', VERIFY: 'Vérifier et clore',
    REOPEN: 'Rouvrir', CANCEL: 'Annuler le signalement'
  };
  statusV = statusVisual;
  tone = statusTone;

  ngOnInit(): void {
    this.ticketId = this.route.snapshot.paramMap.get('id') ?? '';
    if (this.ticketId) { this.loadAll(); } else { this.notFound.set(true); }
  }

  loadAll(): void {
    this.problem.set('');
    this.ticketService.get(this.ticketId).subscribe({
      next: t => { this.ticket.set(t); this.loadSecondary(); },
      error: (err: Refusal) => {
        if (err.status === 404 || err.status === 403) { this.ticket.set(null); this.notFound.set(true); }
        else if (this.ticket()) { this.failed('Page non mise à jour', err); }
        else { this.problem.set(err.error?.message ?? 'Impossible de charger ce signalement.'); }
      }
    });
  }

  private loadSecondary(): void {
    this.ticketService.actions(this.ticketId).subscribe({ next: a => this.actions.set(a ?? []), error: () => this.actions.set([]) });
    this.loadTimeline();
    this.loadPhotos();
  }

  /** What is already shown stays when the network is lost. */
  private loadTimeline(): void { this.ticketService.timeline(this.ticketId).subscribe({ next: t => this.timeline.set(t ?? []), error: () => {} }); }
  loadPhotos(): void { this.ticketService.photos(this.ticketId).subscribe({ next: p => this.photos.set(p ?? []), error: () => {} }); }

  async doAction(code: string): Promise<void> {
    const id = this.ticketId, s = this.ticketService;
    // A visa: the code is the next state.
    if (this.isVisa()) { this.run(s.setStatus(id, code), 'État mis à jour'); return; }
    switch (code) {
      case 'START': this.run(s.start(id), 'Signalement démarré'); break;
      case 'RESOLVE': this.resolving.set(true); break;
      case 'VERIFY':
        if (await this.asker.ask({ title: 'Clore ce signalement ?', yes: 'Oui, clore', no: 'Pas encore',
          text: this.afterCount() ? 'Regardez les photos « Après » : le problème est réglé ?' : 'Le problème est réglé ? Aucune photo « Après » n\'a été ajoutée.' })) { this.run(s.verify(id), 'Signalement clos'); }
        break;
      case 'REOPEN': await this.withReason('Rouvrir ce signalement ?', 'Il revient « En cours ».', 'Qu\'est-ce qui reste à faire ?', 'Rouvrir', false, why => s.reopen(id, why), 'Signalement rouvert'); break;
      case 'CANCEL': await this.withReason('Annuler ce signalement ?', 'Il ne demandera plus rien à personne. Il reste dans la liste, avec votre motif.', 'Pourquoi ?', 'Annuler le signalement', true,
        why => s.cancel(id, why), 'Signalement annulé'); break;
    }
  }

  /** The reason written comes back in the window when it could not be sent. */
  private async withReason(title: string, text: string, why: string, yes: string, danger: boolean, call: (why: string) => Observable<Ticket>, done: string, written = ''): Promise<void> {
    const reason = await this.asker.askWhy({ title, text, why, yes, no: 'Retour', danger, min: NOTE_MIN, written });
    if (reason) { this.run(call(reason), done, () => void this.withReason(title, text, why, yes, danger, call, done, reason)); }
  }

  private run(call: Observable<Ticket>, done: string, again?: () => void): void {
    if (this.sending()) { return; }
    this.sending.set(true);
    call.subscribe({
      next: () => { this.sending.set(false); this.msgs.add({ severity: 'success', summary: done }); this.loadAll(); },
      error: (err: Refusal) => { this.sending.set(false); this.failed('Action non enregistrée', err); if (err.status === 0) { again?.(); } else { this.loadAll(); } }
    });
  }

  private failed(summary: string, err: Refusal): void {
    this.msgs.add({ severity: 'error', summary, detail: err.error?.message ?? 'Réessayez.' });
  }

  sendComment(): void {
    const body = this.commentBody().trim();
    if (!body || this.commenting()) { return; }
    this.commenting.set(true);
    this.ticketService.comment(this.ticketId, body).subscribe({
      next: () => { this.commenting.set(false); this.commentBody.set(''); this.msgs.add({ severity: 'success', summary: 'Message envoyé' }); this.loadTimeline(); },
      error: (err: Refusal) => { this.commenting.set(false); this.failed('Message non envoyé', err); }
    });
  }

  back(): void { void this.router.navigate(['/tickets']); }

  // ── words of the page ──────────────────────────────────────────────────
  fmtDate(s: string | null | undefined): string {
    if (!s) { return '—'; }
    const d = new Date(s);
    if (isNaN(d.getTime())) { return s; }
    return d.toLocaleDateString('fr-FR', { day: '2-digit', month: '2-digit', year: 'numeric' });
  }

  relativeTime(iso: string): string {
    const d = new Date(iso); const now = Date.now();
    const diff = (now - d.getTime()) / 1000;
    if (diff < 60) { return "à l'instant"; }
    if (diff < 3600) { return `il y a ${Math.floor(diff / 60)} min`; }
    if (diff < 86400) { return `il y a ${Math.floor(diff / 3600)} h`; }
    if (diff < 86400 * 7) { return `il y a ${Math.floor(diff / 86400)} j`; }
    return this.fmtDate(iso);
  }

  relativeDue(dueAt: string | null | undefined, status: string | null | undefined): string {
    if (!dueAt) { return '—'; }
    const d = new Date(dueAt); const today = new Date(); today.setHours(0, 0, 0, 0);
    const diff = Math.round((d.getTime() - today.getTime()) / 86400000);
    if (status && ['CLOSED', 'CANCELLED', 'AS_BUILT'].includes(status)) { return this.fmtDate(dueAt); }
    if (diff < 0) { return `en retard de ${-diff} jour${-diff > 1 ? 's' : ''}`; }
    if (diff === 0) { return "aujourd'hui"; }
    return `dans ${diff} jour${diff > 1 ? 's' : ''}`;
  }

  timelineText(e: TimelineEntry): string {
    const name = e.authorName ?? 'Quelqu\'un';
    const role = e.authorRole ? ` (${roleVisual(e.authorRole).label})` : '';
    if (e.kind === 'STATUS_CHANGE' && e.toStatusLabel) {
      return `${name}${role} a passé en ${e.toStatusLabel}`;
    }
    if (e.kind === 'SYSTEM') { return e.body ?? ''; }
    return name + role;
  }
}
