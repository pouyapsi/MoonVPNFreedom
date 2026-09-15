/**
 * Internal link check.
 *
 * The build is file-based with `trailingSlash: 'never'`, so a page lives at
 * `dist/features.html` while every link points at `/features`. `serve-dist.mjs`
 * applies the same resolution rules production nginx uses, and the checker runs
 * against that. External links and mailto: are skipped — this verifies our own
 * routing, not the reachability of third parties.
 */
import { LinkChecker } from 'linkinator';
import { createDistServer, listen } from './serve-dist.mjs';

const server = createDistServer();
const { port } = await listen(server, 0);

const checker = new LinkChecker();
const broken = [];

checker.on('link', (link) => {
  if (link.state === 'BROKEN') broken.push(link);
});

const result = await checker.check({
  path: `http://127.0.0.1:${port}/`,
  recurse: true,
  linksToSkip: [/^https?:\/\/(?!127\.0\.0\.1)/, /^mailto:/],
});

server.close();

console.log(`links: scanned ${result.links.length}`);

if (!result.passed) {
  for (const link of broken) {
    console.error(`BROKEN ${link.status ?? '???'} ${link.url}  (from ${link.parent})`);
  }
  console.error(`links: ${broken.length} broken`);
  process.exit(1);
}

console.log('links: all internal links resolve');
