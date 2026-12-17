import { InjectionToken } from '@angular/core';

/**
 * F6 (SH-01, MOD-01/05): each module declares its menu entries in `features/<module>/<module>.manifest.ts`.
 * The shell builds the left menu from these manifests and the user's permissions; it never lists pages itself.
 * The list of manifests is given once, in `app.modules.ts` (the only place that knows every module).
 */
export interface MenuEntry {
  label: string;
  icon: string;            // PrimeIcons class, e.g. 'pi-wallet' — always shown with the label (UX-RULES)
  path: string;
  /** Permission needed to see the entry ('' = every signed-in user). Same permission as the route guard. */
  perm: string;
  color: string;
  /** Menu position: lower first. Entries of one group are ordered inside the group. */
  order: number;
  /** Entries with the same group are shown together under one expandable title (e.g. « Achats »). */
  group?: { label: string; icon: string; color: string };
  badge?: 'count';
  /** Kept for the business-event log until its backend check is a permission. */
  ownerOnly?: boolean;
}

export interface ModuleManifest {
  /** Module code = folder name under features/ (MOD-01). */
  code: string;
  label: string;
  menu: MenuEntry[];
}

export const MODULE_MANIFESTS = new InjectionToken<ModuleManifest[]>('MODULE_MANIFESTS');

/** One line of the built menu: a page, or a group with its pages. */
export type MenuLine =
  | { kind: 'item'; entry: MenuEntry }
  | { kind: 'group'; label: string; icon: string; color: string; order: number; children: MenuEntry[] };

/**
 * Pure: manifests + « can the user see this entry » → the menu lines, in order.
 * A group appears only if at least one of its pages is visible.
 */
export function buildMenu(manifests: ModuleManifest[], visible: (e: MenuEntry) => boolean): MenuLine[] {
  const entries = manifests.flatMap(m => m.menu).filter(visible);
  const lines: MenuLine[] = [];
  const groups = new Map<string, Extract<MenuLine, { kind: 'group' }>>();
  for (const e of [...entries].sort((a, b) => a.order - b.order)) {
    if (!e.group) { lines.push({ kind: 'item', entry: e }); continue; }
    let g = groups.get(e.group.label);
    if (!g) {
      g = { kind: 'group', label: e.group.label, icon: e.group.icon, color: e.group.color, order: e.order, children: [] };
      groups.set(e.group.label, g);
      lines.push(g);
    }
    g.children.push(e);
  }
  return lines;
}
