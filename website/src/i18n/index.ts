import { fa, type Dictionary } from './fa';
import { en } from './en';
import { DEFAULT_LOCALE, type Locale } from './locales';

const DICTIONARIES: Record<Locale, Dictionary> = { fa, en };

/** Returns the dictionary for a locale, falling back to the default locale. */
export function dictionary(locale: Locale): Dictionary {
  return DICTIONARIES[locale] ?? DICTIONARIES[DEFAULT_LOCALE];
}

export type { Dictionary };
export { DICTIONARIES };
