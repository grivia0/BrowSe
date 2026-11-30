/*
 * Long-press on a link opens BrowSe's link sheet.
 *
 * WebView exposes no long-press callback for a link: the gesture is consumed by the engine for
 * text selection, so the app cannot see which href was under the finger. This script watches the
 * touch stream instead and reports the anchor once the finger has been held still for HOLD_MS.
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
  var startX = 0;
  var startY = 0;
  var swallowClick = false;

  function anchorFrom(node) {
    var el = node && node.nodeType === 1 ? node : null;
    while (el && el !== document.documentElement) {
      if (el.tagName === 'A' && el.href) return el;
      el = el.parentElement;
    }
    return null;
  }

  // Shadow DOM: the event target is the shadow host, not the anchor inside it, so walk the
  // composed path first and only fall back to the light-DOM ancestors.
  function anchorFromEvent(event) {
    var path = event.composedPath ? event.composedPath() : null;
    if (path) {
      for (var i = 0; i < path.length; i++) {
        var node = path[i];
        if (node && node.tagName === 'A' && node.href) return node;
      }
    }
    return anchorFrom(event.target);
  }

  function reset() {
    if (timer !== null) {
      clearTimeout(timer);
      timer = null;
    }
    link = null;
  }

  document.addEventListener('touchstart', function (event) {
    reset();
    if (event.touches.length !== 1) return;
    var anchor = anchorFromEvent(event);
    if (!anchor) return;
    // Only navigable links: an anchor with a fragment or a javascript: target has nothing the
    // sheet could open, copy or share.
    if (anchor.href.indexOf('http') !== 0) return;
    link = anchor;
    startX = event.touches[0].clientX;
    startY = event.touches[0].clientY;
    timer = setTimeout(function () {
      timer = null;
      var target = link;
      if (!target) return;
      var href = target.href;
      var label = (target.textContent || '').replace(/\s+/g, ' ').trim().slice(0, 200);
      link = null;
      swallowClick = true;
      try {
        window.BrowseLink.longPressLink(href, label);
      } catch (error) {
        swallowClick = false;
      }
    }, HOLD_MS);
  }, { passive: true });

  // A scroll is not a long press.
  document.addEventListener('touchmove', function (event) {
    if (!link || !event.touches.length) return;
    var dx = event.touches[0].clientX - startX;
    var dy = event.touches[0].clientY - startY;
    if (dx * dx + dy * dy > MOVE_PX * MOVE_PX) reset();
  }, { passive: true });

  // Releasing after a long press would otherwise also click the link, navigating underneath the
  // sheet that just opened.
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

  // The engine's own long-press menu (link selection) has no useful actions here.
  document.addEventListener('contextmenu', function (event) {
    if (anchorFromEvent(event)) event.preventDefault();
  }, { passive: false });
})();
