(function () {
  "use strict";

  var SUPPORTED = ["pl", "en", "uk", "tr"];
  var STORAGE_KEY = "modpady_lang";
  var cache = Object.create(null);
  var currentLang = "pl";
  var currentDict = null;

  var resolveReady;
  var readyPromise = new Promise(function (resolve) {
    resolveReady = resolve;
  });

  function getBasePath() {
    var body = document.body;
    var base = body ? body.getAttribute("data-base") : ".";
    if (!base || base === ".") {
      return ".";
    }
    return base.replace(/\/+$/, "");
  }

  function normalizeLang(raw) {
    if (!raw || typeof raw !== "string") {
      return null;
    }
    var short = raw.trim().toLowerCase().slice(0, 2);
    return SUPPORTED.indexOf(short) !== -1 ? short : null;
  }

  function detectInitialLang() {
    try {
      var params = new URLSearchParams(window.location.search);
      var fromQuery = normalizeLang(params.get("lang"));
      if (fromQuery) {
        return fromQuery;
      }
    } catch (_) {}

    try {
      var stored = normalizeLang(window.localStorage.getItem(STORAGE_KEY));
      if (stored) {
        return stored;
      }
    } catch (_) {}

    var navLang = normalizeLang(navigator.language || "");
    return navLang || "pl";
  }

  function lookup(dict, key) {
    if (!dict || !key) {
      return null;
    }
    var parts = key.split(".");
    var node = dict;
    for (var i = 0; i < parts.length; i += 1) {
      if (node == null || typeof node !== "object") {
        return null;
      }
      node = node[parts[i]];
    }
    return typeof node === "string" || Array.isArray(node) ? node : null;
  }

  function fetchLocale(lang) {
    if (cache[lang]) {
      return Promise.resolve(cache[lang]);
    }
    var url = getBasePath() + "/src/locales/" + encodeURIComponent(lang) + ".json?v=1.1.2";
    var ctrl = typeof AbortController === "function" ? new AbortController() : null;
    var timer = ctrl
      ? setTimeout(function () {
          ctrl.abort();
        }, 2500)
      : null;

    return fetch(url, ctrl ? { signal: ctrl.signal } : undefined)
      .then(function (resp) {
        if (!resp.ok) {
          throw new Error("HTTP " + resp.status);
        }
        var ctype = (resp.headers.get("content-type") || "").toLowerCase();
        if (ctype && ctype.indexOf("json") === -1) {
          throw new Error("Invalid locale content-type");
        }
        return resp.json();
      })
      .then(function (json) {
        cache[lang] = json;
        return json;
      })
      .finally(function () {
        if (timer) {
          clearTimeout(timer);
        }
      });
  }

  function applyDomTranslations(lang, dict) {
    document.documentElement.lang = lang;

    var titleKey = document.documentElement.getAttribute("data-i18n-title");
    var titleVal = lookup(dict, titleKey);
    if (typeof titleVal === "string") {
      document.title = titleVal;
    }

    var descMeta = document.querySelector('meta[name="description"]');
    if (descMeta) {
      var descKey = descMeta.getAttribute("data-i18n-meta") || "meta.description";
      var descVal = lookup(dict, descKey);
      if (typeof descVal === "string") {
        descMeta.setAttribute("content", descVal);
      }
    }

    var nodes = document.querySelectorAll("[data-i18n]");
    for (var i = 0; i < nodes.length; i += 1) {
      var el = nodes[i];
      var val = lookup(dict, el.getAttribute("data-i18n"));
      if (typeof val === "string") {
        el.textContent = val;
      }
    }

    var attrNodes = document.querySelectorAll("[data-i18n-attr]");
    for (var j = 0; j < attrNodes.length; j += 1) {
      var target = attrNodes[j];
      var pairs = target.getAttribute("data-i18n-attr").split(",");
      for (var k = 0; k < pairs.length; k += 1) {
        var pair = pairs[k].split(":");
        if (pair.length === 2) {
          var attrName = pair[0].trim();
          var attrKey = pair[1].trim();
          var attrVal = lookup(dict, attrKey);
          if (typeof attrVal === "string") {
            target.setAttribute(attrName, attrVal);
          }
        }
      }
    }

    var btns = document.querySelectorAll(".lang-btn[data-lang]");
    for (var b = 0; b < btns.length; b += 1) {
      var btn = btns[b];
      var active = btn.getAttribute("data-lang") === lang;
      btn.setAttribute("aria-pressed", active ? "true" : "false");
    }
  }

  function setLang(lang, persist) {
    var target = normalizeLang(lang) || "pl";
    currentLang = target;
    if (persist) {
      try {
        window.localStorage.setItem(STORAGE_KEY, target);
      } catch (_) {}
    }

    return fetchLocale(target)
      .then(function (dict) {
        currentDict = dict;
        applyDomTranslations(target, dict);
        window.dispatchEvent(
          new CustomEvent("modpady:langchange", {
            detail: { lang: target, dict: dict }
          })
        );
        return dict;
      })
      .catch(function () {
        if (target !== "pl") {
          return setLang("pl", false);
        }
        return currentDict;
      });
  }

  function t(key, fallback) {
    var val = lookup(currentDict, key);
    return val !== null ? val : fallback;
  }

  function bindSwitcher() {
    var btns = document.querySelectorAll(".lang-btn[data-lang]");
    for (var i = 0; i < btns.length; i += 1) {
      btns[i].addEventListener("click", function (ev) {
        var lang = ev.currentTarget.getAttribute("data-lang");
        setLang(lang, true);
      });
    }
  }

  function init() {
    bindSwitcher();
    var initial = detectInitialLang();
    setLang(initial, false).finally(function () {
      resolveReady({ lang: currentLang, dict: currentDict });
    });
  }

  window.MOdpadyI18n = {
    getLang: function () {
      return currentLang;
    },
    getDict: function () {
      return currentDict;
    },
    setLang: setLang,
    t: t,
    ready: readyPromise
  };

  if (document.readyState === "loading") {
    document.addEventListener("DOMContentLoaded", init, { once: true });
  } else {
    init();
  }
})();
