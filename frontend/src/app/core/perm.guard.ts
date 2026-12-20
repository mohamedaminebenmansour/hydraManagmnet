import { inject } from '@angular/core';
import { CanActivateFn, Router } from '@angular/router';
import { AuthService } from './auth.service';

/** A guard that says which right it asks for (AC-01: the menu and the page must ask for the same one). */
export type PermGuard = CanActivateFn & { perm: string };

export const permGuard = (perm: string): PermGuard => Object.assign(() => {
  const auth = inject(AuthService);
  const router = inject(Router);
  return auth.can(perm) ? true : router.createUrlTree(['/']);
}, { perm });

/** Owner-only access (process builder, sensitive admin areas). */
export const ownerGuard: CanActivateFn = () => {
  const auth = inject(AuthService);
  const router = inject(Router);
  return auth.me()?.isOwner ? true : router.createUrlTree(['/']);
};
