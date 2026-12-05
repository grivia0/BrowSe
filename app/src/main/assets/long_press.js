/*
 * Long-press on a link or an image opens BrowSe's action sheet.
 *
 * WebView exposes no long-press callback for page content: the gesture is consumed by the
 * engine for text selection, so the app cannot see which href or image was under the finger.
 * This script watches the touch stream instead and reports the target once the finger has been
 * held still for HOLD_MS.
 *
 * Images win over the link that wraps them: a long press on a thumbnail is a request about the
 * picture (save it, share it, open it alone), and the sheet still offers the link's actions
 * because the anchor is reported alongside. Only absolute http(s) URLs are forwarded — a
 * `data:` or `blob:` image has nothing that can be downloaded, shared or opened by URL.
 *
 * It is installed as a document-start script (all frames) and is idempotent, so it is safe to
 * evaluate more than once. `window.BrowseLink` is the injected Java bridge; without it (JS
 * disabled, or the interface failed to attach) the script does nothing.
 */
(function () {
  if (window.__browseLongPressInstalled || !window.BrowseLink) return;
  window.__browseLongPressInstalled = true;

  var HOLD_MS = 420;
  var MOVE_PX = 12;
  var timer = null;
  var link = null;
  var image = null;
  var startX = 0;
  var startY = 0;
  var swallowClick = false;

  function closestTag(node, tag) {
    var el = node && node.nodeType === 1 ? node : null;
    while (el && el !== document.documentElement) {
      if (el.tagName === tag) return el;
      el = el.parentElement;
    }
    return null;
  }

  // Shadow DOM: the event target is the shadow host, not the element inside it, so walk the
  // composed path first and only fall back to the light-DOM ancestors.
  function fromEvent(event, tag) {
    var path = event.composedPath ? event.composedPath() : null;
    if (path) {
      for (var i = 0; i < path.length; i++) {
        var node = path[i];
        if (node && node.tagName === tag) return node;
      }
    }
    return closestTag(event.target, tag);
  }

  function anchorOf(el) {
    return closestTag(el, 'A');
  }

  function reset() {
    if (timer !== null) {
      clearTimeout(timer);
      timer = null;
    }
    link = null;
    image = null;
  }

  function hold() {
    timer = null;
    var target = image;
    var anchor = link;
    image = null;
    link = null;
    if (!target && !anchor) return;
    swallowClick = true;
    try {
      if (target) {
        window.BrowseLink.longPressImage(target.src, target.href, target.alt);
      } else {
        window.BrowseLink.longPressLink(anchor.href, (anchor.textContent || '')
          .replace(/\s+/g, ' ').trim().slice(0, 200));
      }
    } catch (error) {
      swallowClick = false;
    }
  }

  document.addEventListener('touchstart', function (event) {
    reset();
    if (event.touches.length !== 1) return;
    startX = event.touches[0].clientX;
    startY = event.touches[0].clientY;

    var img = fromEvent(event, 'IMG');
    if (img) {
      var src = img.currentSrc || img.src || '';
      // Only fetchable images: data:, blob: and CSS backgrounds have no URL to act on.
      if (src.indexOf('http') === 0) {
        var wrapper = anchorOf(img);
        image = {
          src: src,
          href: wrapper && wrapper.href.indexOf('http') === 0 ? wrapper.href : '',
          alt: (img.alt || '').replace(/\s+/g, ' ').trim().slice(0, 200)
        };
        timer = setTimeout(hold, HOLD_MS);
        return;
      }
    }

    var anchor = fromEvent(event, 'A');
    // Only navigable links: an anchor with a fragment or a javascript: target has nothing the
    // sheet could open, copy or share.
    if (!anchor || anchor.href.indexOf('http') !== 0) return;
    link = anchor;
    timer = setTimeout(hold, HOLD_MS);
  }, { passive: true });

  // A scroll is not a long press.
  document.addEventListener('touchmove', function (event) {
    if ((!link && !image) || !event.touches.length) return;
    var dx = event.touches[0].clientX - startX;
    var dy = event.touches[0].clientY - startY;
    if (dx * dx + dy * dy > MOVE_PX * MOVE_PX) reset();
  }, { passive: true });

  // Releasing after a long press would otherwise also click the target, navigating underneath
  // the sheet that just opened.
  document.addEventListener('touchend', function (event) {
    reset();
    if (!swallowClick) return;
    swallowClick = false;
    event.preventDefault();
    event.stopPropagation();
  }, { passive: false });

  document.addEventListener('touchcancel', function () {
    reset();
    swallowClick = false;
  }, { passive: true });

  // The engine's own long-press menu (link or image selection) has no useful actions here.
  document.addEventListener('contextmenu', function (event) {
    if (fromEvent(event, 'IMG') || fromEvent(event, 'A')) event.preventDefault();
  }, { passive: false });
})();

