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

  /* ---------- header state + scroll progress + hero parallax/tilt ---------- */
  var header = $("#header");
  var bar = $("#progress-bar");
  var heroVisual = $(".hero-visual");
  var heroCopy = $(".hero-copy");
  var aurora = $(".aurora");
  var showcase = $(".showcase");
  var showcaseProgress = $("#showcase-progress");
  var lastY = window.scrollY || 0;
  var scrollDown = 0, scrollUp = 0;
  var ticking = false;
  var tiltX = 0, tiltY = 0, targetTiltX = 0, targetTiltY = 0, tiltRaf = 0;

  function applyHero(y) {
    if (!heroVisual) return;
    if (reduced || window.innerWidth <= 980) {
      heroVisual.style.transform = "";
      if (heroCopy) { heroCopy.style.transform = ""; heroCopy.style.opacity = ""; }
      if (aurora) aurora.style.transform = "";
      return;
    }
    var vh = window.innerHeight;
    var py = Math.min(y, vh * 1.5);
    heroVisual.style.transform =
      "translate3d(0," + (py * 0.075).toFixed(1) + "px,0) perspective(1200px) rotateX(" +
      tiltX.toFixed(2) + "deg) rotateY(" + tiltY.toFixed(2) + "deg)";
    if (heroCopy) {
      heroCopy.style.transform = "translate3d(0," + (py * 0.045).toFixed(1) + "px,0)";
      heroCopy.style.opacity = clamp(1 - y / (vh * 1.05), 0.15, 1).toFixed(3);
    }
    if (aurora) aurora.style.transform = "translate3d(0," + (Math.min(y, vh * 1.6) * 0.16).toFixed(1) + "px,0)";
  }

  function onScrollFrame() {
    ticking = false;
    var y = window.scrollY || window.pageYOffset || 0;
    if (header) {
      header.classList.toggle("scrolled", y > 8);
      if (!reduced) {
        var menuOpen = nav && nav.classList.contains("open");
        if (menuOpen) {
          header.classList.remove("is-hidden"); scrollDown = 0; scrollUp = 0;
        } else {
          if (y > lastY) { scrollDown += y - lastY; scrollUp = 0; }
          else if (y < lastY) { scrollUp += lastY - y; scrollDown = 0; }
          if (y > 260 && scrollDown > 28) { header.classList.add("is-hidden"); scrollDown = 0; }
          if (y <= 220 || scrollUp > 14) { header.classList.remove("is-hidden"); scrollUp = 0; }
        }
      }
    }
    if (bar) {
      var max = document.documentElement.scrollHeight - window.innerHeight;
      bar.style.transform = "scaleX(" + (max > 0 ? clamp(y / max, 0, 1) : 0) + ")";
    }
    if (showcase && showcaseProgress && window.innerWidth > 980) {
      var rect = showcase.getBoundingClientRect();
      var top = rect.top + y;
      var total = showcase.offsetHeight - window.innerHeight;
      var p = total > 0 ? clamp((y - (top - 88)) / total, 0, 1) : 0;
      showcaseProgress.style.transform = "scaleX(" + p.toFixed(4) + ")";
    }
    if (navLinks && navSections && navSections.length) {
      var activeLink = null, edge = window.innerHeight * 0.45;
      for (var i = 0; i < navSections.length; i++) {
        if (navSections[i].getBoundingClientRect().top <= edge) activeLink = navLinks[i];
      }
      navLinks.forEach(function (a) { a.classList.toggle("active", a === activeLink); });
    }
    applyHero(y);
    lastY = y;
  }
  function requestScrollFrame() {
    if (!ticking) { ticking = true; window.requestAnimationFrame(onScrollFrame); }
  }
  window.addEventListener("scroll", requestScrollFrame, { passive: true });
  window.addEventListener("resize", requestScrollFrame, { passive: true });
  onScrollFrame();

  if (header) header.addEventListener("focusin", function () { header.classList.remove("is-hidden"); });

  // pointer-driven 3D tilt on the hero phone (desktop pointers only)
  if (heroVisual && !reduced && window.matchMedia("(hover: hover) and (pointer: fine)").matches) {
    var hero = $(".hero");
    function tiltLoop() {
      tiltRaf = 0;
      var dx = targetTiltX - tiltX, dy = targetTiltY - tiltY;
      tiltX += dx * 0.14; tiltY += dy * 0.14;
      if (Math.abs(dx) < 0.01 && Math.abs(dy) < 0.01) {
        tiltX = targetTiltX; tiltY = targetTiltY;
        applyHero(window.scrollY || 0);
        return;
      }
      applyHero(window.scrollY || 0);
      tiltRaf = window.requestAnimationFrame(tiltLoop);
    }
    if (hero) {
      hero.addEventListener("pointermove", function (e) {
        var r = hero.getBoundingClientRect();
        var nx = (e.clientX - r.left) / r.width - 0.5;
        var ny = (e.clientY - r.top) / r.height - 0.5;
        targetTiltY = clamp(nx * 9, -6, 6);
        targetTiltX = clamp(-ny * 7, -4.5, 4.5);
        if (!tiltRaf) tiltRaf = window.requestAnimationFrame(tiltLoop);
      }, { passive: true });
      hero.addEventListener("pointerleave", function () {
        targetTiltX = 0; targetTiltY = 0;
        if (!tiltRaf) tiltRaf = window.requestAnimationFrame(tiltLoop);
      });
    }
  }

  /* ---------- hero phone slideshow ---------- */
  var heroImgs = $$("#hero-phone img");
  if (heroImgs.length > 1 && !reduced) {
    var heroIdx = 0, heroTimer = null, heroInView = false;
    function heroNext() {
      heroImgs[heroIdx].classList.remove("is-active");
      heroIdx = (heroIdx + 1) % heroImgs.length;
      heroImgs[heroIdx].classList.add("is-active");
    }
    function startHero() {
      if (!heroTimer && heroInView && !document.hidden) heroTimer = window.setInterval(heroNext, 3400);
    }
    function stopHero() { if (heroTimer) { window.clearInterval(heroTimer); heroTimer = null; } }
    var heroSection = $(".hero");
    if ("IntersectionObserver" in window && heroSection) {
      new IntersectionObserver(function (entries) {
        heroInView = entries[0].isIntersecting;
        if (heroInView) startHero(); else stopHero();
      }, { threshold: 0.08 }).observe(heroSection);
    } else { heroInView = true; startHero(); }
    document.addEventListener("visibilitychange", function () { if (document.hidden) stopHero(); else startHero(); });
  }

  /* ---------- scroll-reactive marquee ---------- */
  var marquee = $(".marquee"), track = $(".marquee-track");
  if (marquee && track && !reduced) {
    var mx = 0, mHalf = 0, mPrevT = 0, mPrevY = window.scrollY || 0, mBoost = 0, mRaf = 0, mInView = true, mHover = false;
    function measureMarquee() { mHalf = track.scrollWidth / 2; }
    measureMarquee();
    window.addEventListener("resize", measureMarquee, { passive: true });
    if (document.fonts && document.fonts.ready) document.fonts.ready.then(measureMarquee).catch(function () {});
    function marqueeLoop(t) {
      mRaf = 0;
      if (!mInView) return;
      if (!mPrevT) mPrevT = t;
      var dt = Math.min((t - mPrevT) / 1000, 0.05);
      mPrevT = t;
      var y = window.scrollY || 0;
      var d = y - mPrevY; mPrevY = y;
      mBoost = clamp(mBoost + d * 14, -1400, 1400);
      var speed = 30 * (mHover ? 0.35 : 1) + mBoost;
      mBoost *= Math.pow(0.05, dt);
      mx -= speed * dt;
      if (mHalf > 0) mx = ((mx % mHalf) + mHalf) % mHalf - mHalf;
      track.style.transform = "translate3d(" + mx.toFixed(2) + "px,0,0)";
      mRaf = window.requestAnimationFrame(marqueeLoop);
    }
    if ("IntersectionObserver" in window) {
      new IntersectionObserver(function (entries) {
        mInView = entries[0].isIntersecting;
        mPrevT = 0; mPrevY = window.scrollY || 0;
        if (mInView && !mRaf) mRaf = window.requestAnimationFrame(marqueeLoop);
      }, { rootMargin: "80px" }).observe(marquee);
    } else { mRaf = window.requestAnimationFrame(marqueeLoop); }
    marquee.addEventListener("pointerenter", function () { mHover = true; });
    marquee.addEventListener("pointerleave", function () { mHover = false; });
  }

  /* ---------- mobile nav ---------- */
  var toggle = $(".nav-toggle"), nav = $("#nav");
  if (toggle && nav) {
    toggle.addEventListener("click", function () {
      var open = nav.classList.toggle("open");
      toggle.setAttribute("aria-expanded", open ? "true" : "false");
      if (open && header) header.classList.remove("is-hidden");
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
  if (navSections.length) requestScrollFrame();

  /* ---------- reveal on scroll (staggered, directional) ---------- */
  var revealEls = $$(".reveal");
  var heroReveals = $$(".hero .reveal");
  heroReveals.forEach(function (el, i) { el.style.setProperty("--delay", (i * 90) + "ms"); });
  var fCols = window.innerWidth <= 350 ? 1 : window.innerWidth <= 700 ? 2 : 3;
  $$(".feature-grid .reveal").forEach(function (el, i) {
    el.style.setProperty("--delay", ((i % fCols) * 85) + "ms");
  });
  $$(".steps .reveal").forEach(function (el, i) { el.style.setProperty("--delay", (i * 95) + "ms"); });
  $$(".gallery .shot-card").forEach(function (el, i) { el.style.setProperty("--i", String(i)); });
  $$(".feature svg path, .feature svg rect").forEach(function (p) { p.setAttribute("pathLength", "1"); });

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
  var phoneLg = $(".phone-lg");
  var activeStep = -1;
  function setStep(i) {
    if (i === activeStep) return;
    activeStep = i;
    shots.forEach(function (s, k) { s.classList.toggle("is-active", k === i); });
    dots.forEach(function (d, k) { d.classList.toggle("is-active", k === i); });
    steps.forEach(function (s, k) { s.classList.toggle("is-active", k === i); });
    if (phoneLg && !reduced) {
      phoneLg.classList.remove("swap");
      void phoneLg.offsetWidth;
      phoneLg.classList.add("swap");
    }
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
