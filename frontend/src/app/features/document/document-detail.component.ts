import { Component, OnInit, computed, inject, signal, viewChild } from '@angular/core';
import { ActivatedRoute, Router } from '@angular/router';
import { FormsModule } from '@angular/forms';
import { DialogModule } from 'primeng/dialog';
import { SelectModule } from 'primeng/select';
import { TagModule } from 'primeng/tag';
import { ChipModule } from 'primeng/chip';
import { ProgressBarModule } from 'primeng/progressbar';
import { MessageService } from 'primeng/api';
import { AuthService } from '@app/core/auth.service';
import { PERM } from '@app/core/permissions';
import { DocumentRights, DocumentService, OpenOutcome, isPreviewable } from '@app/core/services/document.service';
import { TicketService } from '@app/core/services/ticket.service';
import {
  DOC_TYPE_LABELS, DOC_STATUS_LABELS, DOC_STATUS_SEVERITY, Document, Revision
} from '@app/core/models/document.model';
import { Ticket, TICKET_STATUS_LABELS, TICKET_STATUS_SEVERITY } from '@app/core/models/ticket.model';
import { HistoryComponent } from '@app/shared/history/history.component';
import { EmptyStateComponent } from '@app/shared/empty-state.component';
import { LoadErrorComponent } from '@app/shared/load-error.component';
import { serverMessage } from '@app/core/services/bank.service';
import { AskService } from '@app/shared/ui/ask.service';
import { FileInputComponent } from '@app/shared/forms/file-input.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { DocumentFileActionsComponent } from '@app/shared/document-file-actions.component'; // PHASE-B-DOC-ACTIONS
import { DocumentEditComponent } from './document-edit.component';
import { LoadingComponent } from '@app/shared/ui/loading.component';

@Component({
    selector: 'app-document-detail',
    imports: [DocumentEditComponent, LoadingComponent, ButtonComponent, HistoryComponent, FormsModule, DialogModule, SelectModule, TagModule, ChipModule,
        FileInputComponent, ProgressBarModule, EmptyStateComponent, LoadErrorComponent,
        DocumentFileActionsComponent // PHASE-B-DOC-ACTIONS
    ],
    templateUrl: './document-detail.component.html',
    styleUrl: './document-detail.component.scss'
})
export class DocumentDetailComponent implements OnInit {
  private documentService = inject(DocumentService);
  private ticketService = inject(TicketService);
  private route = inject(ActivatedRoute);
  private router = inject(Router);
  private auth = inject(AuthService);
  private msgs = inject(MessageService);
  private asker = inject(AskService);

  doc = signal<Document | null>(null);
  revisions = signal<Revision[]>([]);
  revisionsLoading = signal(true);
  revisionsError = signal(false);
  loading = signal(true);
  notFound = signal(false);

  showRevDialog = false;
  revLabel = '';
  revNote = '';
  uploadProgress = signal(0);
  uploading = signal(false);
  /** Kept after a refusal: it can leave again (T307). */
  readonly revFile = signal<File | null>(null);

  docId: string | null = null;
  canUpload = computed(() => this.auth.can(PERM.DOCUMENT_UPLOAD));
  canDelete = computed(() => this.auth.can(PERM.DOCUMENT_DELETE));
  removing = signal(false);
  canLink = computed(() => this.auth.can(PERM.DOCUMENT_UPLOAD) || this.auth.can(PERM.TICKET_WRITE));

  // ── link / unlink ticket ──────────────────────────────────────────
  showLinkDialog = false;
  linking = signal(false);
  ticketOptions = signal<Ticket[]>([]);
  ticketsLoading = signal(false);
  ticketsError = signal(false);
  selectedTicketId: string | null = null;

  ngOnInit(): void {
    this.docId = this.route.snapshot.paramMap.get('id');
    if (!this.docId) { this.notFound.set(true); this.loading.set(false); return; }
    this.load();
  }

  /** Nothing is offered until the server answered. */
  protected readonly rights = signal<DocumentRights>({ change: false, approve: false, archive: false });
  protected readonly edit = viewChild(DocumentEditComponent);
  protected readonly approving = signal(false);

  protected waits(d: Document): boolean { return d.status === 'DRAFT' || d.status === 'IN_REVIEW'; }

  /** The revision on the screen is sent with it: a newer file asks to be read first (T332). */
  protected approve(d: Document): void {
    if (this.approving()) return;
    this.approving.set(true);
    this.documentService.update(d.id, { status: 'APPROVED', seenRev: d.currentRev }).subscribe({
      next: () => { this.approving.set(false); this.msgs.add({ severity: 'success', summary: 'Document approuvé', detail: d.reference }); this.load(); },
      error: err => { this.approving.set(false); this.msgs.add({ severity: 'error', summary: 'Pas approuvé', detail: serverMessage(err, 'Réessayez dans un instant.') }); this.load(); },
    });
  }

  protected load(): void {
    if (!this.docId) { return; }
    this.loading.set(true);
    this.documentService.get(this.docId).subscribe({
      next: d => { this.doc.set(d); this.loading.set(false); this.loadRevisions(); this.documentService.rights(d.id).subscribe({ next: r => this.rights.set(r), error: () => {} }); },
      error: err => {
        this.loading.set(false);
        if (err.status === 404 || err.status === 403) { this.notFound.set(true); }
        else { this.msgs.add({ severity: 'error', summary: 'Erreur', detail: 'Chargement impossible' }); }
      }
    });
  }

  loadRevisions(): void {
    if (!this.docId) { return; }
    this.revisionsLoading.set(true);
    this.revisionsError.set(false);
    this.documentService.revisions(this.docId).subscribe({
      next: list => { this.revisions.set(list ?? []); this.revisionsLoading.set(false); },
      error: () => { this.revisions.set([]); this.revisionsError.set(true); this.revisionsLoading.set(false); }
    });
  }

  typeLabel(t: string | null | undefined): string { return t ? (DOC_TYPE_LABELS[t] ?? t) : '—'; }
  statusLabel(s: string | null | undefined): string { return s ? (DOC_STATUS_LABELS[s] ?? s) : '—'; }
  statusSeverity(s: string | null | undefined): 'success'|'info'|'warn'|'danger'|'secondary'|'contrast' { return (s && DOC_STATUS_SEVERITY[s]) || 'secondary'; }

  fmtDate(iso: string | null | undefined): string {
    if (!iso) { return '—'; }
    const d = new Date(iso);
    if (isNaN(d.getTime())) { return iso; }
    return d.toLocaleDateString('fr-FR', { day: '2-digit', month: '2-digit', year: 'numeric' });
  }

  fmtSize(bytes: number | null | undefined): string {
    if (bytes === null || bytes === undefined) { return '—'; }
    if (bytes < 1024) { return bytes + ' o'; }
    if (bytes < 1024 * 1024) { return (bytes / 1024).toFixed(1) + ' Ko'; }
    return (bytes / (1024 * 1024)).toFixed(1) + ' Mo';
  }

  back(): void {
    const d = this.doc();
    if (d?.projectId && d?.folderId) { this.router.navigate(['/projects', d.projectId, 'folders', d.folderId]); }
    else if (d?.projectId) { this.router.navigate(['/projects', d.projectId]); }
    else { this.router.navigate(['/projects']); }
  }

  async remove(d: Document): Promise<void> {
    if (!await this.asker.ask({ title: `Supprimer ${d.reference} ?`, yes: 'Oui, supprimer', danger: true,
      text: `« ${d.title} » et toutes ses révisions quittent le dossier${this.revisions().length ? ` (${this.revisions().length} fichier${this.revisions().length > 1 ? 's' : ''})` : ''}${d.status === 'APPROVED' ? ', avec son visa' : ''}. Aucun écran ne permet de les remettre.` })) return;
    this.removing.set(true);
    this.documentService.remove(d.id).subscribe({
      next: () => { this.msgs.add({ severity: 'success', summary: 'Document supprimé', detail: d.reference }); this.back(); },
      error: err => { this.removing.set(false); this.msgs.add({ severity: 'error', summary: 'Suppression impossible', detail: serverMessage(err, 'Réessayez dans un instant.') }); },
    });
  }

  download(r: Revision): void {
    if (!this.docId) { return; }
    this.documentService.downloadRevision(this.docId, r.id).subscribe({
      next: blob => {
        const url = URL.createObjectURL(blob);
        const a = document.createElement('a');
        a.href = url;
        a.download = r.fileName || r.revLabel || 'revision';
        a.click();
        URL.revokeObjectURL(url);
      },
      error: () => this.msgs.add({ severity: 'error', summary: 'Erreur', detail: 'Téléchargement impossible' })
    });
  }

  // PHASE-B-DOC-VIEW — Ouvrir (preview pdf/image in new tab) with French toasts.
  open(r: Revision): void {
    if (!this.docId) { return; }
    this.documentService.openRevision(this.docId, r.id, r.fileName ?? r.revLabel).subscribe(o => {
      if (o.kind === 'error') this.msgs.add({ severity: 'error', summary: 'Ouverture impossible', detail: o.message });
      else if (o.kind === 'downloaded' && o.reason === 'popup-blocked')
        this.msgs.add({ severity: 'info', summary: 'Fenêtre bloquée', detail: 'Le fichier a été téléchargé à la place.' });
    });
  }
  canPreview(r: Revision): boolean { return isPreviewable(r.mimeType); }

  openRev(): void { this.revLabel = ''; this.revNote = ''; this.revFile.set(null); this.showRevDialog = true; }

  sendRev(): void {
    const file = this.revFile();
    if (!file || !this.docId || this.uploading()) { return; }
    this.uploading.set(true);
    this.uploadProgress.set(0);
    const form = new FormData();
    form.append('file', file, file.name);
    if (this.revLabel.trim()) { form.append('revision', this.revLabel.trim()); }
    if (this.revNote.trim()) { form.append('changeNote', this.revNote.trim()); }

    this.documentService.uploadRevision(this.docId, form).subscribe({
      next: ev => {
        if (ev.type === 'progress') { this.uploadProgress.set(ev.percent); }
        else if (ev.type === 'done') {
          this.uploadProgress.set(100);
          this.msgs.add({ severity: 'success', summary: 'Révision ajoutée', detail: ev.result.revLabel });
          this.uploading.set(false);
          this.showRevDialog = false;
          this.load();
        }
      },
      error: err => {
        this.uploading.set(false);
        this.msgs.add({ severity: 'error', summary: 'Erreur', detail: err.error?.message ?? 'Révision impossible' });
      }
    });
  }

  // ── link / unlink ticket (document → ticket) ────────────────────────
  openLink(): void {
    const d = this.doc();
    this.selectedTicketId = d?.ticketId ?? null;
    this.showLinkDialog = true;
    this.loadTicketOptions();
  }

  /** Candidate tickets for this document's project (link dialog). */
  loadTicketOptions(): void {
    const d = this.doc();
    this.ticketsError.set(false);
    if (d?.projectId) {
      this.ticketsLoading.set(true);
      this.ticketService.list({ projectId: d.projectId }).subscribe({
        next: list => { this.ticketOptions.set(list ?? []); this.ticketsLoading.set(false); },
        error: () => { this.ticketOptions.set([]); this.ticketsError.set(true); this.ticketsLoading.set(false); }
      });
    } else {
      this.ticketOptions.set([]);
    }
  }

  ticketLabel(t: Ticket): string {
    return `${TICKET_STATUS_LABELS[t.status] ?? t.status} — ${t.title}`;
  }

  saveLink(): void {
    if (!this.docId) { return; }
    this.linking.set(true);
    // selectedTicketId === null → unlink (backend treats null ticketId as clear).
    this.documentService.linkTicket(this.docId, this.selectedTicketId).subscribe({
      next: () => {
        this.linking.set(false);
        this.showLinkDialog = false;
        this.msgs.add({
          severity: 'success',
          summary: this.selectedTicketId ? 'Ticket lié' : 'Ticket délié'
        });
        this.load(); // refresh ticketId on the document
      },
      error: err => {
        this.linking.set(false);
        this.msgs.add({ severity: 'error', summary: 'Erreur',
          detail: err.error?.message ?? 'Liaison impossible' });
      }
    });
  }

  unlinkTicket(): void {
    if (!this.docId) { return; }
    this.linking.set(true);
    this.documentService.linkTicket(this.docId, null).subscribe({
      next: () => {
        this.linking.set(false);
        this.msgs.add({ severity: 'success', summary: 'Ticket délié' });
        this.load();
      },
      error: err => {
        this.linking.set(false);
        this.msgs.add({ severity: 'error', summary: 'Erreur',
          detail: err.error?.message ?? 'Déliaison impossible' });
      }
    });
  }

  ticketStatusLabel(s: string): string { return TICKET_STATUS_LABELS[s] ?? s; }
  ticketStatusSeverity(s: string): 'success'|'info'|'warn'|'danger'|'secondary'|'contrast' {
    return TICKET_STATUS_SEVERITY[s] ?? 'secondary';
  }

  openTicket(): void {
    const d = this.doc();
    if (d?.ticketId) { this.router.navigate(['/tickets', d.ticketId]); }
  }
}
