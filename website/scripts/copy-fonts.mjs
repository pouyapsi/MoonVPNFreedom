// Copies the two Vazirmatn weights the site actually uses out of node_modules
// into public/fonts so the build self-hosts them (no third-party font CDN, which
// keeps the CSP tight and avoids an extra connection on mobile).
import { copyFile, mkdir, access } from 'node:fs/promises';
import { dirname, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';

const here = dirname(fileURLToPath(import.meta.url));
const root = resolve(here, '..');

const FONTS = [
  {
    from: 'node_modules/vazirmatn/fonts/webfonts/Vazirmatn-Regular.woff2',
    to: 'public/fonts/Vazirmatn-Regular.woff2',
  },
  {
    from: 'node_modules/vazirmatn/fonts/webfonts/Vazirmatn-Bold.woff2',
    to: 'public/fonts/Vazirmatn-Bold.woff2',
  },
];

await mkdir(resolve(root, 'public/fonts'), { recursive: true });

for (const font of FONTS) {
  const source = resolve(root, font.from);
  try {
    await access(source);
  } catch {
    console.error(
      `Missing font source: ${font.from}\n` +
        'Run "npm install" first; the site self-hosts its fonts and will not fall back to a CDN.',
    );
    process.exit(1);
  }
  await copyFile(source, resolve(root, font.to));
  console.log(`fonts: ${font.to}`);
}
