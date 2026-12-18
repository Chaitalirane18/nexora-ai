"use client";

import { flexRender, getCoreRowModel, useReactTable, type ColumnDef } from "@tanstack/react-table";
import { ChevronLeft, ChevronRight, Search } from "lucide-react";
import { useRef, useState } from "react";
import { useApiQuery } from "@/lib/hooks";
import { qs } from "@/lib/api";
import type { Page } from "@/lib/types";
import { Button, Card, EmptyState, ErrorState, Input, Skeleton } from "./ui";

type Props<T> = {
  path: string;
  columns: ColumnDef<T>[];
  /** Extra query-string filters; changing them returns to the first page. */
  filters?: Record<string, string | number | boolean | null | undefined>;
  searchPlaceholder?: string;
  initialSearch?: string;
  toolbar?: React.ReactNode;
  empty: { title: string; description?: string };
};

export function DataTable<T>({ path, columns, filters = {}, searchPlaceholder, initialSearch = "", toolbar, empty }: Props<T>) {
  const [input, setInput] = useState(initialSearch);
  const [q, setQ] = useState(initialSearch);
  const filterKey = JSON.stringify(filters);
  const [pageState, setPageState] = useState({ page: 0, filterKey });
  const page = pageState.filterKey === filterKey ? pageState.page : 0;
  const setPage = (p: number) => setPageState({ page: p, filterKey });
  const timer = useRef<ReturnType<typeof setTimeout>>(undefined);

  const query = useApiQuery<Page<T>>(path + qs({ ...filters, q, page, size: 15 }));
  const table = useReactTable({ data: query.data?.items ?? [], columns, getCoreRowModel: getCoreRowModel(), manualPagination: true });

  return (
    <Card>
      {(searchPlaceholder || toolbar) && (
        <div className="flex flex-wrap items-center gap-2 border-b p-3">
          {searchPlaceholder && (
            <div className="relative w-full max-w-xs">
              <Search className="pointer-events-none absolute left-3 top-2.5 size-4 text-muted-foreground" />
              <Input
                className="pl-9" value={input} placeholder={searchPlaceholder} aria-label={searchPlaceholder}
                onChange={(e) => {
                  const value = e.target.value;
                  setInput(value);
                  clearTimeout(timer.current);
                  timer.current = setTimeout(() => { setQ(value); setPage(0); }, 300);
                }}
              />
            </div>
          )}
          {toolbar}
        </div>
      )}
      {query.isError ? (
        <ErrorState error={query.error} retry={() => query.refetch()} />
      ) : query.isPending ? (
        <div className="space-y-3 p-4">{Array.from({ length: 6 }, (_, i) => <Skeleton key={i} className="h-8" />)}</div>
      ) : query.data.items.length === 0 ? (
        <EmptyState {...empty} />
      ) : (
        <>
          <div className="overflow-x-auto">
            <table className="w-full text-sm">
              <thead>
                {table.getHeaderGroups().map((group) => (
                  <tr key={group.id} className="border-b">
                    {group.headers.map((h) => (
                      <th key={h.id} className="whitespace-nowrap px-4 py-2.5 text-left text-xs font-medium uppercase tracking-wide text-muted-foreground">
                        {flexRender(h.column.columnDef.header, h.getContext())}
                      </th>
                    ))}
                  </tr>
                ))}
              </thead>
              <tbody>
                {table.getRowModel().rows.map((row) => (
                  <tr key={row.id} className="border-b last:border-0 hover:bg-muted/50">
                    {row.getVisibleCells().map((cell) => (
                      <td key={cell.id} className="px-4 py-2.5">{flexRender(cell.column.columnDef.cell, cell.getContext())}</td>
                    ))}
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
          <div className="flex items-center justify-between border-t px-4 py-2 text-sm text-muted-foreground">
            <span>{query.data.totalItems.toLocaleString()} {query.data.totalItems === 1 ? "record" : "records"}</span>
            <div className="flex items-center gap-2">
              <Button variant="outline" size="sm" aria-label="Previous page" disabled={page === 0} onClick={() => setPage(page - 1)}><ChevronLeft /></Button>
              <span>Page {page + 1} of {Math.max(1, query.data.totalPages)}</span>
              <Button variant="outline" size="sm" aria-label="Next page" disabled={page + 1 >= query.data.totalPages} onClick={() => setPage(page + 1)}><ChevronRight /></Button>
            </div>
          </div>
        </>
      )}
    </Card>
  );
}
