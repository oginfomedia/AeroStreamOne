import React, { useEffect, useMemo, useRef, useState } from 'react';
import { ChevronDown, Search, X } from 'lucide-react';

export interface SearchableOption<V extends string | number> {
  value: V;
  label: string;
  /** Extra text matched by the search but not shown (e.g. vendor code, SKU). */
  keywords?: string;
  disabled?: boolean;
}

interface Props<V extends string | number> {
  options: SearchableOption<V>[];
  value: V | '' | null | undefined;
  onChange: (value: V) => void;
  placeholder?: string;
  required?: boolean;
  disabled?: boolean;
  className?: string;
  /** Tailwind classes for the closed control (lets callers match surrounding inputs). */
  inputClassName?: string;
  emptyText?: string;
}

// Rank: exact > label starts with query > a word starts with query > contains.
// Every whitespace-separated token must match somewhere (label or keywords).
function rank(option: SearchableOption<string | number>, query: string): number | null {
  const label = option.label.toLowerCase();
  const hay = `${label} ${(option.keywords ?? '').toLowerCase()}`;
  const tokens = query.split(/\s+/).filter(Boolean);
  if (!tokens.every(t => hay.includes(t))) return null;
  if (label === query) return 0;
  if (label.startsWith(query)) return 1;
  if (hay.split(/[\s()\-—/,:]+/).some(w => w.startsWith(tokens[0]))) return 2;
  return 3 + hay.indexOf(tokens[0]) / 1000;
}

export function SearchableSelect<V extends string | number>({
  options, value, onChange, placeholder = 'Select...', required, disabled, className = '',
  inputClassName = 'w-full px-4 py-2.5 bg-slate-50 border border-slate-200 rounded-xl text-left',
  emptyText = 'No matches',
}: Props<V>) {
  const [open, setOpen] = useState(false);
  const [query, setQuery] = useState('');
  const [active, setActive] = useState(0);
  const rootRef = useRef<HTMLDivElement>(null);
  const inputRef = useRef<HTMLInputElement>(null);
  const listRef = useRef<HTMLUListElement>(null);

  const selected = options.find(o => o.value === value);

  const filtered = useMemo(() => {
    const q = query.trim().toLowerCase();
    if (!q) return options;
    return options
      .map(o => ({ o, r: rank(o as SearchableOption<string | number>, q) }))
      .filter((x): x is { o: SearchableOption<V>; r: number } => x.r !== null)
      .sort((a, b) => a.r - b.r || a.o.label.localeCompare(b.o.label))
      .map(x => x.o);
  }, [options, query]);

  useEffect(() => {
    if (!open) return;
    const onDown = (e: MouseEvent) => {
      if (rootRef.current && !rootRef.current.contains(e.target as Node)) setOpen(false);
    };
    document.addEventListener('mousedown', onDown);
    return () => document.removeEventListener('mousedown', onDown);
  }, [open]);

  // Highlight the first selectable match whenever the result list changes.
  useEffect(() => {
    setActive(Math.max(0, filtered.findIndex(o => !o.disabled)));
  }, [filtered]);

  useEffect(() => {
    if (!open || !listRef.current) return;
    const el = listRef.current.children[active] as HTMLElement | undefined;
    el?.scrollIntoView({ block: 'nearest' });
  }, [active, open]);

  const openMenu = () => {
    if (disabled) return;
    setQuery('');
    setOpen(true);
    setTimeout(() => inputRef.current?.focus(), 0);
  };

  const choose = (o: SearchableOption<V> | undefined) => {
    if (!o || o.disabled) return;
    onChange(o.value);
    setOpen(false);
    setQuery('');
  };

  const move = (dir: 1 | -1) => {
    if (filtered.length === 0) return;
    let i = active;
    for (let n = 0; n < filtered.length; n++) {
      i = (i + dir + filtered.length) % filtered.length;
      if (!filtered[i].disabled) break;
    }
    setActive(i);
  };

  const onKeyDown = (e: React.KeyboardEvent) => {
    if (e.key === 'ArrowDown') { e.preventDefault(); move(1); }
    else if (e.key === 'ArrowUp') { e.preventDefault(); move(-1); }
    else if (e.key === 'Enter') { e.preventDefault(); choose(filtered[active]); }
    else if (e.key === 'Escape') { e.preventDefault(); setOpen(false); }
    else if (e.key === 'Tab') { setOpen(false); }
  };

  return (
    <div ref={rootRef} className={`relative ${className}`}>
      {/* Invisible input keeps native `required` form validation working. */}
      {required && (
        <input
          tabIndex={-1}
          aria-hidden
          required
          value={selected ? String(selected.value) : ''}
          onChange={() => {}}
          onFocus={openMenu}
          className="absolute inset-x-0 bottom-0 h-px opacity-0 pointer-events-none"
        />
      )}

      {open ? (
        <div className={`${inputClassName} flex items-center gap-2 ring-2 ring-blue-500/20 border-blue-500`}>
          <Search size={14} className="text-slate-400 shrink-0" />
          <input
            ref={inputRef}
            value={query}
            onChange={e => setQuery(e.target.value)}
            onKeyDown={onKeyDown}
            placeholder={selected ? selected.label : 'Type to search...'}
            className="flex-1 min-w-0 bg-transparent outline-none text-sm"
          />
          {query && (
            <button type="button" onMouseDown={e => e.preventDefault()} onClick={() => setQuery('')}
              className="text-slate-400 hover:text-slate-600">
              <X size={14} />
            </button>
          )}
        </div>
      ) : (
        <button
          type="button"
          disabled={disabled}
          onClick={openMenu}
          onKeyDown={e => {
            if (e.key === 'ArrowDown' || e.key === 'Enter' || e.key === ' ') { e.preventDefault(); openMenu(); }
            else if (e.key.length === 1 && !e.ctrlKey && !e.metaKey) {
              // Start typing straight away on a focused, closed control.
              e.preventDefault();
              openMenu();
              setQuery(e.key);
            }
          }}
          className={`${inputClassName} flex items-center justify-between gap-2 focus:outline-none focus:ring-2 focus:ring-blue-500/20 focus:border-blue-500 transition-all disabled:opacity-60`}
        >
          <span className={`truncate ${selected ? 'text-slate-900' : 'text-slate-400'}`}>
            {selected ? selected.label : placeholder}
          </span>
          <ChevronDown size={16} className="text-slate-400 shrink-0" />
        </button>
      )}

      {open && (
        <ul
          ref={listRef}
          role="listbox"
          className="absolute z-50 mt-1 w-full max-h-64 overflow-y-auto bg-white border border-slate-200 rounded-xl shadow-xl py-1 text-sm"
        >
          {filtered.length === 0 && (
            <li className="px-3 py-2 text-slate-400">{emptyText}</li>
          )}
          {filtered.map((o, i) => (
            <li
              key={String(o.value)}
              role="option"
              aria-selected={o.value === value}
              aria-disabled={o.disabled}
              onMouseDown={e => e.preventDefault()}
              onMouseEnter={() => !o.disabled && setActive(i)}
              onClick={() => choose(o)}
              className={`px-3 py-2 truncate ${
                o.disabled ? 'text-slate-300 cursor-not-allowed'
                  : i === active ? 'bg-blue-50 text-blue-700 cursor-pointer'
                  : 'text-slate-700 cursor-pointer'
              } ${o.value === value ? 'font-bold' : ''}`}
            >
              {o.label}
            </li>
          ))}
        </ul>
      )}
    </div>
  );
}

export default SearchableSelect;
