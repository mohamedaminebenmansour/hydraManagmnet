import { inject } from '@angular/core';
import { CanActivateFn, Router } from '@angular/router';
import { MessageService } from 'primeng/api';
import { AuthService } from './auth.service';

/** Back to the home page, and it is said: a page that only disappears looks like a broken link. */
const noAccess = () => {
  inject(MessageService, { optional: true })?.add({ severity: 'warn', summary: 'Page non accessible', detail: "Votre compte n'a pas ce droit. Le gérant peut l'ajouter dans Réglages, Utilisateurs.", life: 7000 });
  return inject(Router).createUrlTree(['/']);
};

/** A guard that says which right it asks for (AC-01: the menu and the page must ask for the same one). */
export type PermGuard = CanActivateFn & { perm: string; or?: string };

/** `or`: a second right that also opens the page, for less (T148: a paper, on the page of the field entries). The menu follows the first one. */
export const permGuard = (perm: string, or?: string): PermGuard => Object.assign(() => {
  const auth = inject(AuthService);
  return auth.can(perm) || (!!or && auth.can(or)) ? true : noAccess();
}, { perm, or });

/** Owner-only access (process builder, sensitive admin areas). */
export const ownerGuard: CanActivateFn = () => {
  const auth = inject(AuthService);
  return auth.me()?.isOwner ? true : noAccess();
};
