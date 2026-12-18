"use client";

import { today } from "@/lib/utils";
import { Input, Select } from "./ui";

export type DateRange = { from: string; to: string };

function daysAgo(days: number) {
  const d = new Date(`${today()}T12:00:00`);
  d.setDate(d.getDate() - days);
  return d.toISOString().slice(0, 10);
}

export function defaultRange(): DateRange {
  return { from: daysAgo(365), to: today() };
}

const presets = [
  { label: "Last 30 days", days: 30 },
  { label: "Last 90 days", days: 90 },
  { label: "Last 12 months", days: 365 },
  { label: "Last 18 months", days: 548 },
];

export function DateRangePicker({ value, onChange }: { value: DateRange; onChange: (value: DateRange) => void }) {
  const active = presets.find((p) => value.to === today() && value.from === daysAgo(p.days));
  return (
    <div className="flex flex-wrap items-center gap-2">
      <Select className="h-8 w-auto" aria-label="Date preset" value={active?.days ?? ""}
        onChange={(e) => e.target.value && onChange({ from: daysAgo(Number(e.target.value)), to: today() })}>
        {!active && <option value="">Custom range</option>}
        {presets.map((p) => <option key={p.days} value={p.days}>{p.label}</option>)}
      </Select>
      <Input className="h-8 w-auto" type="date" aria-label="From date" value={value.from} max={value.to}
        onChange={(e) => e.target.value && onChange({ ...value, from: e.target.value })} />
      <Input className="h-8 w-auto" type="date" aria-label="To date" value={value.to} min={value.from}
        onChange={(e) => e.target.value && onChange({ ...value, to: e.target.value })} />
    </div>
  );
}
