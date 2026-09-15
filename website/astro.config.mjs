// MoonGate website build configuration.
//
// The site is a static build. Every backend call is same-origin and is proxied
// by the isolated nginx virtual host to the private backend on 127.0.0.1:9080,
// so no API base URL is ever baked into the client bundle.
import { defineConfig } from 'astro/config';
import sitemap from '@astrojs/sitemap';

const site = process.env.PUBLIC_SITE_ORIGIN ?? 'https://moongate.digshop.org';

export default defineConfig({
  site,
  trailingSlash: 'never',
  build: {
    format: 'file',
    inlineStylesheets: 'auto',
  },
  i18n: {
    defaultLocale: 'fa',
    locales: ['fa', 'en'],
    routing: {
      prefixDefaultLocale: false,
      redirectToDefaultLocale: false,
    },
  },
  integrations: [
    sitemap({
      i18n: {
        defaultLocale: 'fa',
        locales: { fa: 'fa-IR', en: 'en' },
      },
      // /404 has no canonical address, and /admin is an unlinked operator page
      // marked noindex; neither belongs in a sitemap.
      filter: (page) => !page.includes('/404') && !page.includes('/admin'),
    }),
  ],
  vite: {
    build: {
      // Keep the client bundle small and predictable for auditing.
      assetsInlineLimit: 2048,
    },
  },
});
