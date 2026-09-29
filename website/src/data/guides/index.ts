import type { Locale } from '../../i18n/locales';
import { faPanelGuides } from './fa-panels';
import { faServiceGuides } from './fa-services';
import { enPanelGuides } from './en-panels';
import { enServiceGuides } from './en-services';
import type { GuideBundle, GuideContent, GuideUi } from './types';

const ui: Record<Locale, GuideUi> = {
  fa: {
    title: 'آموزش ساخت VPN شخصی، پنل و کانفیگ V2Ray از صفر',
    description:
      'آموزش ساده ساخت VPN شخصی و کانفیگ V2Ray برای اندروید و آیفون؛ از تهیه VPS و نصب پنل تا لینک اشتراک، تست، فروش مسئولانه و بکاپ.',
    heading: 'ساخت VPN شخصی و کانفیگ V2Ray؛ از کجا شروع کنیم؟',
    lead:
      'اگر تفاوت سرور، پنل، کانفیگ و لینک ساب را نمی‌دانید، ابتدا راهنمای شروع از صفر را بخوانید. سپس آموزش پنل موردنظر را انتخاب کنید؛ واژه‌های فنی در همان جایی که لازم‌اند توضیح داده شده‌اند.',
    panelsHeading: 'آموزش نصب هر پنل با زبان ساده',
    panelsLead: 'هر راهنما می‌گوید چه چیزهایی لازم دارید، برنامه چه کاری انجام می‌دهد و در پایان چگونه از سالم بودن لینک اتصال مطمئن شوید.',
    servicesHeading: 'VPN شخصی، کانفیگ V2Ray، دامنه، فروش و اتصال',
    servicesLead: 'راهنماهای ساده برای ساخت VPN اندروید و آیفون، شناخت هزینه واقعی سرور، ساخت اولین کانفیگ، فروش مسئولانه، دامنه، Relay و بکاپ.',
    readGuide: 'این آموزش را بخوانید',
    breadcrumbHome: 'خانه',
    breadcrumbGuides: 'راهنماها',
    relatedHeading: 'راهنماهای مرتبط',
    ctaTitle: 'آماده‌اید روی سرور خودتان شروع کنید؟',
    ctaBody:
      'MoonGate اطلاعات سرور را بررسی می‌کند، مراحل نصب را به‌ترتیب نشان می‌دهد و در پایان لینک واقعی اتصال را آزمایش می‌کند.',
    ctaDownload: 'دانلود برنامه',
    ctaContact: 'پرسش از پشتیبانی',
    faqHeading: 'پرسش‌های رایج',
    updatedLabel: 'بازبینی‌شده در ۵ مهر ۱۴۰۵',
  },
  en: {
    title: 'Build a VPN panel and personal configuration from scratch',
    description:
      'Beginner-friendly guides to building a VPN panel, configuration, and subscription URL on your own server, from renting a VPS to connecting a phone.',
    heading: 'Build a VPN panel and personal config: where do you start?',
    lead:
      'If server, panel, configuration, and subscription URL are new terms, read the start-from-zero guide first. Then choose the guide for your panel.',
    panelsHeading: 'Install each panel in plain language',
    panelsLead: 'Each guide explains what you need, what the app does, and how to verify the final connection link.',
    servicesHeading: 'Start from zero, domains, sales and connection quality',
    servicesLead: 'Simple guides for a first config, sales panels, domains, relay, backups, and slow connections.',
    readGuide: 'Read this guide',
    breadcrumbHome: 'Home',
    breadcrumbGuides: 'Guides',
    relatedHeading: 'Related guides',
    ctaTitle: 'Ready to start on your own server?',
    ctaBody:
      'MoonGate checks the server details, walks through installation, and verifies the final connection link.',
    ctaDownload: 'Download the app',
    ctaContact: 'Contact support',
    faqHeading: 'Common questions',
    updatedLabel: 'Reviewed September 27, 2026',
  },
};

const bundles: Record<Locale, GuideBundle> = {
  fa: { ui: ui.fa, guides: [...faPanelGuides, ...faServiceGuides] },
  en: { ui: ui.en, guides: [...enPanelGuides, ...enServiceGuides] },
};

export function guideBundle(locale: Locale): GuideBundle {
  return bundles[locale];
}

export function guideBySlug(locale: Locale, slug: string): GuideContent | undefined {
  return bundles[locale].guides.find((guide) => guide.slug === slug);
}

export const GUIDE_SLUGS = faPanelGuides
  .concat(faServiceGuides)
  .map((guide) => guide.slug);

export type { GuideBundle, GuideContent, GuideFaq, GuideSection, GuideUi } from './types';
