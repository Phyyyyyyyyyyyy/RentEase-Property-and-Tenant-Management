/**
 * Per-page <title>, meta description and link-preview tags. index.html holds the
 * defaults (what crawlers that don't run JavaScript see); each page overrides them here.
 */
export const DEFAULT_DESCRIPTION = 'RentEase connects property owners, tenants and property managers: list units, apply for rentals, manage leases, and bill and pay rent in one place.';

function setMeta(selector, attr, name, content) {
  let tag = document.head.querySelector(selector);
  if (!tag) {
    tag = document.createElement('meta');
    tag.setAttribute(attr, name);
    document.head.appendChild(tag);
  }
  tag.setAttribute('content', content);
}

export function setPageMeta(title, description = DEFAULT_DESCRIPTION) {
  const fullTitle = `${title} · RentEase`;
  document.title = fullTitle;
  setMeta('meta[name="description"]', 'name', 'description', description);
  setMeta('meta[property="og:title"]', 'property', 'og:title', fullTitle);
  setMeta('meta[property="og:description"]', 'property', 'og:description', description);
  const canonical = document.head.querySelector('link[rel="canonical"]');
  if (canonical) canonical.href = `${window.location.origin}${window.location.pathname}`;
}
