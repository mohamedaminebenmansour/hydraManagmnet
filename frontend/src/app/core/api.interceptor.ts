import { HttpErrorResponse, HttpInterceptorFn, HttpResponse } from '@angular/common/http';
import { inject } from '@angular/core';
import { Router } from '@angular/router';
import { MessageService } from 'primeng/api';
import { catchError, map, throwError } from 'rxjs';
import { AskService } from '@app/shared/ui/ask.service';
import { changedByOther, withEdition } from './edition';

/** T127: without network the browser answers « Failed to fetch », in English. Every page shows the message of the answer, so it is written here once. */
export const NO_NETWORK = 'Pas de connexion internet. Vérifiez le réseau, puis réessayez.';
const said = (err: unknown) => err instanceof HttpErrorResponse && err.status === 0
  ? new HttpErrorResponse({ error: { code: 'NO_NETWORK', message: NO_NETWORK }, headers: err.headers, status: 0, statusText: err.statusText, url: err.url ?? undefined }) : err;

export const apiInterceptor: HttpInterceptorFn = (req, next) => {
  const router = inject(Router);
  const msgs = inject(MessageService);
  const asker = inject(AskService);
  return next(req).pipe(
    map(e => e instanceof HttpResponse ? withEdition(e) : e),
    catchError(err => {
      if (err.status === 401) router.navigate(['/login']);
      // U3: 403 PASSWORD_CHANGE_REQUIRED → redirect to /premiere-connexion
      if (err.status === 403 && err?.error?.code === 'PASSWORD_CHANGE_REQUIRED') {
        router.navigate(['/premiere-connexion']);
      }
      if (err.status === 403 && err?.error?.code === 'SECOND_STEP_REQUIRED') router.navigate(['/deux-etapes']);
      // T79: someone else changed the record. What was typed stays on the screen until the person asks for the present version.
      if (changedByOther(err)) {
        void asker.ask({ title: 'Quelqu\'un a changé ces données avant vous', yes: 'Voir la version actuelle', no: 'Garder ma saisie à l\'écran',
          text: err.error.message + ' « Voir la version actuelle » recharge la page : notez d\'abord ce que vous avez tapé.' }).then(yes => { if (yes) location.reload(); });
      }
      // Unexpected server error (INTERNAL_ERROR): show its reference so the user can send it to support.
      const reference = typeof err?.error === 'object' && err.error ? err.error.reference : null;
      if (typeof reference === 'string' && reference) {
        msgs.add({
          severity: 'error', summary: 'Erreur technique', life: 10000,
          detail: `Référence : ${reference} — communiquez-la au support.`,
        });
      }
      return throwError(() => said(err));
    })
  );
};
