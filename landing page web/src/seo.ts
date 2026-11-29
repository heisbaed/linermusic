export const SITE_URL = 'https://cinemusic.web.app';
export const SOCIAL_IMAGE = `${SITE_URL}/og-image.png`;

export const publicPages = {
  home: {
    path: '/', title: 'Cine Music — Music App for Android & Android TV',
    description: 'Discover Cine Music for Android and Android TV. Explore playback, live lyrics and your music library, then download the official mobile or TV APK.',
  },
  experience: {
    path: '/experience', title: 'Explore Playback & Live Lyrics — Cine Music',
    description: 'Explore the Cine Music listening experience. Try the interactive player, discover live lyrics and see how playback, queues and your library work together.',
  },
  download: {
    path: '/download', title: 'Download Cine Music APK for Android & Android TV',
    description: 'Download the official Cine Music mobile and Android TV APKs. Check version details, Android compatibility, SHA-256 checksums and installation guidance.',
  },
} as const;

export function structuredData(page: keyof typeof publicPages) {
  const info = publicPages[page];
  const url = SITE_URL + info.path;
  const organization = { '@type': 'Organization', '@id': `${SITE_URL}/#organization`, name: "Osborne's Digital Solutions", url: `${SITE_URL}/`, logo: `${SITE_URL}/assets/cine-music-logo.png` };
  return {
    '@context': 'https://schema.org',
    '@graph': [
      organization,
      { '@type': 'WebSite', '@id': `${SITE_URL}/#website`, name: 'Cine Music', url: `${SITE_URL}/`, inLanguage: 'en', publisher: { '@id': organization['@id'] } },
      { '@type': 'WebPage', '@id': `${url}#webpage`, url, name: info.title, description: info.description, inLanguage: 'en', isPartOf: { '@id': `${SITE_URL}/#website` }, about: [{ '@id': `${SITE_URL}/#mobile-app` }, { '@id': `${SITE_URL}/#tv-app` }] },
      ...(['mobile', 'tv'] as const).map(platform => ({
        '@type': 'SoftwareApplication', '@id': `${SITE_URL}/#${platform}-app`,
        name: platform === 'tv' ? 'Cine Music TV' : 'Cine Music',
        operatingSystem: platform === 'tv' ? 'Android TV 8.0 or later' : 'Android 8.0 or later',
        applicationCategory: 'MultimediaApplication', url: `${SITE_URL}/download`,
        image: SOCIAL_IMAGE, publisher: { '@id': organization['@id'] },
      })),
    ],
  };
}

/** Keep metadata consistent after client navigation, including legacy hash links. */
export function updateSeo(page: string) {
  const info = publicPages[page as keyof typeof publicPages];
  const setMeta = (attribute: 'name' | 'property', key: string, content: string) => {
    let element = document.head.querySelector<HTMLMetaElement>(`meta[${attribute}="${key}"]`);
    if (!element) { element = document.createElement('meta'); element.setAttribute(attribute, key); document.head.append(element); }
    element.content = content;
  };
  setMeta('name', 'robots', info ? 'index, follow, max-image-preview:large' : 'noindex, follow');
  if (!info) {
    document.title = page === 'dashboard' ? 'Cine Music Analytics' : page === 'pair' ? 'Connect Cine Music TV' : 'Open a Song — Cine Music';
    document.querySelector('link[rel="canonical"]')?.remove();
    document.getElementById('site-structured-data')?.remove();
    return;
  }
  document.title = info.title;
  setMeta('name', 'description', info.description);
  setMeta('property', 'og:title', info.title);
  setMeta('property', 'og:description', info.description);
  setMeta('property', 'og:url', SITE_URL + info.path);
  setMeta('name', 'twitter:title', info.title);
  setMeta('name', 'twitter:description', info.description);
  let canonical = document.head.querySelector<HTMLLinkElement>('link[rel="canonical"]');
  if (!canonical) { canonical = document.createElement('link'); canonical.rel = 'canonical'; document.head.append(canonical); }
  canonical.href = SITE_URL + info.path;
  let schema = document.getElementById('site-structured-data');
  if (!schema) { schema = document.createElement('script'); schema.id = 'site-structured-data'; schema.setAttribute('type', 'application/ld+json'); document.head.append(schema); }
  schema.textContent = JSON.stringify(structuredData(page as keyof typeof publicPages));
}
