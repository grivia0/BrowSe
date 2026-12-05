/*
 * Login-form detection and filling for the password vault.
 *
 * Two directions, deliberately asymmetric:
 *
 *  - Upwards, the script only ever tells the app "a login form is here" or "the password field
 *    was focused". No value, no form content, no URL: the app decides on its own whether the
 *    vault has a login for the page it is showing.
 *  - Downwards, nothing happens until the user taps "Fill" in BrowSe's own bar. The app then
 *    calls window.__browseAutofillFill(username, password) with the single entry the user
 *    picked. A page cannot reach that function with values of its choosing: it takes arguments
 *    the app supplies, and a page calling it can only fill its own form with the same values it
 *    already knows.
 *
 * Values are set through the native setter and followed by `input` and `change` events, because
 * frameworks (React, Vue, older jQuery validators) read the DOM through their own listeners and
 * ignore a plain `el.value = x`.
 *
 * Installed as a document-start script (all frames) and idempotent. Without the injected bridge
 * (JS disabled, or the interface failed to attach) every report is a no-op.
 */
(function () {
  if (window.__browseAutofillInstalled || !window.BrowseAutofill) return;
  window.__browseAutofillInstalled = true;

  var PASSWORD = 'input[type=password]';
  var presenceReported = false;
  var observer = null;

  function passwordFields() {
    var found = document.querySelectorAll(PASSWORD);
    var usable = [];
    for (var i = 0; i < found.length; i++) {
      var field = found[i];
      if (field.disabled || field.readOnly) continue;
      usable.push(field);
    }
    return usable;
  }

  function report() {
    if (presenceReported || !passwordFields().length) return;
    presenceReported = true;
    try {
      window.BrowseAutofill.loginFieldDetected();
    } catch (error) {
      presenceReported = false;
    }
  }

  // The native value setter of the prototype, so an overridden instance property cannot
  // swallow the write.
  function setValue(field, value) {
    var proto = field.tagName === 'TEXTAREA'
      ? window.HTMLTextAreaElement.prototype
      : window.HTMLInputElement.prototype;
    var descriptor = Object.getOwnPropertyDescriptor(proto, 'value');
    if (descriptor && descriptor.set) {
      descriptor.set.call(field, value);
    } else {
      field.value = value;
    }
    field.dispatchEvent(new Event('input', { bubbles: true }));
    field.dispatchEvent(new Event('change', { bubbles: true }));
  }

  // The username is the text/email field of the same form that comes before the password box;
  // failing that, the closest such field on the page.
  function usernameField(password) {
    var scope = password.form || document;
    var candidates = scope.querySelectorAll('input');
    var fallback = null;
    for (var i = 0; i < candidates.length; i++) {
      var field = candidates[i];
      if (field === password || field.disabled || field.readOnly) continue;
      var type = (field.type || '').toLowerCase();
      if (type !== 'text' && type !== 'email' && type !== 'tel' && type !== '') continue;
      if (!fallback) fallback = field;
      var hint = ((field.name || '') + ' ' + (field.id || '') + ' ' + (field.autocomplete || ''))
        .toLowerCase();
      if (hint.indexOf('user') >= 0 || hint.indexOf('email') >= 0 ||
          hint.indexOf('login') >= 0 || hint.indexOf('account') >= 0) {
        return field;
      }
    }
    return fallback;
  }

  window.__browseAutofillFill = function (username, password) {
    try {
      var fields = passwordFields();
      if (!fields.length || !password) return false;
      var target = fields[0];
      var user = usernameField(target);
      if (user && username) setValue(user, username);
      setValue(target, password);
      target.focus();
      return true;
    } catch (error) {
      return false;
    }
  };

  // Focusing the password box is the moment the user is asking for the login, so it re-offers
  // the bar even after it was dismissed.
  document.addEventListener('focusin', function (event) {
    var field = event.target;
    if (!field || field.tagName !== 'INPUT') return;
    if ((field.type || '').toLowerCase() !== 'password') return;
    try {
      window.BrowseAutofill.loginFieldDetected();
    } catch (error) {
      /* the bridge is gone; nothing to report to */
    }
  }, true);

  if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', report);
  } else {
    report();
  }

  // Single-page apps mount their login form later; stop watching once a form has been found.
  if (window.MutationObserver && document.documentElement) {
    observer = new MutationObserver(function () {
      if (presenceReported) {
        observer.disconnect();
        observer = null;
        return;
      }
      report();
    });
    observer.observe(document.documentElement, { childList: true, subtree: true });
  }
})();
