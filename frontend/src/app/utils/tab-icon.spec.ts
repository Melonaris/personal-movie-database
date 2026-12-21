import { followHueInTabIcon, tabIconUrl } from './tab-icon';

const svg = (url: string) => decodeURIComponent(url.replace('data:image/svg+xml,', ''));

describe('tab icon', () => {
  afterEach(() => {
    document.documentElement.style.removeProperty('--hue');
    document.querySelectorAll('link[rel~="icon"]').forEach((l) => l.remove());
  });

  it('takes the hue, and is grey without a valid one', () => {
    expect(svg(tabIconUrl('10'))).toContain('oklch(54% 0.13 10)');
    for (const none of ['', 'red', '361', '-1']) {
      expect(svg(tabIconUrl(none))).toContain('oklch(54% 0 0)');
    }
  });

  it("replaces the page's icon links with one that follows --hue", () => {
    for (const href of ['favicon.ico', 'other.ico']) {
      const link = document.createElement('link');
      link.rel = 'icon';
      link.href = href;
      document.head.appendChild(link);
    }
    document.documentElement.style.setProperty('--hue', ' 200 ');

    followHueInTabIcon();

    const links = document.querySelectorAll<HTMLLinkElement>('link[rel~="icon"]');
    expect(links.length).toBe(1);
    expect(links[0].type).toBe('image/svg+xml');
    expect(svg(links[0].getAttribute('href')!)).toContain('oklch(54% 0.13 200)');
  });
});
