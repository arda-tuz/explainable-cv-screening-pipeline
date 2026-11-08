/** Presentation formatting of server values (16.0 P2, 16.15 rule 5). No derived business quantity is computed here. */
export const UI_LOCALE = 'en-GB';

const dateTime = new Intl.DateTimeFormat(UI_LOCALE, { dateStyle: 'medium', timeStyle: 'short' });
const relative = new Intl.RelativeTimeFormat(UI_LOCALE, { numeric: 'auto' });
const percent = new Intl.NumberFormat(UI_LOCALE, { style: 'percent', maximumFractionDigits: 0 });
const usd = new Intl.NumberFormat(UI_LOCALE, {
  style: 'currency',
  currency: 'USD',
  currencyDisplay: 'narrowSymbol',
  minimumFractionDigits: 2,
  maximumFractionDigits: 4,
});

/** 86.5 -> "86.5" (always one decimal); null -> "-". */
export function formatScore(value: number | null | undefined): string {
  return value === null || value === undefined ? '-' : formatNumber(value, 1);
}

/** Fixed fraction digits, grouping on. */
export function formatNumber(value: number, digits = 0): string {
  return new Intl.NumberFormat(UI_LOCALE, {
    minimumFractionDigits: digits,
    maximumFractionDigits: digits,
  }).format(value);
}

/** Fraction 0..1 -> "80 %". */
export function formatPercent(fraction: number): string {
  return percent.format(fraction).replace('%', ' %');
}

/** OCR confidence 0-100 -> "91 %" (no decimals); null -> "-". */
export function formatConfidence(value: number | null | undefined): string {
  return value === null || value === undefined ? '-' : `${formatNumber(value, 0)} %`;
}

/** 0.0049 -> "$0.0049"; 42 -> "$42.00". */
export function formatUsd(value: number): string {
  return usd.format(value);
}

/** 850 -> "850 ms"; 6200 -> "6.2 s"; 65000 -> "1 min 5 s". */
export function formatDuration(ms: number): string {
  if (ms < 1000) return `${formatNumber(ms, 0)} ms`;
  if (ms < 60_000) return `${formatNumber(ms / 1000, 1)} s`;
  const totalSeconds = Math.round(ms / 1000);
  const minutes = Math.floor(totalSeconds / 60);
  const seconds = totalSeconds % 60;
  return seconds === 0 ? `${minutes} min` : `${minutes} min ${seconds} s`;
}

const BYTE_UNITS = ['B', 'KB', 'MB', 'GB'] as const;

/** 1024-based: 225280 -> "220 KB"; 1258291 -> "1.2 MB". */
export function formatBytes(bytes: number): string {
  let value = bytes;
  let unit = 0;
  while (value >= 1024 && unit < BYTE_UNITS.length - 1) {
    value /= 1024;
    unit += 1;
  }
  const digits = unit === 0 || value >= 10 ? 0 : 1;
  return `${formatNumber(value, digits)} ${BYTE_UNITS[unit]}`;
}

/** ISO-8601 instant -> "20 Nov 2026, 14:05". */
export function formatDateTime(iso: string): string {
  return dateTime.format(new Date(iso));
}

const RELATIVE_STEPS: [Intl.RelativeTimeFormatUnit, number][] = [
  ['second', 60],
  ['minute', 60],
  ['hour', 24],
  ['day', 30],
  ['month', 12],
  ['year', Number.POSITIVE_INFINITY],
];

/** ISO-8601 instant -> "5 minutes ago". */
export function formatRelative(iso: string, now: number = Date.now()): string {
  let value = (new Date(iso).getTime() - now) / 1000;
  for (const [unit, size] of RELATIVE_STEPS) {
    if (Math.abs(value) < size) return relative.format(Math.round(value), unit);
    value /= size;
  }
  return formatDateTime(iso);
}
