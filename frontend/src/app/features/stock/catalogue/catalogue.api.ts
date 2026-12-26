import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { StatusLook } from '@app/shared/list/grid.component';

/** T136: mirrors tn.hydra.stock.catalogue (docs/modules/stock/catalogue.md). */
export type TraitKind = 'NUMBER' | 'CHOICE' | 'TEXT';
export interface Choice { key: string | null; label: string; stopped: boolean }
export interface Trait {
  id: string | null; label: string; kind: TraitKind; before: string; after: string; choices: Choice[]; required: boolean; identity: boolean; mainSize: boolean; inName: boolean; stopped: boolean;
}
export interface Family { id: string; prefix: string; name: string; unit: string; named: boolean; order: number; stopped: boolean; version: number; traits: Trait[]; toCount?: boolean; tolerance?: number | null; fuel?: boolean }
export interface BrandReason { id: string; label: string; stopped: boolean }
export interface ItemFormData { families: Family[]; brandReasons: BrandReason[]; sizes: string[] }

export interface ItemRow { id: string; code: string | null; name: string; unit: string; familyId: string | null; familyName: string | null; size: string | null; toComplete: boolean; active: boolean; names: number }
export interface ItemPage { items: ItemRow[]; total: number; page: number; size: number }
export interface Said { traitId: string; label: string; value: string | null; shown: string | null; identity: boolean; missing: boolean }
export interface ItemSheet {
  id: string; code: string | null; name: string; unit: string; active: boolean; familyId: string | null; familyName: string | null; traits: Said[]; toComplete: boolean; brand: string | null;
  brandReasonId: string | null; brandReason: string | null; used: boolean; version: number; oldCodes: string[]; supplierNames: { supplier: string; name: string; unit: string; factor: string }[] | null;
}
export interface ItemDraft { familyId: string; traits: Record<string, string>; unit: string | null; brand: string | null; brandReasonId: string | null; version: number | null }
export interface OtherItem { id: string; code: string | null; name: string }
export interface ItemPreview { name: string; missing: string[]; same: OtherItem | null; near: OtherItem[] }
export interface Impact { items: number; renamed: number; examples: { before: string; after: string }[]; nowToComplete: number; clashCount: number; clashes: { first: string; second: string }[] }
export type FamilyDraft = Omit<Family, 'id' | 'version'> & { version: number | null };

export const UNITS = ['U', 'mL', 'm²', 'm³', 'kg', 'T', 'L', 'sac', 'rouleau', 'barre', 'palette', 'baril', 'pièce'];

const LOOKS: Record<string, StatusLook> = {
  ACTIVE: { label: 'Complet', icon: 'pi-check-circle', color: 'var(--hy-ok)', soft: 'var(--hy-ok-soft)' },
  TO_COMPLETE: { label: 'À compléter', icon: 'pi-exclamation-triangle', color: 'var(--hy-wait)', soft: 'var(--hy-wait-soft)' },
  NO_FAMILY: { label: 'Sans famille', icon: 'pi-clock', color: 'var(--hy-info)', soft: 'var(--hy-info-soft)' },
  STOPPED: { label: 'Retiré', icon: 'pi-history', color: 'var(--hy-ink-2)', soft: 'var(--hy-ground)' },
};
export const itemLook = (code: string): StatusLook => LOOKS[code] ?? LOOKS['STOPPED'];
export const itemState = (i: { active: boolean; familyId: string | null; toComplete: boolean }): string => !i.active ? 'STOPPED' : !i.familyId ? 'NO_FAMILY' : i.toComplete ? 'TO_COMPLETE' : 'ACTIVE';

type Params = Record<string, string | string[]>;

@Injectable({ providedIn: 'root' })
export class CatalogueApi {
  private readonly http = inject(HttpClient);

  list(params: Params): Observable<ItemPage> { return this.http.get<ItemPage>('/api/items', { params }); }
  export(params: Params): Observable<Blob> { return this.http.get('/api/items/export', { params, responseType: 'blob' }); }
  form(): Observable<ItemFormData> { return this.http.get<ItemFormData>('/api/items/form'); }
  one(id: string): Observable<ItemSheet> { return this.http.get<ItemSheet>(`/api/items/${id}`); }
  preview(id: string | null, draft: ItemDraft): Observable<ItemPreview> { return this.http.post<ItemPreview>('/api/items/preview', draft, { params: id ? { id } : {} }); }
  save(id: string | null, draft: ItemDraft): Observable<ItemSheet> { return id ? this.http.put<ItemSheet>(`/api/items/${id}`, draft) : this.http.post<ItemSheet>('/api/items', draft); }
  code(id: string, code: string): Observable<ItemSheet> { return this.http.put<ItemSheet>(`/api/items/${id}/code`, { code }); }
  active(id: string, active: boolean): Observable<ItemSheet> { return this.http.put<ItemSheet>(`/api/items/${id}/active`, { active }); }

  families(): Observable<Family[]> { return this.http.get<Family[]>('/api/item-settings/families'); }
  look(id: string, draft: FamilyDraft): Observable<Impact> { return this.http.post<Impact>(`/api/item-settings/families/${id}/look`, draft); }
  saveFamily(id: string | null, draft: FamilyDraft): Observable<Family[]> {
    return id ? this.http.put<Family[]>(`/api/item-settings/families/${id}`, draft) : this.http.post<Family[]>('/api/item-settings/families', draft);
  }
}
