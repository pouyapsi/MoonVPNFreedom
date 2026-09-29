import type { Locale } from '../../i18n/locales';

export interface GuideSection {
  heading: string;
  body: string;
  items?: string[];
}

export interface GuideFaq {
  question: string;
  answer: string;
}

export interface GuideContent {
  slug: string;
  title: string;
  description: string;
  heading: string;
  lead: string;
  category: 'panel' | 'service';
  sections: GuideSection[];
  faq: GuideFaq[];
}

export interface GuideUi {
  title: string;
  description: string;
  heading: string;
  lead: string;
  panelsHeading: string;
  panelsLead: string;
  servicesHeading: string;
  servicesLead: string;
  readGuide: string;
  breadcrumbHome: string;
  breadcrumbGuides: string;
  relatedHeading: string;
  ctaTitle: string;
  ctaBody: string;
  ctaDownload: string;
  ctaContact: string;
  faqHeading: string;
  updatedLabel: string;
}

export interface GuideBundle {
  ui: GuideUi;
  guides: GuideContent[];
}

export type GuideBundles = Record<Locale, GuideBundle>;
