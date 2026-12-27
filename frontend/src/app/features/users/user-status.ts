/**
 * User status visual identity (U4) — maps the 5 status codes from the backend
 * (UserService.userStatus) to a French label, a colour, and an icon.
 *
 * Priority order (from the backend):
 *   INACTIVE > PENDING > OWNER > NO_PROJECT > ACTIVE
 */
export interface UserStatusVisual {
  label: string;
  color: string;
  soft: string;
  icon: string;
}

const STATUS_VISUAL: Record<string, UserStatusVisual> = {
  ACTIVE:           { label: 'Actif',              color: 'var(--hy-ok)', soft: 'var(--hy-ok-soft)', icon: 'pi-check-circle' },
  PENDING:          { label: 'En attente 1re co.', color: 'var(--hy-wait)', soft: 'var(--hy-wait-soft)', icon: 'pi-clock' },
  NO_PROJECT:       { label: 'Sans chantier',      color: 'var(--hy-ink-2)', soft: 'var(--hy-ground)', icon: 'pi-exclamation-circle' },
  INACTIVE:         { label: 'Inactif',            color: 'var(--hy-bad)', soft: 'var(--hy-bad-soft)', icon: 'pi-ban' },
  OWNER:            { label: 'Gérant',             color: 'var(--hy-wait)', soft: 'var(--hy-wait-soft)', icon: 'pi-crown' },
};

export function userStatusVisual(status: string | null | undefined): UserStatusVisual {
  if (!status) return { label: '—', color: 'var(--hy-ink-2)', soft: 'var(--hy-ground)', icon: 'pi-user' };
  return STATUS_VISUAL[status] ?? { label: status, color: 'var(--hy-ink-2)', soft: 'var(--hy-ground)', icon: 'pi-user' };
}
