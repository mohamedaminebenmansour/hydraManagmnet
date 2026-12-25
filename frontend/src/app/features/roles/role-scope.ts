import { ChoiceOption } from '@app/shared/forms/choice.component';

/** Which chantiers a role opens (D271). The server chooses the rows; here only the words. */
export type RoleScope = 'ALL' | 'ASSIGNED';

export const SCOPE_WORDS: Record<RoleScope, string> = { ALL: 'Toute la société', ASSIGNED: 'Chantiers affectés' };

export const SCOPE_HELP: Record<RoleScope, string> = {
  ALL: 'Ces personnes voient tous les chantiers, aussi ceux de demain.',
  ASSIGNED: 'Ces personnes voient seulement les chantiers où elles sont dans l’équipe.',
};

/** The narrow one first: it is the safe choice. */
export const SCOPE_CHOICES: ChoiceOption[] = [
  { value: 'ASSIGNED', label: SCOPE_WORDS.ASSIGNED, icon: 'site' },
  { value: 'ALL', label: SCOPE_WORDS.ALL, icon: 'manage' },
];

export interface RoleRow { id: string; code: string; label: string; isSystem: boolean; permissions: string[]; userCount: number; scope: RoleScope }
