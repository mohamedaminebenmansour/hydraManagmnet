import { HttpErrorResponse, HttpInterceptorFn, HttpRequest, HttpResponse } from '@angular/common/http';
import { Injector, inject } from '@angular/core';
import { Router } from '@angular/router';
import { MessageService } from 'primeng/api';
import { catchError, map, switchMap, throwError } from 'rxjs';
import { AskService } from '@app/shared/ui/ask.service';
import { AuthService } from './auth.service';
import { changedByOther, withEdition } from './edition';
import { answered, pressed } from './press';

/** T127: without network the browser answers « Failed to fetch », in English. Every page shows the message of the answer, so it is written here once. */
export const NO_NETWORK = 'Pas de connexion internet. Vérifiez le réseau, puis réessayez.';
export const SIGN_IN_ENDED = 'Votre connexion est terminée : ce n\'est pas enregistré. Réessayez, HYDRA vous demandera votre mot de passe.';
const said = (err: unknown) => err instanceof HttpErrorResponse && err.status === 0
  ? new HttpErrorResponse({ error: { code: 'NO_NETWORK', message: NO_NETWORK }, headers: err.headers, status: 0, statusText: err.statusText, url: err.url ?? undefined }) : err;

/** Refused before anything was done, so it can be sent again, with the cookie of the new sign-in. */
const again = <T>(req: HttpRequest<T>): HttpRequest<T> => {
  const token = document.cookie.match(/(?:^|; )XSRF-TOKEN=([^;]*)/)?.[1];
  return token && req.method !== 'GET' ? req.clone({ setHeaders: { 'X-XSRF-TOKEN': decodeURIComponent(token) } }) : req;
};

export const apiInterceptor: HttpInterceptorFn = (asked, next) => {
  const req = pressed(asked);
  const router = inject(Router);
  const msgs = inject(MessageService);
  const asker = inject(AskService);
  const services = inject(Injector);
  return next(req).pipe(
    map(e => { if (!(e instanceof HttpResponse)) return e; answered(req); return withEdition(e); }),
    catchError(err => {
      answered(req, err);
      // T201: the hour of the support came: no password brings it back.
      if (err.status === 401 && err?.error?.code === 'SUPPORT_ENDED') { location.assign('/support?fini=1'); return throwError(() => said(err)); }
      if (err.status === 401 && !req.url.startsWith('/api/auth/') && !req.url.startsWith('/api/support/')) {
        const auth = services.get(AuthService);
        if (auth.me()) return auth.signedBack().pipe(switchMap(ok => ok ? next(again(req)).pipe(map(e => e instanceof HttpResponse ? withEdition(e) : e)) : throwError(() => new HttpErrorResponse({ error: { code: 'SIGN_IN_ENDED', message: SIGN_IN_ENDED }, status: 401, url: err.url ?? undefined }))));
      }
      if (err.status === 401 && !req.url.startsWith('/api/support/')) router.navigate(['/login']);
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
