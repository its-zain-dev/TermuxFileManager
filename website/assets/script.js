/* Termux File Manager — site interactions + live GitHub data.
   No cookies, no trackers: one optional public GitHub API read. */
(function () {
  "use strict";

  var REPO = "its-zain-dev/TermuxFileManager";
  var API = "https://api.github.com/repos/" + REPO;
  var reduced = window.matchMedia("(prefers-reduced-motion: reduce)").matches;

  function $(s, r) { return (r || document).querySelector(s); }
  function $$(s, r) { return Array.prototype.slice.call((r || document).querySelectorAll(s)); }
  function setAll(sel, val) { if (val == null || val === "") return; $$(sel).forEach(function (el) { el.textContent = val; }); }
  function setHrefAll(sel, href) { if (!href) return; $$(sel).forEach(function (el) { el.setAttribute("href", href); }); }
  function clamp(v, a, b) { return Math.min(b, Math.max(a, v)); }

  /* ---------- year ---------- */
  var year = $("#year");
  if (year) year.textContent = String(new Date().getFullYear());

  /* ---------- header state + scroll progress + hero parallax ---------- */
  var header = $("#header");
  var bar = $("#progress-bar");
  var heroVisual = $(".hero-visual");
  var aurora = $(".aurora");
  var ticking = false;

  function onScrollFrame() {
    ticking = false;
    var y = window.scrollY || window.pageYOffset || 0;
    if (header) header.classList.toggle("scrolled", y > 8);
    if (bar) {
      var max = document.documentElement.scrollHeight - window.innerHeight;
      bar.style.transform = "scaleX(" + (max > 0 ? clamp(y / max, 0, 1) : 0) + ")";
    }
    if (!reduced && y < window.innerHeight * 1.3) {
      if (heroVisual && window.innerWidth > 980) {
        heroVisual.style.transform = "translate3d(0," + (y * 0.07).toFixed(1) + "px,0)";
      }
      if (aurora) aurora.style.transform = "translate3d(0," + (y * 0.16).toFixed(1) + "px,0)";
    }
  }
  function requestScrollFrame() {
    if (!ticking) { ticking = true; window.requestAnimationFrame(onScrollFrame); }
  }
  window.addEventListener("scroll", requestScrollFrame, { passive: true });
  window.addEventListener("resize", requestScrollFrame, { passive: true });
  onScrollFrame();

  /* ---------- mobile nav ---------- */
  var toggle = $(".nav-toggle"), nav = $("#nav");
  if (toggle && nav) {
    toggle.addEventListener("click", function () {
      var open = nav.classList.toggle("open");
      toggle.setAttribute("aria-expanded", open ? "true" : "false");
    });
    nav.addEventListener("click", function (e) {
      if (e.target.closest("a")) { nav.classList.remove("open"); toggle.setAttribute("aria-expanded", "false"); }
    });
    document.addEventListener("keydown", function (e) {
      if (e.key === "Escape" && nav.classList.contains("open")) {
        nav.classList.remove("open"); toggle.setAttribute("aria-expanded", "false"); toggle.focus();
      }
    });
  }

  /* ---------- active nav link ---------- */
  var navLinks = $$('.site-nav a[href^="#"]');
  var navSections = navLinks.map(function (a) { return document.getElementById(a.getAttribute("href").slice(1)); }).filter(Boolean);
  if ("IntersectionObserver" in window && navSections.length) {
    var navObs = new IntersectionObserver(function (entries) {
      entries.forEach(function (en) {
        if (!en.isIntersecting) return;
        navLinks.forEach(function (a) {
          a.classList.toggle("active", a.getAttribute("href") === "#" + en.target.id);
        });
      });
    }, { rootMargin: "-42% 0px -52% 0px" });
    navSections.forEach(function (s) { navObs.observe(s); });
  }

  /* ---------- reveal on scroll (staggered) ---------- */
  var revealEls = $$(".reveal");
  var heroReveals = $$(".hero .reveal");
  heroReveals.forEach(function (el, i) { el.style.setProperty("--delay", (i * 90) + "ms"); });
  $$(".feature-grid .reveal").forEach(function (el, i) {
    if (window.innerWidth > 700) el.style.setProperty("--delay", ((i % 3) * 80) + "ms");
  });

  if ("IntersectionObserver" in window && !reduced) {
    var revealObs = new IntersectionObserver(function (entries) {
      entries.forEach(function (en) {
        if (en.isIntersecting) { en.target.classList.add("is-visible"); revealObs.unobserve(en.target); }
      });
    }, { threshold: 0.12, rootMargin: "0px 0px -6% 0px" });
    revealEls.forEach(function (el) { revealObs.observe(el); });
  } else {
    revealEls.forEach(function (el) { el.classList.add("is-visible"); });
  }

  /* ---------- animated counters ---------- */
  function animateCounter(el) {
    var target = parseInt(String(el.textContent).replace(/[^0-9]/g, ""), 10) || 0;
    if (reduced || target === 0) { el.textContent = String(target); return; }
    var start = null, dur = 1100;
    function tick(t) {
      if (start === null) start = t;
      var p = clamp((t - start) / dur, 0, 1);
      var eased = 1 - Math.pow(1 - p, 3);
      el.textContent = String(Math.round(target * eased));
      if (p < 1) window.requestAnimationFrame(tick);
    }
    window.requestAnimationFrame(tick);
  }
  var counters = $$("[data-counter]");
  if ("IntersectionObserver" in window) {
    var counterObs = new IntersectionObserver(function (entries) {
      entries.forEach(function (en) {
        if (en.isIntersecting) { animateCounter(en.target); counterObs.unobserve(en.target); }
      });
    }, { threshold: 0.5 });
    counters.forEach(function (el) { counterObs.observe(el); });
  }

  /* ---------- sticky showcase steps ---------- */
  var steps = $$(".step");
  var shots = $$(".showcase-media .shot");
  var dots = $$("#showcase-dots button");
  function setStep(i) {
    shots.forEach(function (s, k) { s.classList.toggle("is-active", k === i); });
    dots.forEach(function (d, k) { d.classList.toggle("is-active", k === i); });
    steps.forEach(function (s, k) { s.classList.toggle("is-active", k === i); });
  }
  if (steps.length) {
    setStep(0);
    if ("IntersectionObserver" in window) {
      var stepObs = new IntersectionObserver(function (entries) {
        entries.forEach(function (en) {
          if (en.isIntersecting) setStep(parseInt(en.target.getAttribute("data-step"), 10) || 0);
        });
      }, { rootMargin: "-45% 0px -45% 0px", threshold: 0 });
      steps.forEach(function (s) { stepObs.observe(s); });
    }
    dots.forEach(function (d, i) {
      d.addEventListener("click", function () {
        if (steps[i]) steps[i].scrollIntoView({ behavior: reduced ? "auto" : "smooth", block: "center" });
      });
    });
  }

  /* ---------- screenshot gallery: arrows, keys, drag ---------- */
  var gallery = $("#gallery");
  if (gallery) {
    function galleryStep() {
      var card = $(".shot-card", gallery);
      return card ? card.getBoundingClientRect().width + 18 : 260;
    }
    var prev = $("#gallery-prev"), next = $("#gallery-next");
    if (prev) prev.addEventListener("click", function () { gallery.scrollBy({ left: -galleryStep(), behavior: reduced ? "auto" : "smooth" }); });
    if (next) next.addEventListener("click", function () { gallery.scrollBy({ left: galleryStep(), behavior: reduced ? "auto" : "smooth" }); });

    var down = false, moved = false, startX = 0, startLeft = 0;
    gallery.addEventListener("pointerdown", function (e) {
      if (e.pointerType === "mouse" && e.button !== 0) return;
      down = true; moved = false; startX = e.clientX; startLeft = gallery.scrollLeft;
    });
    window.addEventListener("pointermove", function (e) {
      if (!down) return;
      var dx = e.clientX - startX;
      if (Math.abs(dx) > 6) { moved = true; gallery.classList.add("is-dragging"); }
      if (moved) gallery.scrollLeft = startLeft - dx;
    });
    window.addEventListener("pointerup", function () {
      if (!down) return;
      down = false;
      gallery.classList.remove("is-dragging");
      window.setTimeout(function () { moved = false; }, 0);
    });
    window.addEventListener("pointercancel", function () { down = false; gallery.classList.remove("is-dragging"); });
    gallery.addEventListener("click", function (e) {
      if (!moved) return;
      e.preventDefault(); e.stopPropagation();
    }, true);
  }

  /* ---------- lightbox ---------- */
  var lightbox = $("#lightbox"), lbImg = $("#lightbox-img"), lastFocus = null;
  function openLightbox(src, alt) {
    lastFocus = document.activeElement;
    lbImg.src = src; lbImg.alt = alt || "";
    lightbox.hidden = false;
    document.body.style.overflow = "hidden";
    $(".lightbox-close", lightbox).focus();
  }
  function closeLightbox() {
    lightbox.hidden = true; lbImg.src = ""; document.body.style.overflow = "";
    if (lastFocus) lastFocus.focus();
  }
  $$("[data-lightbox]").forEach(function (btn) {
    btn.addEventListener("click", function () {
      openLightbox(btn.getAttribute("data-lightbox"), btn.getAttribute("data-caption") || "Termux File Manager screenshot");
    });
  });
  if (lightbox) {
    $(".lightbox-close", lightbox).addEventListener("click", closeLightbox);
    lightbox.addEventListener("click", function (e) { if (e.target === lightbox) closeLightbox(); });
    document.addEventListener("keydown", function (e) {
      if (!lightbox.hidden && e.key === "Escape") closeLightbox();
    });
  }

  /* ---------- copy button ---------- */
  $$("[data-copy-target]").forEach(function (btn) {
    btn.addEventListener("click", function () {
      var target = document.getElementById(btn.getAttribute("data-copy-target"));
      if (!target) return;
      var text = target.innerText;
      function done() {
        var old = btn.textContent;
        btn.textContent = "Copied";
        window.setTimeout(function () { btn.textContent = old; }, 1600);
      }
      if (navigator.clipboard && navigator.clipboard.writeText) {
        navigator.clipboard.writeText(text).then(done, done);
      } else {
        var ta = document.createElement("textarea");
        ta.value = text; ta.style.position = "fixed"; ta.style.opacity = "0";
        document.body.appendChild(ta); ta.select();
        try { document.execCommand("copy"); } catch (err) { /* ignore */ }
        ta.remove(); done();
      }
    });
  });

  /* ---------- live GitHub data ---------- */
  function fetchJSON(url) {
    return fetch(url, { headers: { "Accept": "application/vnd.github+json" } })
      .then(function (r) { if (!r.ok) throw new Error(String(r.status)); return r.json(); });
  }
  function fmtMB(bytes) { return bytes ? (bytes / 1048576).toFixed(1) + " MB" : ""; }

  fetchJSON(API).then(function (repo) {
    setAll('[data-gh="stars"]', String(repo.stargazers_count));
  }).catch(function () { /* keep static fallbacks */ });

  fetchJSON(API + "/releases/latest").then(function (rel) {
    var assets = rel.assets || [];
    var apk = assets.filter(function (a) { return /\.apk$/i.test(a.name); })[0];
    var downloads = assets.reduce(function (sum, a) { return sum + (a.download_count || 0); }, 0);

    setAll("[data-apk-downloads]", String(downloads));
    var m = String(rel.tag_name || "").match(/(\d+\.\d+\.\d+)/);
    if (m) setAll("[data-version]", "v" + m[1]);
    if (apk) {
      setHrefAll("[data-download]", apk.browser_download_url);
      setAll("[data-apk-name]", apk.name);
      setAll("[data-apk-size]", fmtMB(apk.size));
      if (apk.digest) setAll("[data-apk-sha]", String(apk.digest).replace(/^sha256:/, ""));
    }
  }).catch(function () { /* keep static fallbacks */ });
})();
