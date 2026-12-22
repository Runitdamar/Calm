(function () {
  // Runs again on every navigation, so only set up once per page
  if (window.__calm) { window.__calm(); return; }

  var host = location.hostname;
  var isYouTube = /(^|\.)youtube\.com$/.test(host);
  var isInstagram = /(^|\.)instagram\.com$/.test(host);
  if (!isYouTube && !isInstagram) return;

  var youTubeCss = [
    // Shorts
    'ytm-reel-shelf-renderer',
    'ytm-shorts-lockup-view-model',
    'ytm-rich-section-renderer:has(ytm-shorts-lockup-view-model)',
    'ytm-pivot-bar-item-renderer:has(.pivot-shorts)',
    'a[href^="/shorts"]',
    'ytm-video-with-context-renderer:has(a[href^="/shorts"])',
    // Ads
    'ytm-promoted-sparkles-web-renderer',
    'ytm-promoted-video-renderer',
    'ytm-companion-ad-renderer',
    'ytm-ad-slot-renderer',
    'ytm-rich-item-renderer:has(ytm-ad-slot-renderer)',
    '.video-ads',
    '.ytp-ad-overlay-container'
  ];

  var instagramCss = [
    'a[href="/reels/"]'
  ];

  var exploreCss = [
    'main a[href^="/p/"]',
    'main a[href^="/reel/"]'
  ];

  function addStyle() {
    if (!document.documentElement) return;
    var style = document.getElementById('calm-style');
    if (!style) {
      style = document.createElement('style');
      style.id = 'calm-style';
      document.documentElement.appendChild(style);
    }
    var list = isYouTube ? youTubeCss : instagramCss;
    // Explore keeps its search box but loses the endless grid
    if (isInstagram && location.pathname.indexOf('/explore') === 0 &&
        location.pathname.indexOf('/explore/search') !== 0) {
      list = list.concat(exploreCss);
    }
    // One rule per selector, so an unsupported one cannot break the rest
    var css = list.map(function (s) { return s + '{display:none !important}'; }).join('\n');
    if (style.textContent !== css) style.textContent = css;
  }

  function redirect() {
    var path = location.pathname;
    var match;
    if (isYouTube && (match = path.match(/^\/shorts\/([\w-]+)/))) {
      // A shared Short opens as a normal video, with no swipe feed
      location.replace('/watch?v=' + match[1]);
    } else if (isInstagram && (match = path.match(/^\/reels\/([\w-]+)/)) && match[1] !== 'audio') {
      location.replace('/reel/' + match[1] + '/');
    } else if (isInstagram && /^\/reels\/?$/.test(path)) {
      location.replace('/');
    }
  }

  function hideSponsored() {
    if (!isInstagram) return;
    document.querySelectorAll('article').forEach(function (post) {
      var labels = post.querySelectorAll('span');
      for (var i = 0; i < labels.length; i++) {
        var text = labels[i].textContent;
        if (text === 'Sponsored' || text === 'Ad') {
          post.style.setProperty('display', 'none', 'important');
          return;
        }
      }
    });
  }

  function skipVideoAd() {
    if (!isYouTube) return;
    var skip = document.querySelector('.ytp-ad-skip-button, .ytp-skip-ad-button, .ytp-ad-skip-button-modern');
    if (skip) skip.click();
  }

  function run() {
    redirect();
    addStyle();
    hideSponsored();
    skipVideoAd();
  }

  window.__calm = run;
  run();
  setInterval(run, 700);
})();
