import { InjectionToken } from '@angular/core';
import type { PlaceCode, TabGroup } from './places';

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
  /** T68: shown only to who holds a cash box. A comfort, not a right: the server gives each person their own boxes only. */
  boxHolderOnly?: boolean;
  /** T411: the part of HYDRA this page belongs to, when its right does not say it. The route has the same `partGuard`. */
  part?: string;
  /** T18: where the page is in the menu of six places (`places.ts`). `label` above stays the old name, found by « Ctrl K ». */
  tab: TabInfo;
}

export interface TabInfo {
  place: PlaceCode;
  /** Name of the tab. */
  label: string;
  order: number;
  /** T58 (D197): the moment this page is for. A place whose pages say it shows the groups first, then the pages of the open group. */
  group?: TabGroup;
  /** Opened less than weekly: listed under « Plus » at the end of the tabs. */
  more?: boolean;
  /** The page does not make its place appear alone: if nothing else does, it goes to this place. */
  otherwise?: PlaceCode;
  /** Other addresses that belong to this page: a second tab inside it, or fiches with another address than their list. */
  also?: string[];
  /** The page has its own tabs: those of the place are not shown above them. */
  ownTabs?: boolean;
  /** T19 (D155): for who has this right, the menu opens the list on their work. The filter is in the address: visible, and cleared like any other. */
  opensOn?: { perm: string; params: Record<string, string> };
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
 * The menu in one column used before T18. The shell now uses `buildPlaces` (`places.ts`).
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
