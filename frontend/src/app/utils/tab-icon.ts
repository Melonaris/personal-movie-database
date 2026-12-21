import { FILM_SLATE_PATH } from './film-slate';

/**
 * The tab icon in the app's hue: the logo (white, at 75%) on a rounded square (corners 27%) of the `--hue` colour that
 * `/_sso/theme.css` defines, grey without one. `favicon.ico` stays as the grey fallback: a static file can't follow the
 * hue.
 */
export function tabIconUrl(hue: string): string {
  const valid = /^\d{1,3}(\.\d+)?$/.test(hue) && Number(hue) <= 360;
  const fill = valid ? `oklch(54% 0.13 ${hue})` : 'oklch(54% 0 0)';
  const svg =
    '<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 256 256">' +
    `<rect width="256" height="256" rx="69.12" fill="${fill}"/>` +
    `<path fill="white" transform="translate(32 32) scale(0.75)" d="${FILM_SLATE_PATH}"/></svg>`;
  return `data:image/svg+xml,${encodeURIComponent(svg)}`;
}

/** Puts the icon in place of the page's `rel="icon"` links, once the page's stylesheets have loaded or failed. */
export function followHueInTabIcon(doc: Document = document): void {
  const view = doc.defaultView;
  if (!view) {
    return;
  }
  const apply = () => {
    const link = doc.createElement('link');
    link.rel = 'icon';
    link.type = 'image/svg+xml';
    link.href = tabIconUrl(view.getComputedStyle(doc.documentElement).getPropertyValue('--hue').trim());
    doc.querySelectorAll('link[rel~="icon"]').forEach((old) => old.remove());
    doc.head.appendChild(link);
  };
  if (doc.readyState === 'complete') {
    apply();
  } else {
    // `load` comes after every stylesheet has loaded or failed
    view.addEventListener('load', apply, { once: true });
  }
}
