import fs from 'node:fs/promises';
import { createServer } from 'vite';
import React from 'react';
import { renderToString } from 'react-dom/server';

// Render the same React pages as the browser. No analytics or network calls run.
const server = await createServer({ server: { middlewareMode: true }, appType: 'custom' });
try {
  const { default: App } = await server.ssrLoadModule('/src/App.tsx');
  const { publicPages, structuredData, SITE_URL } = await server.ssrLoadModule('/src/seo.ts');
  const shell = await fs.readFile('dist/index.html', 'utf8');
  const escape = text => text.replaceAll('&', '&amp;').replaceAll('"', '&quot;').replaceAll('<', '&lt;');
  for (const [page, info] of Object.entries(publicPages)) {
    // Effects remain browser-only. Expose motion's initial content before JS starts;
    // the client mounts the original animated components with their normal behavior.
    const markup = renderToString(React.createElement(App, { initialPath: info.path }))
      .replace(/style="([^"]*)"/g, (attribute, style) => {
        if (/(?:^|;)opacity:0(?:;|$)/.test(style)) {
          return `style="${style.replace(/(?:^|;)transform:[^;]*/g, '').replace(/opacity:0(?:;|$)/, 'opacity:1;')}"`;
        }
        return attribute.replace('translateY(115%) rotate(3deg)', 'none');
      });
    let html = shell.replace('<div id="root"></div>', `<div id="root">${markup}</div>`);
    html = html.replace(/<title>.*?<\/title>/s, `<title>${escape(info.title)}</title>`);
    html = html.replace(/(<meta name="description" content=")[^"]*("\s*\/?>)/, `$1${escape(info.description)}$2`);
    html = html.replace(/(<link rel="canonical" href=")[^"]*("\s*\/?>)/, `$1${SITE_URL + info.path}$2`);
    for (const [key, value] of Object.entries({ 'og:title': info.title, 'og:description': info.description, 'og:url': SITE_URL + info.path, 'twitter:title': info.title, 'twitter:description': info.description })) {
      html = html.replace(new RegExp(`(<meta (?:name|property)="${key}" content=")[^"]*("\\s*\\/?>)`), `$1${escape(value)}$2`);
    }
    html = html.replace('</head>', `<script id="site-structured-data" type="application/ld+json">${JSON.stringify(structuredData(page)).replaceAll('<', '\\u003c')}</script></head>`);
    const file = page === 'home' ? 'dist/index.html' : `dist/${page}.html`;
    await fs.mkdir(file.slice(0, file.lastIndexOf('/')), { recursive: true });
    await fs.writeFile(file, html);
    console.log(`Prerendered ${info.path}: ${markup.length} characters`);
  }
  // Preserve interactive account, pairing and shared-song routes without indexing them.
  const privateShell = shell.replace(/<meta name="robots"[^>]*>/, '<meta name="robots" content="noindex, follow" />')
    .replace(/<link rel="canonical"[^>]*>/, '').replace(/<title>.*?<\/title>/s, '<title>Cine Music</title>');
  await fs.writeFile('dist/private.html', privateShell);
} finally {
  await server.close();
}
