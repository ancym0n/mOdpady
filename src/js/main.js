(function () {
  "use strict";

  var RELEASE_API = "https://api.github.com/repos/ancym0n/mOdpady/releases/latest";
  var FALLBACK_TAG = "v1.1.0";
  var FALLBACK_APK = "https://github.com/ancym0n/mOdpady/releases/latest/download/mOdpady.apk";
  var CACHE_KEY = "modpady_release_cache_v2";

  var CITIES_DATA = [
    { name: "Warszawa", region: "Mazowieckie", status: "active", providerKey: "cities.providerWarsaw" },
    { name: "Kraków", region: "Małopolskie", status: "active", providerKey: "cities.providerSmiecioPlan" },
    { name: "Wrocław", region: "Dolnośląskie", status: "active", providerKey: "cities.providerWroclaw" },
    { name: "Łódź", region: "Łódzkie", status: "active", providerKey: "cities.providerSmiecioPlan" },
    { name: "Poznań", region: "Wielkopolskie", status: "active", providerKey: "cities.providerSmiecioPlan" },
    { name: "Gdańsk", region: "Pomorskie", status: "active", providerKey: "cities.providerEco" },
    { name: "Szczecin", region: "Zachodniopomorskie", status: "active", providerKey: "cities.providerSmiecioPlan" },
    { name: "Bydgoszcz", region: "Kujawsko-Pomorskie", status: "active", providerKey: "cities.providerMunicipal" },
    { name: "Lublin", region: "Lubelskie", status: "active", providerKey: "cities.providerMunicipal" },
    { name: "Katowice", region: "Śląskie", status: "active", providerKey: "cities.providerSmiecioPlan" },
    { name: "Białystok", region: "Podlaskie", status: "active", providerKey: "cities.providerEco" },
    { name: "Gdynia", region: "Pomorskie", status: "active", providerKey: "cities.providerSmiecioPlan" },
    { name: "Częstochowa", region: "Śląskie", status: "active", providerKey: "cities.providerEco" },
    { name: "Toruń", region: "Kujawsko-Pomorskie", status: "active", providerKey: "cities.providerMunicipal" },
    { name: "Sosnowiec", region: "Śląskie", status: "active", providerKey: "cities.providerMunicipal" },
    { name: "Rzeszów", region: "Podkarpackie", status: "active", providerKey: "cities.providerEco" },
    { name: "Gliwice", region: "Śląskie", status: "active", providerKey: "cities.providerMunicipal" },
    { name: "Bielsko-Biała", region: "Śląskie", status: "active", providerKey: "cities.providerEco" },
    { name: "Zabrze", region: "Śląskie", status: "active", providerKey: "cities.providerEco" },
    { name: "Bytom", region: "Śląskie", status: "active", providerKey: "cities.providerEco" },
    { name: "Zielona Góra", region: "Lubuskie", status: "active", providerKey: "cities.providerSmiecioPlan" },
    { name: "Tychy", region: "Śląskie", status: "active", providerKey: "cities.providerEco" },
    { name: "Opole", region: "Opolskie", status: "active", providerKey: "cities.providerEco" },
    { name: "Gorzów Wielkopolski", region: "Lubuskie", status: "active", providerKey: "cities.providerSmiecioPlan" },
    { name: "Pruszków", region: "Mazowieckie", status: "active", providerKey: "cities.providerEco" },
    { name: "Piaseczno", region: "Mazowieckie", status: "active", providerKey: "cities.providerMunicipal" },
    { name: "Sopot", region: "Pomorskie", status: "active", providerKey: "cities.providerEco" },
    { name: "Radom", region: "Mazowieckie", status: "soon", providerKey: "cities.providerSoon" },
    { name: "Kielce", region: "Świętokrzyskie", status: "soon", providerKey: "cities.providerSoon" },
    { name: "Olsztyn", region: "Warmińsko-Mazurskie", status: "soon", providerKey: "cities.providerSoon" },
    { name: "Rybnik", region: "Śląskie", status: "soon", providerKey: "cities.providerSoon" },
    { name: "Legionowo", region: "Mazowieckie", status: "soon", providerKey: "cities.providerSoon" },
    { name: "Marki", region: "Mazowieckie", status: "soon", providerKey: "cities.providerSoon" }
  ];

  var A4_ENTRIES = [
    { date: "27.11", day: { pl: "Czw", en: "Thu", uk: "Чт", tr: "Per" }, order: 1, loc: "home", fraction: "mt" },
    { date: "27.11", day: { pl: "Czw", en: "Thu", uk: "Чт", tr: "Per" }, order: 2, loc: "home", fraction: "op" },
    { date: "29.11", day: { pl: "Sob", en: "Sat", uk: "Сб", tr: "Cmt" }, order: 3, loc: "wroclaw", fraction: "bk" },
    { date: "29.11", day: { pl: "Sob", en: "Sat", uk: "Сб", tr: "Cmt" }, order: 4, loc: "wroclaw", fraction: "os" },
    { date: "02.12", day: { pl: "Wto", en: "Tue", uk: "Вт", tr: "Sal" }, order: 5, loc: "home", fraction: "zm" },
    { date: "04.12", day: { pl: "Czw", en: "Thu", uk: "Чт", tr: "Per" }, order: 6, loc: "wroclaw", fraction: "mt" }
  ];

  var state = {
    phoneLoc: "all",
    phoneMode: "list",
    phoneAlertOpen: false,
    pdfLayout: "separate",
    pdfSort: "byDate",
    pdfScale: "standard",
    activeFraction: "mt",
    cityFilter: "all",
    cityQuery: ""
  };

  var lastRenderedFraction = state.activeFraction;

  function tr(key, fallback) {
    if (window.MOdpadyI18n && typeof window.MOdpadyI18n.t === "function") {
      return window.MOdpadyI18n.t(key, fallback);
    }
    return fallback;
  }

  function currentLang() {
    if (window.MOdpadyI18n && typeof window.MOdpadyI18n.getLang === "function") {
      return window.MOdpadyI18n.getLang();
    }
    return "pl";
  }

  function el(tag, className, text) {
    var node = document.createElement(tag);
    if (className) {
      node.className = className;
    }
    if (typeof text === "string") {
      node.textContent = text;
    }
    return node;
  }

  function normalizeText(raw) {
    return String(raw || "")
      .toLowerCase()
      .replace(/ł/g, "l")
      .normalize("NFD")
      .replace(/[\u0300-\u036f]/g, "")
      .trim();
  }

  /* 1. Release Info Fetch with Safe Timeout + Fallback */

  function applyReleaseInfo(tag, apkUrl) {
    var verNodes = document.querySelectorAll("[data-release-version]");
    for (var i = 0; i < verNodes.length; i += 1) {
      verNodes[i].textContent = tag || FALLBACK_TAG;
    }

    var dlNodes = document.querySelectorAll("[data-apk-link]");
    for (var j = 0; j < dlNodes.length; j += 1) {
      dlNodes[j].setAttribute("href", apkUrl || FALLBACK_APK);
    }
  }

  function loadLatestRelease() {
    try {
      var cached = window.sessionStorage.getItem(CACHE_KEY);
      if (cached) {
        var parsed = JSON.parse(cached);
        if (parsed && parsed.tag && parsed.apkUrl) {
          applyReleaseInfo(parsed.tag, parsed.apkUrl);
          return;
        }
      }
    } catch (_) {}

    if (typeof fetch !== "function") {
      applyReleaseInfo(FALLBACK_TAG, FALLBACK_APK);
      return;
    }

    var ctrl = typeof AbortController === "function" ? new AbortController() : null;
    var timer = ctrl
      ? setTimeout(function () {
          ctrl.abort();
        }, 2500)
      : null;

    fetch(RELEASE_API, ctrl ? { signal: ctrl.signal } : undefined)
      .then(function (resp) {
        if (!resp.ok) {
          throw new Error("GitHub API status " + resp.status);
        }
        var ctype = (resp.headers.get("content-type") || "").toLowerCase();
        if (ctype && ctype.indexOf("json") === -1) {
          throw new Error("Invalid release content-type");
        }
        return resp.json();
      })
      .then(function (data) {
        var tag = typeof data.tag_name === "string" ? data.tag_name : FALLBACK_TAG;
        var apkUrl = FALLBACK_APK;
        if (Array.isArray(data.assets)) {
          for (var i = 0; i < data.assets.length; i += 1) {
            var asset = data.assets[i];
            if (
              asset &&
              typeof asset.name === "string" &&
              asset.name.toLowerCase().endsWith(".apk") &&
              typeof asset.browser_download_url === "string"
            ) {
              apkUrl = asset.browser_download_url;
              break;
            }
          }
        }
        applyReleaseInfo(tag, apkUrl);
        try {
          window.sessionStorage.setItem(CACHE_KEY, JSON.stringify({ tag: tag, apkUrl: apkUrl }));
        } catch (_) {}
      })
      .catch(function () {
        applyReleaseInfo(FALLBACK_TAG, FALLBACK_APK);
      })
      .finally(function () {
        if (timer) {
          clearTimeout(timer);
        }
      });
  }

  /* 2. Hero Live Phone Preview */

  function renderFractionPill(fractionKey) {
    var fracName = tr("seg.fractions." + fractionKey + ".name", fractionKey);
    var pill = el("span", "fraction-pill tone-" + fractionKey);
    pill.appendChild(el("span", "fraction-dot"));
    pill.appendChild(document.createTextNode(fracName));
    return pill;
  }

  function renderPhonePreview() {
    var body = document.getElementById("phone-screen-body");
    if (!body) {
      return;
    }
    body.textContent = "";

    var alertBtn = document.getElementById("phone-alert-toggle");
    var alertCard = document.getElementById("phone-alert-card");
    if (alertBtn && alertCard) {
      alertBtn.setAttribute("aria-pressed", state.phoneAlertOpen ? "true" : "false");
      alertCard.hidden = !state.phoneAlertOpen;
    }

    var locBtns = document.querySelectorAll("[data-phone-loc]");
    for (var i = 0; i < locBtns.length; i += 1) {
      var activeLoc = locBtns[i].getAttribute("data-phone-loc") === state.phoneLoc;
      locBtns[i].setAttribute("aria-pressed", activeLoc ? "true" : "false");
    }

    var modeBtns = document.querySelectorAll("[data-phone-mode]");
    for (var j = 0; j < modeBtns.length; j += 1) {
      var activeMode = modeBtns[j].getAttribute("data-phone-mode") === state.phoneMode;
      modeBtns[j].setAttribute("aria-pressed", activeMode ? "true" : "false");
    }

    if (state.phoneMode === "calendar") {
      var box = el("div", "phone-calendar-box");
      var head = el("div", "cal-head");
      head.appendChild(el("span", "", tr("phone.monthTitle", "Listopad")));
      head.appendChild(el("span", "tabular", "2026"));
      box.appendChild(head);

      var grid = el("div", "cal-grid");
      var dows = ["Pn", "Wt", "Sr", "Cz", "Pt", "So", "Nd"];
      for (var d = 0; d < dows.length; d += 1) {
        grid.appendChild(el("span", "cal-dow", dows[d]));
      }
      var days = [
        { num: 23, type: "muted" },
        { num: 24, type: "normal" },
        { num: 25, type: "normal" },
        { num: 26, type: "normal" },
        { num: 27, type: state.phoneLoc === "wroclaw" ? "normal" : "next" },
        { num: 28, type: "normal" },
        { num: 29, type: state.phoneLoc === "home" ? "normal" : "later" }
      ];
      for (var c = 0; c < days.length; c += 1) {
        var cls = "cal-cell tabular";
        if (days[c].type === "muted") {
          cls += " is-muted";
        } else if (days[c].type === "next") {
          cls += " is-pickup-next";
        } else if (days[c].type === "later") {
          cls += " is-pickup-later";
        }
        grid.appendChild(el("span", cls, String(days[c].num)));
      }
      box.appendChild(grid);

      var legend = el("div", "cal-legend");
      if (state.phoneLoc !== "wroclaw") {
        var nextItem = el("span", "cal-legend-item");
        nextItem.appendChild(el("span", "cal-swatch is-next"));
        nextItem.appendChild(document.createTextNode(tr("phone.calLegendNext", "Jutro · Dom")));
        legend.appendChild(nextItem);
      }
      if (state.phoneLoc !== "home") {
        var laterItem = el("span", "cal-legend-item");
        laterItem.appendChild(el("span", "cal-swatch is-later"));
        laterItem.appendChild(document.createTextNode(tr("phone.calLegendLater", "Za 3 dni · Wrocław")));
        legend.appendChild(laterItem);
      }
      box.appendChild(legend);
      body.appendChild(box);
      return;
    }

    var cards = [];
    if (state.phoneLoc === "all" || state.phoneLoc === "home") {
      cards.push({
        name: tr("phone.homeLabel", "Dom"),
        nearest: true,
        badge: tr("phone.tomorrow", "Jutro"),
        urgent: true,
        meta: tr("phone.homeMeta", "Długa 1, Gdańsk · Czw, 27 lis · 07:00"),
        fractions: ["mt", "op"]
      });
    }
    if (state.phoneLoc === "all" || state.phoneLoc === "wroclaw") {
      cards.push({
        name: tr("phone.wroclawLabel", "Wrocław"),
        nearest: state.phoneLoc === "wroclaw",
        badge: tr("phone.inThreeDays", "Za 3 dni"),
        urgent: false,
        meta: tr("phone.wroclawMeta", "Świdnicka 12, Wrocław · Sob, 29 lis"),
        fractions: ["bk", "os"]
      });
    }

    for (var idx = 0; idx < cards.length; idx += 1) {
      var item = cards[idx];
      var card = el("div", "pickup-card");
      var cardHead = el("div", "pickup-card-head");
      var titleWrap = el("div", "pickup-title-wrap");
      titleWrap.appendChild(el("span", "pickup-name", item.name));
      if (item.nearest) {
        titleWrap.appendChild(el("span", "pickup-near-tag", tr("phone.nearestBadge", "Najbliżej")));
      }
      cardHead.appendChild(titleWrap);
      cardHead.appendChild(el("span", "pickup-day-pill " + (item.urgent ? "is-urgent" : "is-soon"), item.badge));
      card.appendChild(cardHead);
      card.appendChild(el("div", "pickup-meta tabular", item.meta));

      var fracRow = el("div", "fraction-row");
      for (var f = 0; f < item.fractions.length; f += 1) {
        fracRow.appendChild(renderFractionPill(item.fractions[f]));
      }
      card.appendChild(fracRow);
      body.appendChild(card);
    }
  }

  function bindPhonePreview() {
    var alertBtn = document.getElementById("phone-alert-toggle");
    if (alertBtn) {
      alertBtn.addEventListener("click", function () {
        state.phoneAlertOpen = !state.phoneAlertOpen;
        renderPhonePreview();
      });
    }

    var locBtns = document.querySelectorAll("[data-phone-loc]");
    for (var i = 0; i < locBtns.length; i += 1) {
      locBtns[i].addEventListener("click", function (ev) {
        state.phoneLoc = ev.currentTarget.getAttribute("data-phone-loc") || "all";
        renderPhonePreview();
      });
    }

    var modeBtns = document.querySelectorAll("[data-phone-mode]");
    for (var j = 0; j < modeBtns.length; j += 1) {
      modeBtns[j].addEventListener("click", function (ev) {
        state.phoneMode = ev.currentTarget.getAttribute("data-phone-mode") || "list";
        renderPhonePreview();
      });
    }
  }

  /* 3. Custom Cinema Video Player */

  function formatTime(sec) {
    if (!Number.isFinite(sec) || sec < 0) {
      return "0:00";
    }
    var m = Math.floor(sec / 60);
    var s = Math.floor(sec % 60);
    return m + ":" + (s < 10 ? "0" : "") + s;
  }

  function initVideoPlayer() {
    var video = document.getElementById("demo-video");
    var centerBtn = document.getElementById("demo-center-play");
    var toggleBtn = document.getElementById("demo-toggle-play");
    var muteBtn = document.getElementById("demo-toggle-mute");
    var fullBtn = document.getElementById("demo-fullscreen");
    var scrubber = document.getElementById("demo-scrubber");
    var timeDisplay = document.getElementById("demo-time");
    var stage = document.getElementById("demo-video-stage");

    if (!video || !toggleBtn || !scrubber || !timeDisplay) {
      return;
    }

    function updateUi() {
      var playing = !video.paused && !video.ended;
      if (centerBtn) {
        centerBtn.classList.toggle("is-hidden", playing);
        centerBtn.setAttribute(
          "aria-label",
          playing ? tr("demo.pauseAria", "Wstrzymaj") : tr("demo.playAria", "Odtwórz")
        );
      }
      toggleBtn.setAttribute(
        "aria-label",
        playing ? tr("demo.pauseAria", "Wstrzymaj") : tr("demo.playAria", "Odtwórz")
      );
      toggleBtn.classList.toggle("is-playing", playing);

      if (muteBtn) {
        muteBtn.setAttribute(
          "aria-label",
          video.muted ? tr("demo.unmuteAria", "Włącz dźwięk") : tr("demo.muteAria", "Wycisz dźwięk")
        );
        muteBtn.classList.toggle("is-muted", video.muted);
      }

      var dur = video.duration || 22;
      var cur = video.currentTime || 0;
      timeDisplay.textContent = formatTime(cur) + " / " + formatTime(dur);
      if (dur > 0) {
        var pct = Math.min(100, Math.max(0, (cur / dur) * 100));
        scrubber.value = String(Math.round((pct / 100) * 1000));
        scrubber.style.setProperty("--scrub-pct", pct.toFixed(2) + "%");
      }
    }

    function togglePlay() {
      if (video.paused || video.ended) {
        var playResult = video.play();
        if (playResult && typeof playResult.catch === "function") {
          playResult.catch(function () {});
        }
      } else {
        video.pause();
      }
    }

    if (centerBtn) {
      centerBtn.addEventListener("click", togglePlay);
    }
    toggleBtn.addEventListener("click", togglePlay);
    video.addEventListener("click", togglePlay);

    if (muteBtn) {
      muteBtn.addEventListener("click", function () {
        video.muted = !video.muted;
        updateUi();
      });
    }

    if (fullBtn && stage) {
      fullBtn.addEventListener("click", function () {
        if (document.fullscreenElement) {
          document.exitFullscreen().catch(function () {});
        } else if (stage.requestFullscreen) {
          stage.requestFullscreen().catch(function () {});
        }
      });
    }

    scrubber.addEventListener("input", function () {
      var dur = video.duration || 0;
      var pct = Math.min(100, Math.max(0, Number(scrubber.value) / 10));
      scrubber.style.setProperty("--scrub-pct", pct.toFixed(2) + "%");
      if (dur > 0) {
        video.currentTime = (Number(scrubber.value) / 1000) * dur;
      }
    });

    var frame = video.closest(".demo-frame");
    if (frame) {
      frame.addEventListener("keydown", function (ev) {
        var target = ev.target;
        var isRange = target === scrubber;
        if (ev.key === "m" || ev.key === "M") {
          ev.preventDefault();
          video.muted = !video.muted;
          updateUi();
        } else if ((ev.key === "f" || ev.key === "F") && fullBtn) {
          ev.preventDefault();
          fullBtn.click();
        } else if ((ev.key === "k" || ev.key === "K") || (ev.key === " " && target === stage)) {
          ev.preventDefault();
          togglePlay();
        } else if (!isRange && (ev.key === "ArrowLeft" || ev.key === "ArrowRight")) {
          var dur = video.duration || 0;
          if (dur > 0) {
            ev.preventDefault();
            var delta = ev.key === "ArrowRight" ? 5 : -5;
            video.currentTime = Math.min(dur, Math.max(0, (video.currentTime || 0) + delta));
          }
        }
      });
    }

    video.addEventListener("loadedmetadata", updateUi);
    video.addEventListener("timeupdate", updateUi);
    video.addEventListener("play", updateUi);
    video.addEventListener("pause", updateUi);
    video.addEventListener("ended", updateUi);
    updateUi();
  }

  /* 4. Interactive A4 Fridge-Print Customizer */

  function renderPdfPreview() {
    var paper = document.getElementById("pdf-paper");
    var headerMeta = document.getElementById("pdf-sheet-meta");
    var rowsEl = document.getElementById("pdf-rows");
    if (!paper || !headerMeta || !rowsEl) {
      return;
    }

    var ctrlBtns = document.querySelectorAll("[data-pdf-group]");
    for (var i = 0; i < ctrlBtns.length; i += 1) {
      var btn = ctrlBtns[i];
      var grp = btn.getAttribute("data-pdf-group");
      var val = btn.getAttribute("data-pdf-val");
      var active =
        (grp === "layout" && val === state.pdfLayout) ||
        (grp === "sort" && val === state.pdfSort) ||
        (grp === "scale" && val === state.pdfScale);
      btn.setAttribute("aria-pressed", active ? "true" : "false");
    }

    paper.classList.toggle("is-large", state.pdfScale === "large");
    headerMeta.textContent =
      state.pdfLayout === "combined"
        ? tr("pdf.sheetHeaderCombined", "Strona 1 z 1 · Dom i Wrocław razem")
        : tr("pdf.sheetHeaderSeparate", "Strona 1 z 2 · Dom · Długa 1, Gdańsk");

    var list = A4_ENTRIES.filter(function (entry) {
      return state.pdfLayout === "combined" ? true : entry.loc === "home";
    });

    list.sort(function (a, b) {
      if (state.pdfSort === "byFraction") {
        var fa = tr("seg.fractions." + a.fraction + ".name", a.fraction);
        var fb = tr("seg.fractions." + b.fraction + ".name", b.fraction);
        var cmp = fa.localeCompare(fb);
        return cmp !== 0 ? cmp : a.order - b.order;
      }
      return a.order - b.order;
    });

    var lang = currentLang();
    rowsEl.textContent = "";
    for (var r = 0; r < list.length; r += 1) {
      var entry = list[r];
      var row = el("div", "pdf-row");
      var dateCol = el("div", "pdf-row-date tabular", entry.date);
      dateCol.appendChild(el("span", "pdf-row-day", entry.day[lang] || entry.day.pl));
      row.appendChild(dateCol);

      var bodyCol = el("div", "pdf-row-body");
      if (state.pdfLayout === "combined") {
        var locLabel = entry.loc === "home" ? tr("phone.homeLabel", "Dom") : tr("phone.wroclawLabel", "Wrocław");
        bodyCol.appendChild(el("span", "pdf-row-loc", locLabel));
      }
      var tag = el("span", "pdf-row-tag", tr("seg.fractions." + entry.fraction + ".name", entry.fraction));
      bodyCol.appendChild(tag);
      row.appendChild(bodyCol);
      rowsEl.appendChild(row);
    }
  }

  function bindPdfCustomizer() {
    var ctrlBtns = document.querySelectorAll("[data-pdf-group]");
    for (var i = 0; i < ctrlBtns.length; i += 1) {
      ctrlBtns[i].addEventListener("click", function (ev) {
        var grp = ev.currentTarget.getAttribute("data-pdf-group");
        var val = ev.currentTarget.getAttribute("data-pdf-val");
        if (grp === "layout" && val) {
          state.pdfLayout = val;
        } else if (grp === "sort" && val) {
          state.pdfSort = val;
        } else if (grp === "scale" && val) {
          state.pdfScale = val;
        }
        renderPdfPreview();
      });
    }
  }

  /* 5. Interactive 5-Fraction Sorting Guide */

  function renderSegregation() {
    var panel = document.getElementById("seg-panel");
    var titleEl = document.getElementById("seg-panel-title");
    var containerEl = document.getElementById("seg-container-pill");
    var yesList = document.getElementById("seg-yes-list");
    var noList = document.getElementById("seg-no-list");

    if (!panel || !titleEl || !containerEl || !yesList || !noList) {
      return;
    }

    var key = state.activeFraction;
    var changed = key !== lastRenderedFraction;
    lastRenderedFraction = key;

    var tabs = document.querySelectorAll("[data-fraction]");
    for (var i = 0; i < tabs.length; i += 1) {
      var selected = tabs[i].getAttribute("data-fraction") === key;
      tabs[i].setAttribute("aria-selected", selected ? "true" : "false");
      tabs[i].setAttribute("tabindex", selected ? "0" : "-1");
    }

    if (changed) {
      panel.classList.remove("is-swapping");
      void panel.offsetWidth;
      panel.classList.add("is-swapping");
    }

    titleEl.textContent = tr("seg.fractions." + key + ".name", key);
    containerEl.className = "seg-container-pill tone-" + key;
    containerEl.textContent = tr("seg.fractions." + key + ".container", "");

    var putIn = tr("seg.fractions." + key + ".putIn", []);
    var doNotPutIn = tr("seg.fractions." + key + ".doNotPutIn", []);

    yesList.textContent = "";
    if (Array.isArray(putIn)) {
      for (var y = 0; y < putIn.length; y += 1) {
        var liYes = el("li");
        liYes.appendChild(el("span", "seg-mark is-yes", "✓"));
        liYes.appendChild(document.createTextNode(putIn[y]));
        yesList.appendChild(liYes);
      }
    }

    noList.textContent = "";
    if (Array.isArray(doNotPutIn)) {
      for (var n = 0; n < doNotPutIn.length; n += 1) {
        var liNo = el("li");
        liNo.appendChild(el("span", "seg-mark is-no", "✕"));
        liNo.appendChild(document.createTextNode(doNotPutIn[n]));
        noList.appendChild(liNo);
      }
    }
  }

  function bindSegregation() {
    var tabs = document.querySelectorAll("[data-fraction]");
    for (var i = 0; i < tabs.length; i += 1) {
      tabs[i].addEventListener("click", function (ev) {
        state.activeFraction = ev.currentTarget.getAttribute("data-fraction") || "mt";
        renderSegregation();
      });
    }
  }

  /* 6. Interactive City Coverage Explorer */

  function renderCities() {
    var resultsEl = document.getElementById("city-results");
    if (!resultsEl) {
      return;
    }

    var searchInput = document.getElementById("city-search");
    var clearBtn = document.getElementById("city-search-clear");
    if (clearBtn && searchInput) {
      clearBtn.hidden = !searchInput.value;
    }

    var filterBtns = document.querySelectorAll("[data-city-filter]");
    for (var i = 0; i < filterBtns.length; i += 1) {
      var active = filterBtns[i].getAttribute("data-city-filter") === state.cityFilter;
      filterBtns[i].setAttribute("aria-pressed", active ? "true" : "false");
    }

    var q = normalizeText(state.cityQuery);
    var filtered = CITIES_DATA.filter(function (city) {
      if (state.cityFilter === "active" && city.status !== "active") {
        return false;
      }
      if (state.cityFilter === "soon" && city.status !== "soon") {
        return false;
      }
      if (!q) {
        return true;
      }
      return (
        normalizeText(city.name).indexOf(q) !== -1 ||
        normalizeText(city.region).indexOf(q) !== -1
      );
    });

    resultsEl.textContent = "";
    if (filtered.length === 0) {
      var empty = el("div", "city-empty");
      empty.appendChild(el("h3", "", tr("cities.emptyTitle", "Nie widzisz tego miasta na krótkiej liście")));
      empty.appendChild(el("p", "", tr("cities.emptyBody", "Wpisz dokładny adres bezpośrednio w aplikacji.")));
      resultsEl.appendChild(empty);
      return;
    }

    var grid = el("div", "city-grid");
    for (var c = 0; c < filtered.length; c += 1) {
      var item = filtered[c];
      var card = el("div", "city-card");
      var left = el("div");
      left.appendChild(el("div", "city-name", item.name));
      left.appendChild(el("div", "city-provider", tr(item.providerKey, "") + " · " + item.region));
      card.appendChild(left);

      var badgeText =
        item.status === "active"
          ? tr("common.activeStatus", "Działa teraz")
          : tr("common.soonStatus", "Planowane");
      card.appendChild(
        el("span", "city-badge " + (item.status === "active" ? "is-active" : "is-soon"), badgeText)
      );
      grid.appendChild(card);
    }
    resultsEl.appendChild(grid);
  }

  function bindCities() {
    var searchInput = document.getElementById("city-search");
    var clearBtn = document.getElementById("city-search-clear");
    if (searchInput) {
      searchInput.addEventListener("input", function () {
        state.cityQuery = searchInput.value;
        renderCities();
      });
      searchInput.addEventListener("keydown", function (ev) {
        if (ev.key === "Escape" && searchInput.value) {
          ev.preventDefault();
          searchInput.value = "";
          state.cityQuery = "";
          renderCities();
        }
      });
    }

    if (clearBtn && searchInput) {
      clearBtn.addEventListener("click", function () {
        searchInput.value = "";
        state.cityQuery = "";
        renderCities();
        searchInput.focus();
      });
    }

    var filterBtns = document.querySelectorAll("[data-city-filter]");
    for (var i = 0; i < filterBtns.length; i += 1) {
      filterBtns[i].addEventListener("click", function (ev) {
        state.cityFilter = ev.currentTarget.getAttribute("data-city-filter") || "all";
        renderCities();
      });
    }
  }

  /* 7. FAQ, Mobile Menu, Keyboard Groups, Header Scroll-Spy & Reveal */

  function bindKeyboardGroup(containerSelector, itemSelector, options) {
    var containers = document.querySelectorAll(containerSelector);
    var opts = options || {};
    for (var c = 0; c < containers.length; c += 1) {
      containers[c].addEventListener("keydown", function (ev) {
        var isVertical = Boolean(opts.vertical);
        var prevKey = isVertical ? "ArrowUp" : "ArrowLeft";
        var nextKey = isVertical ? "ArrowDown" : "ArrowRight";
        if (
          ev.key !== prevKey &&
          ev.key !== nextKey &&
          ev.key !== "Home" &&
          ev.key !== "End"
        ) {
          return;
        }
        var items = Array.prototype.slice.call(ev.currentTarget.querySelectorAll(itemSelector));
        if (!items.length) {
          return;
        }
        var idx = items.indexOf(ev.target);
        if (idx === -1) {
          return;
        }
        ev.preventDefault();
        var nextIdx = idx;
        if (ev.key === nextKey) {
          nextIdx = (idx + 1) % items.length;
        } else if (ev.key === prevKey) {
          nextIdx = (idx - 1 + items.length) % items.length;
        } else if (ev.key === "Home") {
          nextIdx = 0;
        } else if (ev.key === "End") {
          nextIdx = items.length - 1;
        }
        items[nextIdx].focus();
        if (opts.activateOnFocus) {
          items[nextIdx].click();
        }
      });
    }
  }

  function bindKeyboardGroups() {
    bindKeyboardGroup(".lang-switch", ".lang-btn", { activateOnFocus: false });
    bindKeyboardGroup(".phone-loc-pills", ".loc-chip", { activateOnFocus: false });
    bindKeyboardGroup(".phone-mode-switch", ".mode-btn", { activateOnFocus: false });
    bindKeyboardGroup(".segmented-pair", ".seg-btn", { activateOnFocus: false });
    bindKeyboardGroup(".city-filter-pills", ".city-filter-btn", { activateOnFocus: false });
    bindKeyboardGroup(".seg-tabs", ".seg-tab", { activateOnFocus: true });
    bindKeyboardGroup(".faq-list", ".faq-trigger", { vertical: true, activateOnFocus: false });
  }

  function bindHeaderScrollSpy() {
    var header = document.querySelector(".site-header");
    var sectionIds = ["demo", "pdf", "segregacja", "miasta", "faq"];
    var navLinks = document.querySelectorAll('.main-nav a, .mobile-drawer a[href^="#"]');
    var sections = [];
    for (var i = 0; i < sectionIds.length; i += 1) {
      var sec = document.getElementById(sectionIds[i]);
      if (sec) {
        sections.push(sec);
      }
    }

    var scheduled = false;
    function updateHeaderAndSpy() {
      scheduled = false;
      var y = window.scrollY || window.pageYOffset || 0;
      if (header) {
        header.classList.toggle("is-scrolled", y > 12);
      }
      if (!sections.length || !navLinks.length) {
        return;
      }

      var activeId = "";
      if (y > 80) {
        var threshold = y + 190;
        for (var s = 0; s < sections.length; s += 1) {
          if (sections[s].offsetTop <= threshold) {
            activeId = sections[s].id;
          }
        }
      }

      for (var l = 0; l < navLinks.length; l += 1) {
        var href = navLinks[l].getAttribute("href");
        var isMatch = activeId !== "" && href === "#" + activeId;
        navLinks[l].classList.toggle("is-active", isMatch);
      }
    }

    function requestUpdate() {
      if (!scheduled) {
        scheduled = true;
        window.requestAnimationFrame(updateHeaderAndSpy);
      }
    }

    window.addEventListener("scroll", requestUpdate, { passive: true });
    window.addEventListener("resize", requestUpdate, { passive: true });
    updateHeaderAndSpy();
  }

  function bindFaq() {
    var triggers = document.querySelectorAll(".faq-trigger");
    for (var i = 0; i < triggers.length; i += 1) {
      triggers[i].addEventListener("click", function (ev) {
        var btn = ev.currentTarget;
        var expanded = btn.getAttribute("aria-expanded") === "true";
        var panelId = btn.getAttribute("aria-controls");
        var panel = panelId ? document.getElementById(panelId) : null;
        btn.setAttribute("aria-expanded", expanded ? "false" : "true");
        if (panel) {
          panel.classList.toggle("is-open", !expanded);
        }
      });
    }
  }

  function bindMobileMenu() {
    var toggle = document.getElementById("menu-toggle");
    var drawer = document.getElementById("mobile-drawer");
    if (!toggle || !drawer) {
      return;
    }

    var closeTimer = null;

    function openDrawer() {
      if (closeTimer) {
        clearTimeout(closeTimer);
        closeTimer = null;
      }
      drawer.hidden = false;
      document.body.classList.add("is-drawer-open");
      toggle.setAttribute("aria-expanded", "true");
      window.requestAnimationFrame(function () {
        drawer.classList.add("is-open");
      });
    }

    function closeDrawer(immediate) {
      if (closeTimer) {
        clearTimeout(closeTimer);
        closeTimer = null;
      }
      drawer.classList.remove("is-open");
      document.body.classList.remove("is-drawer-open");
      toggle.setAttribute("aria-expanded", "false");
      if (immediate) {
        drawer.hidden = true;
      } else {
        closeTimer = setTimeout(function () {
          drawer.hidden = true;
          closeTimer = null;
        }, 210);
      }
    }

    toggle.addEventListener("click", function () {
      if (drawer.hidden || !drawer.classList.contains("is-open")) {
        openDrawer();
      } else {
        closeDrawer(false);
      }
    });

    var links = drawer.querySelectorAll("a");
    for (var i = 0; i < links.length; i += 1) {
      links[i].addEventListener("click", function () {
        closeDrawer(true);
      });
    }

    document.addEventListener("keydown", function (ev) {
      if (ev.key === "Escape" && !drawer.hidden) {
        closeDrawer(false);
        toggle.focus();
      }
    });

    if (typeof window.matchMedia === "function") {
      var desktopQuery = window.matchMedia("(min-width: 861px)");
      var onMediaChange = function (e) {
        if (e.matches && !drawer.hidden) {
          closeDrawer(true);
        }
      };
      if (typeof desktopQuery.addEventListener === "function") {
        desktopQuery.addEventListener("change", onMediaChange);
      }
    }
  }

  function bindReveals() {
    var nodes = document.querySelectorAll("[data-reveal]");
    if (!nodes.length) {
      return;
    }
    var reduced =
      typeof window.matchMedia === "function" &&
      window.matchMedia("(prefers-reduced-motion: reduce)").matches;
    if (reduced || typeof IntersectionObserver !== "function") {
      return;
    }

    var observer = new IntersectionObserver(
      function (entries) {
        for (var i = 0; i < entries.length; i += 1) {
          if (entries[i].isIntersecting) {
            entries[i].target.setAttribute("data-reveal", "visible");
            observer.unobserve(entries[i].target);
          }
        }
      },
      { rootMargin: "0px 0px -8% 0px", threshold: 0.05 }
    );

    for (var n = 0; n < nodes.length; n += 1) {
      var rect = nodes[n].getBoundingClientRect();
      if (rect.top < window.innerHeight * 0.95) {
        nodes[n].setAttribute("data-reveal", "visible");
      } else {
        nodes[n].setAttribute("data-reveal", "pending");
        observer.observe(nodes[n]);
      }
    }
  }

  function renderAllInteractive() {
    renderPhonePreview();
    renderPdfPreview();
    renderSegregation();
    renderCities();
  }

  function init() {
    loadLatestRelease();
    bindPhonePreview();
    initVideoPlayer();
    bindPdfCustomizer();
    bindSegregation();
    bindCities();
    bindFaq();
    bindMobileMenu();
    bindKeyboardGroups();
    bindHeaderScrollSpy();
    bindReveals();
    renderAllInteractive();

    window.addEventListener("modpady:langchange", renderAllInteractive);
  }

  if (document.readyState === "loading") {
    document.addEventListener("DOMContentLoaded", init, { once: true });
  } else {
    init();
  }
})();
