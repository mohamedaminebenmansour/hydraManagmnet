/** Minimal user payload for pickers (assignee select, etc.). */
export interface UserOptionDto {
  id: string;
  fullName: string;
  email: string;
}

/** Shape returned by GET /api/users (parallel roleCodes/roleLabels arrays). */
export interface UserDto {
  /** T79: the state that was read; sent back with a save. */
  edition?: string | null;
  id: string;
  email: string;
  fullName: string;
  isOwner: boolean;
  isActive: boolean;
  mustChangePassword?: boolean;
  phone?: string | null;
  jobTitle?: string | null;
  lastLoginAt?: string | null;
  passwordChangedAt?: string | null;
  status?: string;
  projectCount?: number;
  projectNames?: string[];
  roleCodes: string[];
  roleLabels: string[];
  temporaryPassword?: string | null;
  invitationSent?: boolean | null;
}

/** T37 A11: company money a person still holds (GET /api/users/{id}/held). */
/** T336: what waits for a person who leaves. people: who may take it (the gérant only reads them), takes: how many of these things. */
export interface WorkLeft { tickets: number; steps: number; gives: boolean; people: { id: string; name: string; role: string | null; takes: number }[] }

export interface HeldItem {
  kind: 'BOX' | 'GAP' | 'TICKET' | 'ADVANCE';
  potId: string | null;
  partyId: string | null;
  text: string;
}

/** POST /api/users */
export interface UserCreate {
  fullName: string;
  email: string;
  password: string;
  roleCodes: string[];
  overrideReason?: string;
  sendInvitation?: boolean;
  phone?: string | null;
  jobTitle?: string | null;
}

/** PUT /api/users/{id} */
export interface UserUpdate {
  fullName: string;
  password?: string;
}

/** PUT /api/users/{id}/roles */
export interface RoleAssign {
  roleCodes: string[];
  overrideReason?: string;
}

/** GET /api/users/{id}/activity?limit=20 */
export interface UserActivity {
  at: string;
  action: string;
  subjectType: string | null;
  subjectLabel: string | null;
}

/** GET /api/users/summary */
export interface UserSummary {
  active: number;
  pendingFirstLogin: number;
  dormant30: number;
  inactive: number;
  signedExceptions: number;
}
