/**
 * Client-side validation mirroring the backend's own rules.
 *
 * These checks exist to give an immediate, translated message before a request is
 * sent — the backend still validates everything, so this is convenience, not
 * enforcement. Rules are transcribed in `src/data/site.ts` (ACCOUNT_RULES) from
 * backend/moonvpn_backend/main.py.
 */
import { ACCOUNT_RULES } from '../data/site';

/** Keys inside `dictionary.account.validation`. */
export type ValidationKey =
  | 'emailRequired'
  | 'emailInvalid'
  | 'usernameRequired'
  | 'usernameInvalid'
  | 'identifierRequired'
  | 'passwordRequired'
  | 'passwordTooShort'
  | 'passwordTooLong'
  | 'codeRequired'
  | 'codeInvalid';

const USERNAME_RE = new RegExp(ACCOUNT_RULES.usernamePattern);

/**
 * Deliberately loose: the backend is the authority on deliverability, so this
 * only rejects shapes that clearly are not an address.
 */
const EMAIL_RE = /^[^\s@]+@[^\s@.]+(\.[^\s@.]+)+$/;

export function validateEmail(value: string): ValidationKey | null {
  const trimmed = value.trim();
  if (trimmed === '') return 'emailRequired';
  if (trimmed.length < 5 || trimmed.length > 254 || !EMAIL_RE.test(trimmed)) {
    return 'emailInvalid';
  }
  return null;
}

export function validateUsername(value: string): ValidationKey | null {
  const trimmed = value.trim().toLowerCase();
  if (trimmed === '') return 'usernameRequired';
  if (
    trimmed.length < ACCOUNT_RULES.usernameMinLength ||
    trimmed.length > ACCOUNT_RULES.usernameMaxLength ||
    !USERNAME_RE.test(trimmed)
  ) {
    return 'usernameInvalid';
  }
  return null;
}

export function validateIdentifier(value: string): ValidationKey | null {
  return value.trim() === '' ? 'identifierRequired' : null;
}

export function validatePassword(value: string): ValidationKey | null {
  if (value === '') return 'passwordRequired';
  if (value.length < ACCOUNT_RULES.passwordMinLength) return 'passwordTooShort';
  if (value.length > ACCOUNT_RULES.passwordMaxLength) return 'passwordTooLong';
  return null;
}

/**
 * Rewrites Persian (۰-۹) and Arabic-Indic (٠-٩) digits as ASCII.
 *
 * A Persian keyboard produces Persian digits, and the backend compares the code
 * as an ASCII string — so a visitor who types the code exactly as it appears in
 * the email would otherwise be rejected. Applied to the code and the card's last
 * four digits, never to a password.
 */
export function normalizeDigits(value: string): string {
  return value.replace(/[۰-۹٠-٩]/g, (digit) => {
    const code = digit.codePointAt(0) ?? 0;
    const base = code >= 0x06f0 ? 0x06f0 : 0x0660;
    return String(code - base);
  });
}

/** Six ASCII digits, after digit normalisation. */
export function validateCode(value: string): ValidationKey | null {
  const trimmed = normalizeDigits(value).trim();
  if (trimmed === '') return 'codeRequired';
  if (!/^\d{6}$/.test(trimmed)) return 'codeInvalid';
  return null;
}
