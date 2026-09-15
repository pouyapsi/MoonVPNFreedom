/**
 * Android build metadata for the download page.
 *
 * `downloadUrl` is intentionally `null`. The only artifacts that exist in the
 * repository today are debug builds, which must not be published as a public
 * download, and no release APK URL has been provided. The download page renders
 * a clearly labelled, disabled placeholder while `downloadUrl` is `null`.
 *
 * To publish a build: set `downloadUrl`, replace `versionName`/`versionCode`
 * with the values used for that build, and paste the real `sha256`/`sizeBytes`
 * produced by the release pipeline. Never hand-edit a checksum.
 */
export interface AndroidRelease {
  /** Public download URL, or null while no release build is published. */
  downloadUrl: string | null;
  versionName: string | null;
  versionCode: number | null;
  sizeBytes: number | null;
  /** Lowercase hex SHA-256 of the published APK. */
  sha256: string | null;
  /** ISO date (YYYY-MM-DD) the build was published. */
  publishedOn: string | null;
  releaseNotes: { fa: string; en: string }[];
}

/**
 * Verified from app/build.gradle.kts (`minSdk = 23`, `targetSdk = 36`) and
 * `aapt dump badging` on the current debug artifact.
 */
export const ANDROID_REQUIREMENTS = {
  minSdk: 23,
  minAndroidVersion: '6.0',
  targetSdk: 36,
  targetAndroidVersion: '16',
  abi: 'universal',
} as const;

export const CURRENT_RELEASE: AndroidRelease = {
  downloadUrl: null,
  versionName: null,
  versionCode: null,
  sizeBytes: null,
  sha256: null,
  publishedOn: null,
  releaseNotes: [],
};

export const hasPublishedBuild = (release: AndroidRelease): boolean =>
  typeof release.downloadUrl === 'string' && release.downloadUrl.length > 0;

/** Formats a byte count for display; returns null when the size is unknown. */
export function formatBytes(bytes: number | null, locale: 'fa' | 'en'): string | null {
  if (bytes === null || !Number.isFinite(bytes) || bytes <= 0) return null;
  const megabytes = bytes / (1024 * 1024);
  const value = megabytes.toLocaleString(locale === 'fa' ? 'fa-IR' : 'en-US', {
    minimumFractionDigits: 1,
    maximumFractionDigits: 1,
  });
  return locale === 'fa' ? `${value} مگابایت` : `${value} MB`;
}
