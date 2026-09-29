/**
 * Browser-side client for the MoonGate backend.
 *
 * Every call is same-origin and relative: nginx proxies `/v1/*` and `/health` to
 * the private backend on 127.0.0.1:9080, so no API origin is baked into the
 * bundle and there is no cross-origin preflight.
 *
 * The session token is held in module scope only — never in localStorage or a
 * cookie — so closing or reloading the tab ends the session. That is a deliberate
 * trade-off: a reload costs a re-login, but a stored bearer token would be
 * readable by any script that ever lands on the page.
 */

/** Machine-readable failure kinds; pages map these onto dictionary strings. */
export type ApiErrorKind =
  | 'invalidCredentials'
  | 'duplicate'
  | 'invalidInput'
  | 'rateLimited'
  | 'unavailable'
  | 'network'
  | 'sessionExpired'
  | 'emailUnverified'
  | 'notFound'
  | 'unexpected';

export class ApiError extends Error {
  readonly kind: ApiErrorKind;
  readonly status: number;

  constructor(kind: ApiErrorKind, status = 0) {
    super(kind);
    this.name = 'ApiError';
    this.kind = kind;
    this.status = status;
  }
}

export interface AuthResponse {
  token: string;
  user_id: string;
  email: string;
  username: string;
  plan: string;
  expires_at: number | null;
  permanent: boolean;
  message: string;
  role: string;
  plus_tenure_days: number;
  must_change_password: boolean;
}

/** Returned by register/resend: a code was mailed and no session exists yet. */
export interface VerificationPending {
  status: string;
  email: string;
  expires_in_minutes: number;
  message: string;
}

export interface PaymentMethod {
  id: string;
  kind: 'onchain' | 'manual' | 'gateway';
  network: string;
  address: string;
  instructions: string;
  needs_receipt: boolean;
}

export interface PlusOrder {
  id: string;
  method_id: string;
  kind: string;
  status: string;
  usd_price: number;
  amount_ton: number | null;
  amount_nano_ton: number | null;
  wallet: string | null;
  address: string;
  network: string;
  instructions: string;
  memo: string;
  needs_receipt: boolean;
  card_last4: string | null;
  reference: string | null;
  admin_note: string | null;
  created_at: string;
  expires_at: string;
}

export interface ReleaseInfo {
  version_name: string;
  version_code: number;
  file_name: string;
  size_bytes: number;
  sha256: string;
  release_notes_fa: string;
  release_notes_en: string;
  published_at: string;
  download_url: string;
}

export interface ScreenshotInfo {
  id: string;
  image_url: string;
  alt_fa: string;
  alt_en: string;
  sort_order: number;
  size_bytes: number;
  uploaded_at: string;
}

export interface AdminStats {
  users_total: number;
  users_verified: number;
  users_disabled: number;
  plus_active: number;
  orders_total: number;
  orders_pending: number;
  orders_awaiting_review: number;
  orders_paid: number;
  revenue_usd: number;
  servers_total: number;
  release_version: string | null;
}

export interface AdminUser {
  id: string;
  email: string;
  username: string;
  role: string;
  plan: string;
  verified: boolean;
  disabled: boolean;
  created_at: string;
  last_login_at: string | null;
  plus_expires_at: string | null;
  plus_tenure_days: number;
  orders: number;
  must_change_password: boolean;
}

export interface TemporaryPassword {
  user_id: string;
  email: string;
  username: string;
  temporary_password: string;
  expires_at: string;
}

export interface AdminOrder {
  id: string;
  product: string;
  email: string;
  username: string | null;
  user_id: string | null;
  method_id: string;
  status: string;
  usd_price: number;
  amount_ton: number | null;
  memo: string;
  card_last4: string | null;
  reference: string | null;
  admin_note: string | null;
  created_at: string;
  expires_at: string;
  reviewed_at: string | null;
  reviewed_by: string | null;
}

export interface AdminPaymentMethod {
  id: string;
  kind: string;
  enabled: boolean;
  address: string;
  network: string;
  instructions: string;
  requires_plus_days: number;
  sort_order: number;
  ready: boolean;
  updated_at: string;
}

export interface ServerRecord {
  id: string;
  display_name: string;
  host: string;
  panel_type: string;
  created_at: string;
  updated_at: string | null;
}

export interface HealthResponse {
  status: string;
  version: string;
  time: string;
}

export interface TelegramLinkStatus {
  linked: boolean;
  telegram_id: number | null;
  telegram_username: string;
  linked_at: string | null;
}

export interface TelegramLinkCode {
  code: string;
  expires_at: string;
}

let sessionToken: string | null = null;

export const setToken = (token: string | null): void => {
  sessionToken = token;
};

export const getToken = (): string | null => sessionToken;

/** Maps an HTTP status onto an error kind. Bodies are never surfaced verbatim. */
function kindFor(status: number): ApiErrorKind {
  if (status === 401) return 'invalidCredentials';
  if (status === 403) return 'sessionExpired';
  // The backend answers 412 only for "this address is not confirmed yet", which
  // the account page turns into the code step rather than a dead-end error.
  if (status === 412) return 'emailUnverified';
  if (status === 404) return 'notFound';
  if (status === 409) return 'duplicate';
  if (status === 400 || status === 422) return 'invalidInput';
  if (status === 429) return 'rateLimited';
  if (status >= 500) return 'unavailable';
  return 'unexpected';
}

interface RequestOptions {
  method?: 'GET' | 'POST' | 'DELETE';
  body?: unknown;
  auth?: boolean;
  /** Abort after this many milliseconds so a hung proxy cannot hang the page. */
  timeoutMs?: number;
}

async function request<T>(path: string, options: RequestOptions = {}): Promise<T> {
  const { method = 'GET', body, auth = false, timeoutMs = 15000 } = options;

  const headers: Record<string, string> = { Accept: 'application/json' };
  if (body !== undefined) headers['Content-Type'] = 'application/json';
  if (auth) {
    if (!sessionToken) throw new ApiError('sessionExpired', 401);
    headers.Authorization = `Bearer ${sessionToken}`;
  }

  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), timeoutMs);

  let response: Response;
  try {
    response = await fetch(path, {
      method,
      headers,
      body: body === undefined ? undefined : JSON.stringify(body),
      signal: controller.signal,
      credentials: 'omit',
      cache: 'no-store',
    });
  } catch {
    throw new ApiError('network');
  } finally {
    clearTimeout(timer);
  }

  if (!response.ok) {
    const kind = kindFor(response.status);
    if (kind === 'sessionExpired' || kind === 'invalidCredentials') sessionToken = null;
    throw new ApiError(kind, response.status);
  }

  if (response.status === 204) return undefined as T;

  try {
    return (await response.json()) as T;
  } catch {
    throw new ApiError('unexpected', response.status);
  }
}

export const register = (email: string, username: string, password: string) =>
  request<VerificationPending | AuthResponse>('/v1/auth/register', {
    method: 'POST',
    body: { email, username, password },
  });

export const verifyEmail = (email: string, code: string) =>
  request<AuthResponse>('/v1/auth/verify-email', {
    method: 'POST',
    body: { email, code },
  });

export const resendCode = (email: string) =>
  request<VerificationPending>('/v1/auth/resend-code', {
    method: 'POST',
    body: { email },
  });

export const login = (identifier: string, password: string) =>
  request<AuthResponse>('/v1/auth/login', {
    method: 'POST',
    body: { identifier, password },
  });

export const changePassword = (currentPassword: string, newPassword: string) =>
  request<AuthResponse>('/v1/account/change-password', {
    method: 'POST',
    body: { current_password: currentPassword, new_password: newPassword },
    auth: true,
  });

export const listServers = () => request<ServerRecord[]>('/v1/servers', { auth: true });

export const telegramLinkStatus = () =>
  request<TelegramLinkStatus>('/v1/account/telegram-link', { auth: true });

export const createTelegramLinkCode = () =>
  request<TelegramLinkCode>('/v1/account/telegram-link/code', { method: 'POST', auth: true });

export const unlinkTelegram = () =>
  request<void>('/v1/account/telegram-link', { method: 'DELETE', auth: true });

export const health = () => request<HealthResponse>('/health', { timeoutMs: 8000 });

export const listScreenshots = () =>
  request<ScreenshotInfo[]>('/v1/screenshots', { timeoutMs: 8000 });

/* ---------- Store ---------- */

/** Sends the token when signed in: the list depends on the account's eligibility. */
export const listPaymentMethods = () =>
  request<PaymentMethod[]>('/v1/store/payment-methods', { auth: getToken() !== null });

export const createPlusOrder = (methodId: string) =>
  request<PlusOrder>('/v1/store/plus-orders', {
    method: 'POST',
    body: { method_id: methodId },
    auth: true,
  });

export const myOrders = () => request<PlusOrder[]>('/v1/store/orders/mine', { auth: true });

export const submitReceipt = (orderId: string, cardLast4: string, reference: string) =>
  request<PlusOrder>(`/v1/store/orders/${encodeURIComponent(orderId)}/receipt`, {
    method: 'POST',
    body: { card_last4: cardLast4, reference },
    auth: true,
  });

export const verifyPlusOrder = (orderId: string) =>
  request<PlusOrder>(`/v1/store/plus-orders/${encodeURIComponent(orderId)}/verify`, {
    method: 'POST',
    auth: true,
    timeoutMs: 25000,
  });

/* ---------- Releases ---------- */

export const currentRelease = () => request<ReleaseInfo>('/v1/releases/current');

/* ---------- Admin ---------- */

export const adminStats = () => request<AdminStats>('/v1/admin/stats', { auth: true });

export const adminUsers = (search = '', limit = 25, offset = 0) =>
  request<AdminUser[]>(
    `/v1/admin/users?search=${encodeURIComponent(search)}&limit=${encodeURIComponent(limit)}&offset=${encodeURIComponent(offset)}`,
    { auth: true },
  );

export const adminUpdateUser = (
  userId: string,
  patch: {
    role?: string;
    disabled?: boolean;
    verified?: boolean;
    grant_plus_days?: number;
  },
) =>
  request<AdminUser>(`/v1/admin/users/${encodeURIComponent(userId)}`, {
    method: 'POST',
    body: patch,
    auth: true,
  });

export const adminDeleteUser = (userId: string) =>
  request<void>(`/v1/admin/users/${encodeURIComponent(userId)}`, {
    method: 'DELETE',
    auth: true,
  });

export const adminCreateTemporaryPassword = (userId: string) =>
  request<TemporaryPassword>(
    `/v1/admin/users/${encodeURIComponent(userId)}/temporary-password`,
    { method: 'POST', auth: true },
  );

export const adminOrders = (statusFilter = '') =>
  request<AdminOrder[]>(
    `/v1/admin/orders${statusFilter ? `?status_filter=${encodeURIComponent(statusFilter)}` : ''}`,
    { auth: true },
  );

export const adminReviewOrder = (orderId: string, approve: boolean, note: string, plusDays = 30) =>
  request<AdminOrder>(`/v1/admin/orders/${encodeURIComponent(orderId)}/review`, {
    method: 'POST',
    body: { approve, note, plus_days: plusDays },
    auth: true,
  });

export const adminPaymentMethods = () =>
  request<AdminPaymentMethod[]>('/v1/admin/payment-methods', { auth: true });

export const adminUpdatePaymentMethod = (
  methodId: string,
  patch: { enabled?: boolean; address?: string; network?: string; instructions?: string },
) =>
  request<AdminPaymentMethod>(`/v1/admin/payment-methods/${encodeURIComponent(methodId)}`, {
    method: 'POST',
    body: patch,
    auth: true,
  });

export const adminReleases = () => request<ReleaseInfo[]>('/v1/admin/releases', { auth: true });

export const adminScreenshots = () =>
  request<ScreenshotInfo[]>('/v1/admin/screenshots', { auth: true });

export const adminDeleteScreenshot = (screenshotId: string) =>
  request<void>(`/v1/admin/screenshots/${encodeURIComponent(screenshotId)}`, {
    method: 'DELETE',
    auth: true,
  });

export async function adminUploadScreenshot(
  form: FormData,
  timeoutMs = 120000,
): Promise<ScreenshotInfo> {
  const token = getToken();
  if (!token) throw new ApiError('sessionExpired', 401);

  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), timeoutMs);
  let response: Response;
  try {
    response = await fetch('/v1/admin/screenshots', {
      method: 'POST',
      headers: { Accept: 'application/json', Authorization: `Bearer ${token}` },
      body: form,
      signal: controller.signal,
      credentials: 'omit',
      cache: 'no-store',
    });
  } catch {
    throw new ApiError('network');
  } finally {
    clearTimeout(timer);
  }
  if (!response.ok) throw new ApiError(kindFor(response.status), response.status);
  try {
    return (await response.json()) as ScreenshotInfo;
  } catch {
    throw new ApiError('unexpected', response.status);
  }
}

/**
 * Uploads an APK. This is the one call that does not go through `request()`:
 * the body is multipart, no JSON `Content-Type` may be set, and the upload needs
 * a much longer window than a normal API call.
 */
export async function adminUploadRelease(
  form: FormData,
  timeoutMs = 600000,
): Promise<ReleaseInfo> {
  const token = getToken();
  if (!token) throw new ApiError('sessionExpired', 401);

  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), timeoutMs);

  let response: Response;
  try {
    response = await fetch('/v1/admin/releases', {
      method: 'POST',
      headers: { Accept: 'application/json', Authorization: `Bearer ${token}` },
      body: form,
      signal: controller.signal,
      credentials: 'omit',
      cache: 'no-store',
    });
  } catch {
    throw new ApiError('network');
  } finally {
    clearTimeout(timer);
  }

  if (!response.ok) throw new ApiError(kindFor(response.status), response.status);
  try {
    return (await response.json()) as ReleaseInfo;
  } catch {
    throw new ApiError('unexpected', response.status);
  }
}
