// Starts the requests the app waits for at start while the page still parses (production index only):
// the stored language file, and online also the brand, the discovery document and the signing keys.
// Only in Chromium-based browsers (navigator.userAgentData): WebKit does not hand a preload to the app's own
// request and would download every file twice.
(function () {
  if (!('userAgentData' in navigator)) {
    return;
  }
  var lang = 'uk';
  try {
    if (localStorage.getItem('lang') === 'en') {
      lang = 'en';
    }
  } catch (e) {
    // storage may be unavailable in private mode; the app then starts in Ukrainian too
  }
  var urls = ['i18n/' + lang + '.json'];
  if (navigator.onLine !== false) {
    urls.push('brand/brand.json', '.well-known/openid-configuration', 'oauth2/jwks');
  }
  urls.forEach(function (href) {
    var link = document.createElement('link');
    link.rel = 'preload';
    link.as = 'fetch';
    link.crossOrigin = 'anonymous';
    link.href = href;
    document.head.appendChild(link);
  });
})();
