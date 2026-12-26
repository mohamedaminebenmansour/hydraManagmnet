import { ModuleManifest } from '@app/core/modules/menu';
import { HOME_MANIFEST } from './features/home/home.manifest';
import { PROCESS_MANIFEST } from './features/process/process.manifest';
import { CASH_MANIFEST } from './features/cash/cash.manifest';
import { CHECK_MANIFEST } from './features/check/check.manifest';
import { DOSSIER_MANIFEST } from './features/dossier/dossier.manifest';
import { CONTROLE_MANIFEST } from './features/controle/controle.manifest';
import { PROJECTS_MANIFEST } from './features/projects/projects.manifest';
import { FIELD_MANIFEST } from './features/field/field.manifest';
import { COSTS_MANIFEST } from './features/costs/costs.manifest';
import { STOCK_MANIFEST } from './features/stock/stock.manifest';
import { SUBCONTRACT_MANIFEST } from './features/subcontract/subcontract.manifest';
import { LETTER_MANIFEST } from './features/letter/letter.manifest';
import { MARKET_MANIFEST } from './features/market/market.manifest';
import { TICKETS_MANIFEST } from './features/tickets/tickets.manifest';
import { USERS_MANIFEST } from './features/users/users.manifest';
import { ROLES_MANIFEST } from './features/roles/roles.manifest';
import { START_MANIFEST } from './features/start/start.manifest';
import { TRIAL_MANIFEST } from './features/trial/trial.manifest';
import { ENTREPRISE_MANIFEST } from './features/entreprise/entreprise.manifest';
import { PERIODS_MANIFEST } from './features/periods/periods.manifest';
import { AUDIT_MANIFEST } from './features/audit/audit.manifest';
import { EVENTS_MANIFEST } from './features/events/events.manifest';

/**
 * F6 (SH-01): the modules of HYDRA. Add a module = add its manifest here; remove it = remove the line.
 * The shell builds the menu from this list and the user's permissions (MOD-04: later, per company).
 */
export const MODULES: ModuleManifest[] = [
  HOME_MANIFEST,
  PROCESS_MANIFEST,
  CASH_MANIFEST,
  CHECK_MANIFEST,
  DOSSIER_MANIFEST,
  CONTROLE_MANIFEST,
  PROJECTS_MANIFEST,
  FIELD_MANIFEST,
  COSTS_MANIFEST,
  STOCK_MANIFEST,
  SUBCONTRACT_MANIFEST,
  MARKET_MANIFEST,
  LETTER_MANIFEST,
  TICKETS_MANIFEST,
  USERS_MANIFEST,
  ROLES_MANIFEST,
  START_MANIFEST, TRIAL_MANIFEST,
  ENTREPRISE_MANIFEST,
  PERIODS_MANIFEST,
  AUDIT_MANIFEST,
  EVENTS_MANIFEST,
];
