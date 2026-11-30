/*
 * BrowSe privacy signals.
 *
 * Injected at document start when the user enables "Do Not Track" and/or "Global Privacy
 * Control". These are advisory signals: honest ones describe the user's choice, and sites
 * are free to ignore them, so BrowSe reports them truthfully instead of masking anything.
 */
(function (spec) {
  'use strict';
  if (!spec) return;

  function define(target, prop, value) {
    try {
      Object.defineProperty(target, prop, {
        configurable: true,
        enumerable: true,
        get: function () { return value; }
      });
    } catch (e) { /* non-configurable on this engine */ }
  }

  if (spec.doNotTrack) {
    if (typeof Navigator !== 'undefined') {
      define(Navigator.prototype, 'doNotTrack', '1');
    }
    if (typeof window !== 'undefined') {
      define(window, 'doNotTrack', '1');
    }
  }

  if (spec.gpc) {
    if (typeof Navigator !== 'undefined') {
      define(Navigator.prototype, 'globalPrivacyControl', true);
    }
  }
})(window.__BROWSE_PRIVACY__);
