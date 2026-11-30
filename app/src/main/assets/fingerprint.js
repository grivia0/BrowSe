/*
 * BrowSe fingerprint injector.
 *
 * Installed with WebViewCompat.addDocumentStartJavaScript(), so it runs before any page
 * script in every frame. Adapted from Sebrow's injector (Apache-2.0), with the
 * timezone/locale rewriting removed on purpose: BrowSe never changes the device locale or
 * timezone, so those values stay truthful and internally consistent.
 *
 * Every number/string comes from `spec`, which Kotlin resolves once from the profile seed.
 * There is no RNG in this file: two RNGs would drift and contradict the HTTP headers.
 *
 * Feature flags: spec.spoofScreen, spec.spoofWebgl, spec.spoofCanvas, spec.spoofAudio.
 */
(function (spec) {
  'use strict';

  if (!spec || typeof spec.cssWidth !== 'number') return;

  /* ------------------------------------------------------------------ *
   * native-code masking
   * ------------------------------------------------------------------ */

  var masked = new WeakSet();

  function mask(impl, name, arity) {
    var key = typeof name === 'string' ? name : 'masked';
    // A method definition is non-constructible and has no own `prototype`, which is the
    // shape a native method has. A plain function would fail the one-line shim check.
    var holder = { [key]() { return impl.apply(this, arguments); } };
    var fn = holder[key];
    try {
      Object.defineProperty(fn, 'name', { value: key, configurable: true });
      Object.defineProperty(fn, 'length', {
        value: typeof arity === 'number' ? arity : impl.length,
        configurable: true
      });
    } catch (e) { /* older engines */ }
    masked.add(fn);
    return fn;
  }

  var nativeToString = Function.prototype.toString;

  var patchedToString = mask(function toString() {
    if (masked.has(this)) {
      return 'function ' + (this.name || '') + '() { [native code] }';
    }
    return nativeToString.call(this);
  }, 'toString');

  Object.defineProperty(Function.prototype, 'toString', {
    value: patchedToString,
    writable: true,
    configurable: true,
    enumerable: false
  });

  /* ------------------------------------------------------------------ *
   * descriptor helpers
   * ------------------------------------------------------------------ */

  function findDescriptor(start, prop) {
    var o = start;
    while (o) {
      var d = Object.getOwnPropertyDescriptor(o, prop);
      if (d) return { owner: o, desc: d };
      o = Object.getPrototypeOf(o);
    }
    return null;
  }

  function overrideGetter(start, prop, getter, fallback) {
    var found = start ? findDescriptor(start, prop) : null;
    var owner = found ? found.owner : fallback;
    if (!owner) return;
    var enumerable = found && found.desc ? !!found.desc.enumerable : true;
    try {
      Object.defineProperty(owner, prop, {
        configurable: true,
        enumerable: enumerable,
        get: mask(getter, 'get ' + prop)
      });
    } catch (e) { /* non-configurable on this engine: leave the truth in place */ }
  }

  /* ------------------------------------------------------------------ *
   * navigator
   * ------------------------------------------------------------------ */

  var navProto = typeof Navigator !== 'undefined' ? Navigator.prototype : null;

  overrideGetter(navProto, 'userAgent', function () { return spec.userAgent; });
  overrideGetter(navProto, 'appVersion', function () {
    return spec.userAgent.replace(/^Mozilla\//, '');
  });
  overrideGetter(navProto, 'platform', function () { return spec.platform; });
  overrideGetter(navProto, 'vendor', function () { return 'Google Inc.'; });
  overrideGetter(navProto, 'hardwareConcurrency', function () {
    return spec.hardwareConcurrency;
  });
  overrideGetter(navProto, 'deviceMemory', function () { return spec.deviceMemory; });
  overrideGetter(navProto, 'maxTouchPoints', function () { return spec.maxTouchPoints; });

  /* ------------------------------------------------------------------ *
   * screen + window geometry (optional)
   * ------------------------------------------------------------------ */

  if (spec.spoofScreen) {
    var screenProto = typeof Screen !== 'undefined' ? Screen.prototype : null;

    overrideGetter(screenProto, 'width', function () { return spec.cssWidth; });
    overrideGetter(screenProto, 'height', function () { return spec.cssHeight; });
    overrideGetter(screenProto, 'availWidth', function () { return spec.availWidth; });
    overrideGetter(screenProto, 'availHeight', function () { return spec.availHeight; });
    overrideGetter(screenProto, 'colorDepth', function () { return spec.colorDepth; });
    overrideGetter(screenProto, 'pixelDepth', function () { return spec.colorDepth; });

    var winProto = typeof Window !== 'undefined' ? Window.prototype : null;

    overrideGetter(winProto, 'devicePixelRatio', function () { return spec.dpr; }, window);
    overrideGetter(winProto, 'outerWidth', function () { return spec.cssWidth; }, window);
    overrideGetter(winProto, 'outerHeight', function () { return spec.cssHeight; }, window);

    /* The CSS engine still evaluates `resolution` media queries against the real display,
     * so rewrite just that condition before handing the query to matchMedia. */
    var win = typeof window !== 'undefined' ? window : null;
    if (win && typeof win.matchMedia === 'function') {
      var rawMatchMedia = win.matchMedia;
      var HAS_RESOLUTION = /resolution|device-pixel-ratio/i;
      var RESOLUTION_QUERY =
        /\(\s*(min-|max-)?(resolution|-webkit-(min-|max-)?device-pixel-ratio)\s*:\s*([0-9.]+)\s*(dppx|dpi|dpcm|x)?\s*\)/gi;

      function toDppx(value, unit) {
        var u = (unit || 'dppx').toLowerCase();
        if (u === 'dpi') return value / 96;
        if (u === 'dpcm') return value * 2.54 / 96;
        return value;
      }

      function rewriteMediaQuery(query) {
        if (typeof query !== 'string' || !HAS_RESOLUTION.test(query)) return query;
        return query.replace(RESOLUTION_QUERY, function (whole, minmax, kind, inner, value, unit) {
          var wanted = toDppx(parseFloat(value), unit);
          var actual = spec.dpr;
          var pass = minmax === 'min-' ? actual >= wanted - 1e-6
            : minmax === 'max-' ? actual <= wanted + 1e-6
              : Math.abs(actual - wanted) < 1e-6;
          return pass ? '(min-width: 0px)' : '(max-width: -1px)';
        });
      }

      try {
        var mmFound = findDescriptor(win, 'matchMedia');
        var mmOwner = mmFound ? mmFound.owner : win;
        Object.defineProperty(mmOwner, 'matchMedia', {
          configurable: true,
          writable: true,
          enumerable: mmFound && mmFound.desc ? !!mmFound.desc.enumerable : true,
          value: mask(function matchMedia(query) {
            return rawMatchMedia.call(win, rewriteMediaQuery(query));
          }, 'matchMedia', 1)
        });
      } catch (e) { /* non-configurable: leave the truth in place */ }
    }
  }

  /* ------------------------------------------------------------------ *
   * client hints (navigator.userAgentData)
   * ------------------------------------------------------------------ */

  if (typeof NavigatorUAData !== 'undefined') {
    var uaProto = NavigatorUAData.prototype;

    var brandsCopy = function () {
      return spec.uaBrands.map(function (b) {
        return { brand: b.brand, version: b.version };
      });
    };

    var fullVersionListCopy = function () {
      return spec.uaBrands.map(function (b) {
        return { brand: b.brand, version: b.fullVersion || b.version };
      });
    };

    overrideGetter(uaProto, 'brands', brandsCopy);
    overrideGetter(uaProto, 'mobile', function () { return spec.uaMobile; });
    overrideGetter(uaProto, 'platform', function () { return spec.uaPlatform; });

    var rawHighEntropy = uaProto.getHighEntropyValues;
    if (typeof rawHighEntropy === 'function') {
      try {
        Object.defineProperty(uaProto, 'getHighEntropyValues', {
          configurable: true,
          writable: true,
          enumerable: false,
          value: mask(function getHighEntropyValues(hints) {
            return rawHighEntropy.call(this, hints).then(function (values) {
              values.brands = brandsCopy();
              values.fullVersionList = fullVersionListCopy();
              values.mobile = spec.uaMobile;
              values.platform = spec.uaPlatform;
              values.platformVersion = spec.uaPlatformVersion;
              values.model = spec.uaModel;
              values.uaFullVersion = spec.uaFullVersion;
              values.architecture = 'arm';
              values.bitness = '64';
              values.wow64 = false;
              return values;
            });
          }, 'getHighEntropyValues')
        });
      } catch (e) { /* non-configurable */ }
    }
  }

  /* ------------------------------------------------------------------ *
   * WebGL (optional)
   * ------------------------------------------------------------------ */

  if (spec.spoofWebgl) {
    var GL_PARAM_VENDOR = 0x1F00;
    var GL_PARAM_RENDERER = 0x1F01;
    var GL_DEBUG_VENDOR = 0x9245;
    var GL_DEBUG_RENDERER = 0x9246;

    var glVendor = spec.webglVendor;
    var glRenderer = spec.webglRenderer;

    function wrapGetParameter(original) {
      return mask(function getParameter(parameter) {
        if (parameter === GL_PARAM_VENDOR || parameter === GL_DEBUG_VENDOR) return glVendor;
        if (parameter === GL_PARAM_RENDERER || parameter === GL_DEBUG_RENDERER) return glRenderer;
        return original.call(this, parameter);
      }, 'getParameter', 1);
    }

    function wrapGetExtension(original) {
      return mask(function getExtension(name) {
        var ext = original.call(this, name);
        if (!ext) return ext;
        var extName = String(name).toUpperCase();
        if (extName === 'WEBGL_DEBUG_RENDERER_INFO' ||
            extName === 'WEBGL_DEBUG_RENDERER_INFO_LEGACY') {
          try {
            if (typeof ext.UNMASKED_VENDOR_WEBGL === 'number') {
              ext.UNMASKED_VENDOR_WEBGL = GL_DEBUG_VENDOR;
            }
            if (typeof ext.UNMASKED_RENDERER_WEBGL === 'number') {
              ext.UNMASKED_RENDERER_WEBGL = GL_DEBUG_RENDERER;
            }
          } catch (e) { /* frozen by the engine */ }
        }
        return ext;
      }, 'getExtension', 1);
    }

    [
      typeof WebGLRenderingContext !== 'undefined' ? WebGLRenderingContext.prototype : null,
      typeof WebGL2RenderingContext !== 'undefined' ? WebGL2RenderingContext.prototype : null
    ].forEach(function (proto) {
      if (!proto) return;
      try {
        var rawGetParameter = proto.getParameter;
        if (typeof rawGetParameter === 'function') {
          Object.defineProperty(proto, 'getParameter', {
            configurable: true,
            writable: true,
            enumerable: true,
            value: wrapGetParameter(rawGetParameter)
          });
        }
        var rawGetExtension = proto.getExtension;
        if (typeof rawGetExtension === 'function') {
          Object.defineProperty(proto, 'getExtension', {
            configurable: true,
            writable: true,
            enumerable: true,
            value: wrapGetExtension(rawGetExtension)
          });
        }
      } catch (e) { /* non-configurable */ }
    });
  }



  /* ------------------------------------------------------------------ *
   * canvas (optional)
   * ------------------------------------------------------------------ */

  if (spec.spoofCanvas && typeof CanvasRenderingContext2D !== 'undefined') {
    var canvasProto = CanvasRenderingContext2D.prototype;
    var canvasShift = spec.canvasShift;

    function shiftMetrics(metrics) {
      if (!metrics || typeof metrics !== 'object') return metrics;
      try {
        metrics.width = metrics.width + canvasShift;
        metrics.actualBoundingBoxLeft = metrics.actualBoundingBoxLeft + canvasShift;
        metrics.actualBoundingBoxRight = metrics.actualBoundingBoxRight + canvasShift;
        metrics.actualBoundingBoxAscent = metrics.actualBoundingBoxAscent + canvasShift;
      } catch (e) { /* frozen TextMetrics on some engines */ }
      return metrics;
    }

    try {
      var rawMeasureText = canvasProto.measureText;
      if (typeof rawMeasureText === 'function') {
        Object.defineProperty(canvasProto, 'measureText', {
          configurable: true,
          writable: true,
          enumerable: true,
          value: mask(function measureText(text) {
            return shiftMetrics(rawMeasureText.call(this, text));
          }, 'measureText', 1)
        });
      }
    } catch (e) { /* non-configurable */ }

    try {
      var rawGetImageData = canvasProto.getImageData;
      if (typeof rawGetImageData === 'function') {
        Object.defineProperty(canvasProto, 'getImageData', {
          configurable: true,
          writable: true,
          enumerable: true,
          value: mask(function getImageData(x, y, w, h) {
            var data = rawGetImageData.apply(this, arguments);
            // Nudge colour channels (never alpha) inside the first row of pixels: the
            // result is still a valid image, but no longer a stable per-device hash.
            // `limitation:` toDataURL/toBlob read the real surface and stay untouched,
            // because rewriting them would require re-rendering every exported image.
            var pixels = data && data.data;
            if (pixels && pixels.length > 3) {
              var limit = Math.min(pixels.length, 4096) & ~3;
              for (var i = 0; i < limit; i += 4) {
                pixels[i] = (pixels[i] + 1) & 0xff;
                pixels[i + 1] = (pixels[i + 1] + 1) & 0xff;
              }
            }
            return data;
          }, 'getImageData', 4)
        });
      }
    } catch (e) { /* non-configurable */ }
  }

  /* ------------------------------------------------------------------ *
   * audio (optional)
   * ------------------------------------------------------------------ */

  if (spec.spoofAudio && typeof AnalyserNode !== 'undefined') {
    try {
      var analyserProto = AnalyserNode.prototype;
      var rawFloatData = analyserProto.getFloatFrequencyData;
      var rawByteData = analyserProto.getByteFrequencyData;
      var audioShift = spec.audioShift;

      if (typeof rawFloatData === 'function') {
        Object.defineProperty(analyserProto, 'getFloatFrequencyData', {
          configurable: true,
          writable: true,
          enumerable: true,
          value: mask(function getFloatFrequencyData(array) {
            var result = rawFloatData.call(this, array);
            if (array && typeof array.length === 'number') {
              var limit = Math.min(array.length, 1024);
              for (var i = 0; i < limit; i += 1) {
                array[i] = array[i] + audioShift;
              }
            }
            return result;
          }, 'getFloatFrequencyData', 1)
        });
      }

      if (typeof rawByteData === 'function') {
        Object.defineProperty(analyserProto, 'getByteFrequencyData', {
          configurable: true,
          writable: true,
          enumerable: true,
          value: mask(function getByteFrequencyData(array) {
            var result = rawByteData.call(this, array);
            if (array && typeof array.length === 'number') {
              var limit = Math.min(array.length, 1024);
              for (var i = 0; i < limit; i += 1) {
                array[i] = (array[i] + 1) & 0xff;
              }
            }
            return result;
          }, 'getByteFrequencyData', 1)
        });
      }

      var audioProto = typeof AudioBuffer !== 'undefined' ? AudioBuffer.prototype : null;
      if (audioProto) {
        var rawChannelData = audioProto.getChannelData;
        if (typeof rawChannelData === 'function') {
          Object.defineProperty(audioProto, 'getChannelData', {
            configurable: true,
            writable: true,
            enumerable: true,
            value: mask(function getChannelData(channel) {
              var data = rawChannelData.call(this, channel);
              if (data && typeof data.length === 'number') {
                var limit = Math.min(data.length, 1024);
                for (var i = 0; i < limit; i += 1) {
                  data[i] = data[i] + audioShift;
                }
              }
              return data;
            }, 'getChannelData', 1)
          });
        }
      }
    } catch (e) { /* non-configurable */ }
  }
})(window.__BROWSE_SPEC__);

