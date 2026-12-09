/*
 * Login-form detection, presence reporting, filling and submit reporting for the password vault.
 *
 * The directions are deliberately asymmetric:
 *
 *  - Upwards, the script reports "a login form is here", "the login form has gone", "the password
 *    field was focused", and "this pair was just submitted". The first three carry nothing; the
 *    last carries exactly the username and password the user typed into the page's own form.
 *  - Downwards, nothing happens until the user taps "Fill" in BrowSe's own bar. The app then
 *    calls window.__browseAutofillFill(username, password, submit) with the single entry the user
 *    picked. A page cannot reach that function with values of its choosing: it takes arguments
 *    the app supplies, and a page calling it can only fill its own form with the same values it
 *    already knows.
 *  - Saving is decided in the app, not here: this script never stores anything, and a submission
 *    is only offered to the user as a question.
 *
 * Presence is tracked for the life of the document instead of being reported once, because a
 * single-page app mounts and unmounts its login form without ever navigating: the fill bar has to
 * follow the form off the screen, or it stays over a page that has nothing left to fill. The app
 * can also ask — window.__browseAutofillProbe — which is what brings the bar back to a login page
 * the user returns to.
 *
 * Values are set through the native setter and announced with the event sequence a person
 * typing produces — `input` (an `InputEvent`, so frameworks that read `inputType` see an
 * insertion), a `keydown`/`keyup` pair, and `change` — because frameworks (React, Vue, older
 * jQuery validators) keep the value in their own state and submit *that*, not the DOM. Filling
 * then focuses and blurs the field, which is the other half of the same problem: a form that
 * validates on blur only enables its submit button after the box is left.
 *
 * Pressing the site's own login button is a separate, opt-in step: filling a form and asking the
 * site to sign in are different commitments, so the app passes `submit` only when the user turned
 * that setting on.
 *
 * Installed as a document-start script (all frames) and idempotent. Without the injected bridge
 * (JS disabled, or the interface failed to attach) every report is a no-op.
 */
(function () {
  if (window.__browseAutofillInstalled || !window.BrowseAutofill) return;
  window.__browseAutofillInstalled = true;

  var PASSWORD = 'input[type=password]';
  // How long a burst of DOM changes is coalesced before presence is looked at again. A page that
  // builds its login form one node at a time fires a mutation per node; a single look after the
  // burst is all that is needed, and it keeps the work off the page's own critical path.
  var CHECK_DELAY = 300;
  // Whether a usable login box was on screen at the last look; null until the first check.
  var present = null;
  var observer = null;
  var checkQueued = false;

  // A field the user cannot see is not a login form: a modal nobody opened, a template kept for
  // later, a honeypot. Counting those would keep the bar over pages with nothing to fill, which is
  // the bug this tracking exists to fix.
  function visible(field) {
    if (field.hidden) return false;
    if (!field.getClientRects().length) return false;
    return !!(field.offsetWidth || field.offsetHeight);
  }

  function passwordFields() {
    var found = document.querySelectorAll(PASSWORD);
    var usable = [];
    for (var i = 0; i < found.length; i++) {
      var field = found[i];
      if (field.disabled || field.readOnly) continue;
      if (!visible(field)) continue;
      usable.push(field);
    }
    return usable;
  }

  // Reports a change in presence. `force` re-sends the current answer, which is what the app's
  // probe asks for: it wants what the page looks like now, not what changed since last time.
  function report(has, force) {
    if (!force && has === present) return;
    present = has;
    try {
      if (has) {
        window.BrowseAutofill.loginFieldDetected();
      } else {
        window.BrowseAutofill.loginFieldGone();
      }
    } catch (error) {
      // The bridge is gone or the page threw while it was called; forget the state so the next
      // look reports again instead of believing a report that never landed.
      present = null;
    }
  }

  function check() {
    report(passwordFields().length > 0, false);
  }

  function scheduleCheck() {
    if (checkQueued) return;
    checkQueued = true;
    window.setTimeout(function () {
      checkQueued = false;
      check();
    }, CHECK_DELAY);
  }

  // Asked by the app when a tab comes back to the screen or a document finishes loading.
  window.__browseAutofillProbe = function () {
    var has = passwordFields().length > 0;
    report(has, true);
    return has;
  };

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

  // ------------------------------------------------------------ signing in (opt-in)
  //
  // The press of the site's own control is the only step here with consequences the user did not
  // spell out, which is why it is its own setting (off by default) and why the app only passes
  // `submit` when it is on. The press goes through a real control rather than form.submit(),
  // because a click runs the site's validation, its framework handler and its `submit` event —
  // that event is also what reports the pair back to the app for the save prompt. submit() skips
  // all three.

  // A control whose label reads like a sign-in, so a form with both "Create account" and "Log
  // in" is entered rather than registered.
  function signInLabel(node) {
    var hint = ((node.textContent || '') + ' ' + (node.value || '') + ' ' +
      (node.name || '') + ' ' + (node.id || '')).toLowerCase();
    return hint.indexOf('log in') >= 0 || hint.indexOf('login') >= 0 ||
      hint.indexOf('sign in') >= 0 || hint.indexOf('signin') >= 0 ||
      hint.indexOf('continue') >= 0 || hint.indexOf('submit') >= 0;
  }

  // The form's submit controls: a `button` submits unless it says otherwise, an `input` only when
  // its type says so. Disabled ones cannot be pressed; hidden ones can, and pages do hide the
  // button they submit from script, so they stay in the list.
  function submitControls(form) {
    var nodes = (form || document).querySelectorAll('button, input');
    var controls = [];
    for (var i = 0; i < nodes.length; i++) {
      var node = nodes[i];
      if (node.disabled) continue;
      var tag = (node.tagName || '').toLowerCase();
      var type = (node.type || '').toLowerCase();
      var submits = tag === 'button'
        ? type === '' || type === 'submit'
        : type === 'submit' || type === 'image';
      if (!submits) continue;
      controls.push(node);
    }
    return controls;
  }

  function press(field) {
    var form = field.form;
    if (!form) {
      // No form element to submit: the only honest signal left is a control that says it is a
      // sign-in. Anything looser would press a search button somewhere else on the page.
      var loose = submitControls(null);
      for (var i = 0; i < loose.length; i++) {
        if (signInLabel(loose[i])) {
          try {
            loose[i].click();
            return true;
          } catch (error) {
            return false;
          }
        }
      }
      return false;
    }
    var controls = submitControls(form);
    // One control is unambiguous. Several are not: a form that offers "Register" next to "Log in"
    // is only guessed at when one of them says which it is, and otherwise the form's own default
    // submit is what a person pressing Enter would have triggered too.
    var target = controls.length === 1 ? controls[0] : null;
    if (!target) {
      for (var j = 0; j < controls.length; j++) {
        if (signInLabel(controls[j])) {
          target = controls[j];
          break;
        }
      }
    }
    try {
      if (target) {
        target.click();
        return true;
      }
      if (form.requestSubmit) {
        form.requestSubmit();
        return true;
      }
      form.submit();
      return true;
    } catch (error) {
      /* the form went away between the fill and the press */
    }
    return false;
  }

  window.__browseAutofillFill = function (username, password, submit) {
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
      // raises the keyboard over a form that is now filled in — also when the press that follows
      // is blocked by a validator, because then the box is where the correction goes.
      target.focus();
      if (submit) press(target);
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
  // the bar even after it was dismissed — and it is also what notices a form that merely became
  // visible (an opened modal), which no child-list mutation would announce.
  document.addEventListener('focusin', function (event) {
    var field = event.target;
    if (!field || field.tagName !== 'INPUT') return;
    if ((field.type || '').toLowerCase() !== 'password') return;
    report(true, true);
  }, true);

  if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', check);
  } else {
    check();
  }

  // Watched for the life of the document rather than until the first sighting: a single-page app
  // that swaps its login form for a dashboard never navigates, so a form leaving the DOM is the
  // only signal that the bar should leave with it.
  if (window.MutationObserver && document.documentElement) {
    observer = new MutationObserver(scheduleCheck);
    observer.observe(document.documentElement, { childList: true, subtree: true });
  }
})();
