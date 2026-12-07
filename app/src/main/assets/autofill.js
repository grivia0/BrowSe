/*
 * Login-form detection, filling and submit reporting for the password vault.
 *
 * The three directions are deliberately asymmetric:
 *
 *  - Upwards, the script reports "a login form is here", "the password field was focused", and
 *    "this pair was just submitted". The first two carry nothing; the third carries exactly the
 *    username and password the user typed into the page's own form.
 *  - Downwards, nothing happens until the user taps "Fill" in BrowSe's own bar. The app then
 *    calls window.__browseAutofillFill(username, password) with the single entry the user
 *    picked. A page cannot reach that function with values of its choosing: it takes arguments
 *    the app supplies, and a page calling it can only fill its own form with the same values it
 *    already knows.
 *  - Saving is decided in the app, not here: this script never stores anything, and a submission
 *    is only offered to the user as a question.
 *
 * Values are set through the native setter and announced with the event sequence a person
 * typing produces — `input` (an `InputEvent`, so frameworks that read `inputType` see an
 * insertion), a `keydown`/`keyup` pair, and `change` — because frameworks (React, Vue, older
 * jQuery validators) keep the value in their own state and submit *that*, not the DOM. Filling
 * then focuses and blurs the field, which is the other half of the same problem: a form that
 * validates on blur only enables its submit button after the box is left. Nothing here presses
 * the site's login button; the user does that, with a form whose handlers already know the
 * values.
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
    field.dispatchEvent(inputEvent(value));
    // A validator that listens for keys rather than values still sees the field as edited; the
    // key is `Unidentified` because no single key produced an autofilled value.
    dispatchKey(field, 'keydown');
    dispatchKey(field, 'keyup');
    field.dispatchEvent(new Event('change', { bubbles: true }));
  }

  // An InputEvent where the engine has one: `inputType` and `data` are what React's and Vue's
  // listeners read to decide that a human typed. Older engines get the plain event they know.
  function inputEvent(value) {
    try {
      return new window.InputEvent('input', {
        bubbles: true,
        inputType: 'insertText',
        data: value
      });
    } catch (error) {
      return new Event('input', { bubbles: true });
    }
  }

  function dispatchKey(field, type) {
    try {
      field.dispatchEvent(new window.KeyboardEvent(type, { bubbles: true, key: 'Unidentified' }));
    } catch (error) {
      /* no KeyboardEvent constructor: the input event is all this engine can be told */
    }
  }

  // Leaving the field is what runs a blur validator, and a form that validates on blur keeps its
  // submit button disabled until one has run. Focus comes first because blur only fires on a
  // focused element, and a detached node throws on focus — in which case there is nothing to do.
  function leave(field) {
    try {
      field.focus();
    } catch (error) {
      return;
    }
    try {
      field.blur();
    } catch (error) {
      /* the node went away between focus and blur */
    }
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
      if (user && username) {
        setValue(user, username);
        // The username is left first: a form that checks "does this account exist" on blur
        // needs that check to have run before the password is written.
        leave(user);
      }
      setValue(target, password);
      leave(target);
      // The caret ends in the password box, which is where the user's next tap belongs and what
      // raises the keyboard over a form that is now filled in.
      target.focus();
      return true;
    } catch (error) {
      return false;
    }
  };

  // ----------------------------------------------------------------- saving
  //
  // Saving is the one direction in which values travel from the page to the app, so it is tied to
  // the single moment the user has already handed them to the site: the submit. Only the pair in
  // the form is reported — no other field, no page content — and the app decides whether it wants
  // it at all and still asks before keeping anything.

  var lastSubmitted = '';

  function submittedPayload() {
    var fields = passwordFields();
    if (!fields.length) return null;
    var target = fields[0];
    if (!target.value) return null;
    var user = usernameField(target);
    return {
      username: user && user.value ? user.value : '',
      password: target.value
    };
  }

  function reportSubmitted() {
    var payload = submittedPayload();
    if (!payload) return;
    // One report per distinct pair: a page can dispatch `submit` more than once for one press.
    var key = payload.username + '\u0000' + payload.password;
    if (key === lastSubmitted) return;
    lastSubmitted = key;
    try {
      window.BrowseAutofill.credentialsSubmitted(payload.username, payload.password);
    } catch (error) {
      lastSubmitted = '';
    }
  }

  // Capture phase, on the document: the page's own handler runs later and may stop propagation
  // or submit through fetch, both of which a bubbling listener would miss.
  document.addEventListener('submit', reportSubmitted, true);

  // A login form that submits through script — React's onSubmit with fetch, a plain click
  // handler — never fires `submit`, and its button is the only signal there is. Reported on the
  // press itself, while the boxes still hold the values.
  document.addEventListener('click', function (event) {
    var node = event.target;
    while (node && node !== document) {
      var name = (node.tagName || '').toLowerCase();
      var type = name === 'button' || name === 'input' ? (node.type || '').toLowerCase() : '';
      if (type === 'submit' || (name === 'input' && (type === '' || type === 'image'))) {
        reportSubmitted();
        return;
      }
      node = node.parentNode;
    }
  }, true);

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
