import { DestroyRef, Injectable, inject, signal } from '@angular/core';
import enUS from './en-US.json';
import ptBR from './pt-BR.json';

export type LocaleCode = 'en-US' | 'pt-BR';

export interface LocaleOption {
  readonly code: LocaleCode;
  readonly label: string;
}

export const DEFAULT_LOCALE: LocaleCode = 'en-US';

export const SUPPORTED_LOCALES: readonly LocaleOption[] = [
  { code: 'en-US', label: 'English (US)' },
  { code: 'pt-BR', label: 'Português (BR)' },
];

type NestedKeyOf<T> = {
  [K in keyof T & string]: T[K] extends Record<string, unknown>
    ? `${K}.${NestedKeyOf<T[K]>}`
    : K;
}[keyof T & string];

export type TranslationKey = NestedKeyOf<typeof enUS>;
export type TranslationParams = Record<string, string | number>;

const STORAGE_KEY = 'karaogui:locale';

function flattenMessages(
  source: Record<string, unknown>,
  prefix = '',
  target = new Map<string, string>(),
): Map<string, string> {
  for (const [key, value] of Object.entries(source)) {
    const fullKey = prefix ? `${prefix}.${key}` : key;
    if (typeof value === 'string') {
      target.set(fullKey, value);
    } else if (value && typeof value === 'object') {
      flattenMessages(value as Record<string, unknown>, fullKey, target);
    }
  }
  return target;
}

const DICTIONARIES: Record<LocaleCode, Map<string, string>> = {
  'en-US': flattenMessages(enUS),
  'pt-BR': flattenMessages(ptBR),
};

export function isSupportedLocale(value: unknown): value is LocaleCode {
  return typeof value === 'string' && SUPPORTED_LOCALES.some((l) => l.code === value);
}

export function matchBrowserLocale(languages: readonly string[] | undefined): LocaleCode {
  if (!languages?.length) return DEFAULT_LOCALE;
  for (const raw of languages) {
    const normalized = raw.trim().toLowerCase();
    const exact = SUPPORTED_LOCALES.find((l) => l.code.toLowerCase() === normalized);
    if (exact) return exact.code;
  }
  for (const raw of languages) {
    const prefix = raw.trim().toLowerCase().split('-')[0];
    const byPrefix = SUPPORTED_LOCALES.find((l) => l.code.toLowerCase().split('-')[0] === prefix);
    if (byPrefix) return byPrefix.code;
  }
  return DEFAULT_LOCALE;
}

function readStoredLocale(): LocaleCode | null {
  try {
    const stored = typeof window !== 'undefined' ? window.localStorage.getItem(STORAGE_KEY) : null;
    return isSupportedLocale(stored) ? stored : null;
  } catch {
    return null;
  }
}

function writeStoredLocale(locale: LocaleCode): void {
  try {
    if (typeof window !== 'undefined') {
      window.localStorage.setItem(STORAGE_KEY, locale);
    }
  } catch {
    // Ignore storage errors in restricted contexts
  }
}

function resolveInitialLocale(): LocaleCode {
  const stored = readStoredLocale();
  if (stored) return stored;
  if (typeof navigator !== 'undefined') {
    const browserLanguages = navigator.languages?.length
      ? navigator.languages
      : navigator.language
        ? [navigator.language]
        : [];
    return matchBrowserLocale(browserLanguages);
  }
  return DEFAULT_LOCALE;
}

function interpolate(template: string, params?: TranslationParams): string {
  if (!params) return template;
  return template.replace(/\{\{\s*(\w+)\s*\}\}/g, (match, name: string) => {
    const value = params[name];
    return value !== undefined ? String(value) : match;
  });
}

@Injectable({ providedIn: 'root' })
export class I18nService {
  readonly supportedLocales = SUPPORTED_LOCALES;
  private readonly _locale = signal<LocaleCode>(resolveInitialLocale());
  readonly locale = this._locale.asReadonly();

  constructor() {
    this.syncDocumentLang(this._locale());

    if (typeof window !== 'undefined') {
      const onStorage = (event: StorageEvent) => {
        if (event.key === STORAGE_KEY && isSupportedLocale(event.newValue)) {
          this._locale.set(event.newValue);
          this.syncDocumentLang(event.newValue);
        }
      };
      window.addEventListener('storage', onStorage);
      const destroyRef = inject(DestroyRef, { optional: true });
      destroyRef?.onDestroy(() => window.removeEventListener('storage', onStorage));
    }
  }

  setLocale(locale: LocaleCode): void {
    if (!isSupportedLocale(locale)) return;
    this._locale.set(locale);
    writeStoredLocale(locale);
    this.syncDocumentLang(locale);
  }

  t(key: TranslationKey | (string & {}), params?: TranslationParams): string {
    const active = DICTIONARIES[this._locale()];
    const fallback = DICTIONARIES[DEFAULT_LOCALE];
    const raw = active.get(key) ?? fallback.get(key) ?? key;
    return interpolate(raw, params);
  }

  private syncDocumentLang(locale: LocaleCode): void {
    if (typeof document !== 'undefined' && document.documentElement) {
      document.documentElement.lang = locale;
    }
  }
}
