/**
 * Static server for `dist`, with the resolution rules production nginx uses.
 *
 * The build is file-based with `trailingSlash: 'never'`, so a page lives at
 * `dist/features.html` while every link points at `/features`. Production nginx
 * resolves that with `try_files $uri $uri.html`; a plain static server does not.
 *
 * Both the link checker and the Playwright suite run against this, so what is
 * tested resolves the way the deployed site does. Used as a module by
 * `check-links.mjs` (ephemeral port, in-process) and run directly by Playwright's
 * `webServer` (fixed port, stays in the foreground — `astro preview` daemonises
 * itself, which Playwright reports as "exited early").
 */
import { createServer } from 'node:http';
import { readFile, stat } from 'node:fs/promises';
import { extname, join, normalize, resolve, sep } from 'node:path';

const DIST = resolve(import.meta.dirname, '..', 'dist');

const MIME = {
  '.html': 'text/html; charset=utf-8',
  '.css': 'text/css; charset=utf-8',
  '.js': 'text/javascript; charset=utf-8',
  '.json': 'application/json; charset=utf-8',
  '.xml': 'application/xml; charset=utf-8',
  '.svg': 'image/svg+xml',
  '.woff2': 'font/woff2',
  '.txt': 'text/plain; charset=utf-8',
  '.png': 'image/png',
  '.ico': 'image/x-icon',
  '.webmanifest': 'application/manifest+json',
};

/** Resolves a request path the way `try_files $uri $uri.html $uri/index.html` does. */
export async function resolveFile(pathname) {
  const decoded = decodeURIComponent(pathname);
  const relative = normalize(decoded).replace(/^([/\\])+/, '');
  const base = resolve(DIST, relative);

  // Refuse anything that escaped dist via `..`.
  if (base !== DIST && !base.startsWith(DIST + sep)) return null;

  const candidates =
    relative === '' ? [join(DIST, 'index.html')] : [base, `${base}.html`, join(base, 'index.html')];

  for (const candidate of candidates) {
    try {
      const info = await stat(candidate);
      if (info.isFile()) return candidate;
    } catch {
      // Try the next candidate.
    }
  }
  return null;
}

export function createDistServer() {
  return createServer(async (request, response) => {
    const { pathname } = new URL(request.url, 'http://localhost');
    const file = await resolveFile(pathname);

    if (!file) {
      // 404.html so the not-found page itself can be exercised.
      const fallback = await resolveFile('/404');
      response.writeHead(404, { 'Content-Type': 'text/html; charset=utf-8' });
      response.end(fallback ? await readFile(fallback) : 'Not found');
      return;
    }

    response.writeHead(200, {
      'Content-Type': MIME[extname(file)] ?? 'application/octet-stream',
      'Cache-Control': 'no-store',
    });
    response.end(await readFile(file));
  });
}

/** Listens on `host:port` and resolves once the socket is accepting. */
export function listen(server, port, host = '127.0.0.1') {
  return new Promise((done) => server.listen(port, host, () => done(server.address())));
}

// Run directly (`node scripts/serve-dist.mjs [port]`): stay in the foreground.
if (process.argv[1] && resolve(process.argv[1]) === resolve(import.meta.filename)) {
  const port = Number(process.argv[2] ?? process.env.PORT ?? 4321);
  const server = createDistServer();
  const address = await listen(server, port);
  console.log(`serve-dist: http://127.0.0.1:${address.port}/ → ${DIST}`);
  for (const signal of ['SIGINT', 'SIGTERM']) {
    process.on(signal, () => server.close(() => process.exit(0)));
  }
}
