(function () {
  "use strict";

  var MIN_VISIBLE_MS = 520;
  var FONT_TIMEOUT_MS = 1600;
  var startTime = typeof performance !== "undefined" ? performance.now() : Date.now();
  var bar = null;
  var dismissed = false;

  function setProgress(value) {
    if (bar) {
      bar.style.setProperty("--progress", String(Math.max(0.15, Math.min(1, value))));
    }
  }

  function waitFonts() {
    if (!document.fonts || !document.fonts.ready) {
      return Promise.resolve();
    }
    return new Promise(function (resolve) {
      var done = false;
      var timer = setTimeout(function () {
        if (!done) {
          done = true;
          resolve();
        }
      }, FONT_TIMEOUT_MS);

      document.fonts.ready
        .then(function () {
          if (!done) {
            done = true;
            clearTimeout(timer);
            resolve();
          }
        })
        .catch(function () {
          if (!done) {
            done = true;
            clearTimeout(timer);
            resolve();
          }
        });
    });
  }

  function dismissLoader() {
    if (dismissed) {
      return;
    }
    dismissed = true;
    setProgress(1);

    var reducedMotion =
      typeof window.matchMedia === "function" &&
      window.matchMedia("(prefers-reduced-motion: reduce)").matches;

    var loader = document.getElementById("loader");
    document.documentElement.classList.remove("is-booting");
    document.body.classList.add("is-ready");

    if (!loader) {
      return;
    }

    if (reducedMotion) {
      loader.hidden = true;
      return;
    }

    var hideTimer = setTimeout(function () {
      loader.hidden = true;
    }, 460);

    loader.addEventListener(
      "transitionend",
      function () {
        clearTimeout(hideTimer);
        loader.hidden = true;
      },
      { once: true }
    );
  }

  function init() {
    bar = document.querySelector(".loader-bar > span");
    setProgress(0.32);

    var i18nReady =
      window.MOdpadyI18n && window.MOdpadyI18n.ready
        ? window.MOdpadyI18n.ready
        : Promise.resolve();

    Promise.all([
      i18nReady.then(function () {
        setProgress(0.68);
      }),
      waitFonts().then(function () {
        setProgress(0.9);
      })
    ]).then(function () {
      var now = typeof performance !== "undefined" ? performance.now() : Date.now();
      var elapsed = now - startTime;
      var reducedMotion =
        typeof window.matchMedia === "function" &&
        window.matchMedia("(prefers-reduced-motion: reduce)").matches;
      var wait = reducedMotion ? 0 : Math.max(0, MIN_VISIBLE_MS - elapsed);

      if (wait > 0) {
        setTimeout(dismissLoader, wait);
      } else {
        dismissLoader();
      }
    });
  }

  if (document.readyState === "loading") {
    document.addEventListener("DOMContentLoaded", init, { once: true });
  } else {
    init();
  }
})();
