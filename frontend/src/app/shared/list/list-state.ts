import { DestroyRef, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ActivatedRoute, Router } from '@angular/router';
import { MessageService } from 'primeng/api';
import { Observable, Subscription } from 'rxjs';
import { triggerBrowserDownload } from '@app/core/services/document.service';
import { ListQuery, cleared, emptyQuery, fromParams, isFiltered, outsideParams, toApiParams, toParams } from './list-query';

export type ListParams = Record<string, string | string[]>;
export interface ListPage<T> { items: T[]; total: number }

export function saveFile(file: Blob, name: string): void {
  const url = URL.createObjectURL(file);
  triggerBrowserDownload(url, name);
  setTimeout(() => URL.revokeObjectURL(url), 10_000);
}

/**
 * T222: what every « Liste » page does around the filter bar and the grid: the address is the state, the server filters, pages, counts and writes the Excel.
 * `protected readonly list = listState(['state'], p => this.api.places(p), { read: p => this.api.excel(p), name: 'emplacements' });` in a field, after what it uses.
 */
export function listState<T>(keys: string[], read: (params: ListParams) => Observable<ListPage<T>>, excel: { read: (params: ListParams) => Observable<Blob>; name: string }) {
  const route = inject(ActivatedRoute), router = inject(Router), messages = inject(MessageService), gone = inject(DestroyRef);
  const query = signal<ListQuery>(emptyQuery()), items = signal<T[]>([]), total = signal(0), outside = signal<number | null>(null);
  const loading = signal(true), error = signal(false), exporting = signal(false);
  let request: Subscription | null = null;

  const load = (): void => {
    const q = query();
    request?.unsubscribe();
    loading.set(true);
    error.set(false);
    outside.set(null);
    request = new Subscription();
    request.add(read(toApiParams(q)).subscribe({
      next: p => {
        items.set(p.items);
        total.set(p.total);
        loading.set(false);
        const all = outsideParams(q, p.total);
        if (all) request?.add(read(all).subscribe({ next: r => outside.set(r.total), error: () => outside.set(null) }));
      },
      error: () => { items.set([]); total.set(0); loading.set(false); error.set(true); },
    }));
  };
  const go = (q: ListQuery): void => { void router.navigate([], { relativeTo: route, queryParams: toParams(q) }); };

  gone.onDestroy(() => request?.unsubscribe());
  route.queryParamMap.pipe(takeUntilDestroyed(gone)).subscribe(p => { query.set(fromParams(p, keys)); load(); });

  return {
    query: query.asReadonly(), items: items.asReadonly(), total: total.asReadonly(), outside: outside.asReadonly(), loading: loading.asReadonly(), error: error.asReadonly(),
    exporting: exporting.asReadonly(), filtered: computed(() => isFiltered(query())), load, go,
    toPage: (page: number) => go({ ...query(), page }),
    clear: () => go(cleared(query())),
    excel: (): void => {
      exporting.set(true);
      excel.read(toApiParams(query(), false)).pipe(takeUntilDestroyed(gone)).subscribe({
        next: file => {
          saveFile(file, `${excel.name}-${new Date().toISOString().slice(0, 10)}.xlsx`);
          exporting.set(false);
        },
        error: () => { exporting.set(false); messages.add({ severity: 'error', summary: 'Export impossible', detail: 'Réessayez dans un instant.' }); },
      });
    },
  };
}
