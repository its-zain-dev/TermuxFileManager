/* CodeSkiff — site interactions + live GitHub data.
   No cookies, no trackers: one optional public GitHub API read. */
(function () {
  "use strict";

  var REPO = "its-zain-dev/TermuxFileManager";
  var API = "https://api.github.com/repos/" + REPO;
  var reduced = window.matchMedia("(prefers-reduced-motion: reduce)").matches;

  function $(s, r) { return (r || document).querySelector(s); }
  function $$(s, r) { return Array.prototype.slice.call((r || document).querySelectorAll(s)); }
  function setAll(sel, val) {
    if (val == null || val === "") return;
    $$(sel).forEach(function (el) {
      if (el.hasAttribute("data-counter")) updateCounterTarget(el, val);
      else el.textContent = val;
    });
  }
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

  /* ---------- hero phone: desktop video loop + image slideshow fallback ---------- */
  var heroImgs = $$("#hero-phone img");
  var heroPhone = $("#hero-phone");
  var heroVideo = $("#hero-video");
  var heroSection = $(".hero");
  var heroIdx = 0, heroTimer = null, heroInView = false, heroVideoOn = false, heroVideoReady = false;
  var heroSourcesTotal = 0, heroSourcesFailed = 0;

  function heroNext() {
    if (!heroImgs.length) return;
    heroImgs[heroIdx].classList.remove("is-active");
    heroIdx = (heroIdx + 1) % heroImgs.length;
    heroImgs[heroIdx].classList.add("is-active");
  }
  function startHero() {
    if (heroPhone.hidden || heroVideoOn || reduced || heroTimer || !heroInView || document.hidden || heroImgs.length < 2) return;
    heroTimer = window.setInterval(heroNext, 3400);
  }
  function stopHero() { if (heroTimer) { window.clearInterval(heroTimer); heroTimer = null; } }
  function videoEligible() {
    return !!heroVideo && !reduced && window.innerWidth > 980 &&
      (!window.matchMedia || window.matchMedia("(prefers-reduced-motion: no-preference)").matches);
  }
  function fallbackHeroVideo() {
    heroVideoOn = false; heroVideoReady = false;
    heroSourcesTotal = 0; heroSourcesFailed = 0;
    if (heroPhone) heroPhone.classList.remove("video-on");
    if (heroVideo && heroVideo.parentNode) heroVideo.parentNode.removeChild(heroVideo);
    heroVideo = null;
    startHero();
  }
  function addHeroSource(src, type) {
    var source = document.createElement("source");
    source.src = src; source.type = type;
    heroSourcesTotal += 1;
    source.addEventListener("error", function () {
      if (!heroVideo) return;
      heroSourcesFailed += 1;
      if (heroSourcesFailed >= heroSourcesTotal) fallbackHeroVideo();
    });
    heroVideo.appendChild(source);
  }
  function playHeroVideo() {
    if (!videoEligible() || heroVideoOn || !heroInView || document.hidden) return;
    if (heroVideoReady) {
      if (heroVideo.paused) {
        var again = heroVideo.play();
        if (again && again.catch) again.catch(function () {});
      }
      return;
    }
    heroVideoReady = true;
    heroSourcesTotal = 0; heroSourcesFailed = 0;
    heroVideo.muted = true;
    if (heroVideo.canPlayType('video/webm; codecs="vp9"')) addHeroSource("assets/hero-loop.webm", "video/webm");
    addHeroSource("assets/hero-loop.mp4", "video/mp4");
    heroVideo.hidden = false;
    heroVideo.load();
    var p = heroVideo.play();
    if (p && p.catch) p.catch(function (err) {
      if (err && err.name === "AbortError") return;
      fallbackHeroVideo();
    });
  }
  function onHeroVisibility() {
    if (!heroInView || document.hidden || heroPhone.hidden) {
      stopHero();
      if (heroVideo && !heroVideo.paused) heroVideo.pause();
      return;
    }
    if (videoEligible()) playHeroVideo();
    if (!heroVideoOn) startHero();
    else if (heroVideo && heroVideo.paused) {
      var back = heroVideo.play();
      if (back && back.catch) back.catch(function () {});
    }
  }
  if (heroVideo) {
    heroVideo.addEventListener("playing", function () {
      if (!heroVideo) return;
      heroVideoOn = true;
      stopHero();
      if (heroPhone) heroPhone.classList.add("video-on");
    });
    heroVideo.addEventListener("error", function () { fallbackHeroVideo(); });
  }
  var tourButtons = $$(".tour-controls button");
  tourButtons.forEach(function (button) {
    button.addEventListener("click", function () {
      tourButtons.forEach(function (choice) {
        var selected = choice === button;
        choice.setAttribute("aria-pressed", String(selected));
        document.getElementById(choice.getAttribute("aria-controls")).hidden = !selected;
      });
      onHeroVisibility();
    });
  });
  if (heroImgs.length > 1 || heroVideo) {
    if ("IntersectionObserver" in window && heroSection) {
      new IntersectionObserver(function (entries) {
        heroInView = entries[0].isIntersecting;
        onHeroVisibility();
      }, { threshold: 0.08 }).observe(heroSection);
    } else { heroInView = true; onHeroVisibility(); }
    document.addEventListener("visibilitychange", onHeroVisibility);
    window.addEventListener("resize", function () {
      if ((heroVideoOn || heroVideoReady) && !videoEligible()) fallbackHeroVideo();
      else onHeroVisibility();
    }, { passive: true });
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
  function counterNum(el) { return parseInt(String(el.textContent).replace(/[^0-9]/g, ""), 10) || 0; }
  function runCounter(el, from, to, dur) {
    if (reduced) { el.textContent = String(to); el._counterDone = true; return; }
    el._counterToken = (el._counterToken || 0) + 1;
    var token = el._counterToken, start = null;
    el._counterDone = false;
    function tick(t) {
      if (el._counterToken !== token) return;
      if (start === null) start = t;
      var p = clamp((t - start) / dur, 0, 1);
      var eased = 1 - Math.pow(1 - p, 3);
      el.textContent = String(Math.round(from + (to - from) * eased));
      if (p < 1) window.requestAnimationFrame(tick);
      else { el._counterDone = true; el.textContent = String(to); }
    }
    window.requestAnimationFrame(tick);
  }
  function animateCounter(el) {
    var target = el._counterTarget != null ? el._counterTarget : counterNum(el);
    el._counterTarget = target;
    el._counterStarted = true;
    if (reduced || target === 0) { el.textContent = String(target); el._counterDone = true; return; }
    runCounter(el, 0, target, 1100);
  }
  function updateCounterTarget(el, value) {
    var target = parseInt(String(value).replace(/[^0-9]/g, ""), 10) || 0;
    el._counterTarget = target;
    if (!el._counterStarted) { el.textContent = String(target); return; }
    var current = counterNum(el);
    if (el._counterDone && current === target) return;
    runCounter(el, current, target, el._counterDone ? 520 : 700);
  }
  var counters = $$("[data-counter]");
  if ("IntersectionObserver" in window) {
    var counterObs = new IntersectionObserver(function (entries) {
      entries.forEach(function (en) {
        if (en.isIntersecting) { animateCounter(en.target); counterObs.unobserve(en.target); }
      });
    }, { threshold: 0.5 });
    counters.forEach(function (el) { counterObs.observe(el); });
  } else {
    counters.forEach(function (el) { animateCounter(el); });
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

  /* ---------- lightbox: prev/next, keyboard, swipe, focus trap, inert background ---------- */
  var lightbox = $("#lightbox"), lbImg = $("#lightbox-img"), lastFocus = null;
  var lbCaption = $("#lightbox-caption"), lbCount = $("#lightbox-count");
  var lbPrev = $("#lightbox-prev"), lbNext = $("#lightbox-next");
  var lbClose = lightbox ? $(".lightbox-close", lightbox) : null;
  var lbIndex = 0, lbDownX = 0, lbDownY = 0, lbTracking = false;

  var lbItems = $$("[data-lightbox]").map(function (btn) {
    var im = $("img", btn);
    return {
      src: btn.getAttribute("data-lightbox"),
      caption: btn.getAttribute("data-caption") || "CodeSkiff screenshot",
      alt: im ? im.getAttribute("alt") || "" : ""
    };
  });

  function lbFocusables() {
    return [lbClose, lbPrev, lbNext].filter(function (el) {
      return el && !el.hidden && el.getClientRects().length > 0;
    });
  }
  function setBackgroundInert(on) {
    if (!lightbox) return;
    Array.prototype.forEach.call(document.body.children, function (el) {
      if (el === lightbox) return;
      if (on) el.setAttribute("inert", "");
      else el.removeAttribute("inert");
    });
  }
  function showSlide(i, animate) {
    if (!lightbox || !lbItems.length) return;
    lbIndex = ((i % lbItems.length) + lbItems.length) % lbItems.length;
    var item = lbItems[lbIndex];
    lbImg.src = item.src;
    lbImg.alt = item.alt || item.caption;
    if (lbCaption) lbCaption.textContent = item.caption;
    if (lbCount) lbCount.textContent = (lbIndex + 1) + " / " + lbItems.length;
    if (animate) {
      lbImg.classList.remove("swap");
      void lbImg.offsetWidth;
      lbImg.classList.add("swap");
    }
    [lbIndex + 1, lbIndex - 1].forEach(function (k) {
      var neighbor = lbItems[(k + lbItems.length) % lbItems.length];
      if (neighbor) { var pre = new Image(); pre.src = neighbor.src; }
    });
  }
  function openLightbox(i) {
    if (!lightbox || !lbItems.length) return;
    lastFocus = document.activeElement;
    lightbox.hidden = false;
    document.body.style.overflow = "hidden";
    setBackgroundInert(true);
    lbImg.classList.remove("swap");
    showSlide(i, false);
    if (lbClose) lbClose.focus();
  }
  function closeLightbox() {
    if (!lightbox || lightbox.hidden) return;
    lightbox.hidden = true;
    lbImg.removeAttribute("src");
    lbImg.classList.remove("swap");
    document.body.style.overflow = "";
    setBackgroundInert(false);
    if (lastFocus && typeof lastFocus.focus === "function") lastFocus.focus();
  }
  $$("[data-lightbox]").forEach(function (btn, i) {
    btn.addEventListener("click", function () { openLightbox(i); });
  });
  if (lightbox) {
    if (lbItems.length < 2) {
      if (lbPrev) lbPrev.hidden = true;
      if (lbNext) lbNext.hidden = true;
    }
    if (lbClose) lbClose.addEventListener("click", closeLightbox);
    if (lbPrev) lbPrev.addEventListener("click", function () { showSlide(lbIndex - 1, true); });
    if (lbNext) lbNext.addEventListener("click", function () { showSlide(lbIndex + 1, true); });
    lightbox.addEventListener("click", function (e) { if (e.target === lightbox) closeLightbox(); });
    lightbox.addEventListener("pointerdown", function (e) {
      if (e.target.closest("button")) return;
      lbTracking = true; lbDownX = e.clientX; lbDownY = e.clientY;
    });
    lightbox.addEventListener("pointerup", function (e) {
      if (!lbTracking) return;
      lbTracking = false;
      var dx = e.clientX - lbDownX, dy = e.clientY - lbDownY;
      if (Math.abs(dx) > 44 && Math.abs(dx) > Math.abs(dy) * 1.2) showSlide(lbIndex + (dx < 0 ? 1 : -1), true);
    });
    lightbox.addEventListener("pointercancel", function () { lbTracking = false; });
    lightbox.addEventListener("keydown", function (e) {
      if (e.key !== "Tab") return;
      var f = lbFocusables();
      if (!f.length) return;
      var first = f[0], last = f[f.length - 1], active = document.activeElement;
      if (e.shiftKey) {
        if (active === first || !lightbox.contains(active)) { e.preventDefault(); last.focus(); }
      } else if (active === last || !lightbox.contains(active)) {
        e.preventDefault(); first.focus();
      }
    });
    document.addEventListener("keydown", function (e) {
      if (!lightbox || lightbox.hidden) return;
      if (e.key === "Escape") { e.preventDefault(); closeLightbox(); }
      else if (e.key === "ArrowLeft") { e.preventDefault(); showSlide(lbIndex - 1, true); }
      else if (e.key === "ArrowRight") { e.preventDefault(); showSlide(lbIndex + 1, true); }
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

  /* ---------- live GitHub data (local snapshot first, public API only as fallback) ---------- */
  function fetchJSON(url, headers) {
    return fetch(url, { headers: headers || {} })
      .then(function (r) { if (!r.ok) throw new Error(String(r.status)); return r.json(); });
  }
  function fmtMB(bytes) { return bytes ? (Number(bytes) / 1048576).toFixed(1) + " MB" : ""; }
  function applyRepoData(data) {
    if (!data) return;
    if (data.stars != null) setAll('[data-gh="stars"]', String(data.stars));
    if (data.downloads != null) setAll("[data-apk-downloads]", String(data.downloads));
  }
  function applyReleaseData(data) {
    if (!data) return;
    if (data.version) setAll("[data-version]", String(data.version));
    // While the first CodeSkiff build is publishing, keep the releases link.
    // A previous snapshot may still refer to a legacy Termux File Manager APK.
    if (!/^CodeSkiff-v[\w.-]+-Android-signed\.apk$/.test(data.apk_name)) return;
    setAll("[data-apk-name]", data.apk_name);
    if (data.apk_size) {
      setAll("[data-apk-size]", fmtMB(data.apk_size));
      $("[data-apk-size]").hidden = false;
    }
    var digest = String(data.apk_sha256 || "").replace(/^sha256:/, "");
    if (/^[a-f0-9]{64}$/i.test(digest)) {
      setAll("[data-apk-sha]", digest);
      $("[data-apk-sha]").parentNode.hidden = false;
    }
    if (data.apk_url && data.apk_url.startsWith("https://github.com/" + REPO + "/releases/download/") &&
        data.apk_url.endsWith("/" + data.apk_name)) setHrefAll("[data-download]", data.apk_url);
  }
  function applySnapshot(data) {
    if (!data || typeof data !== "object") throw new Error("bad snapshot");
    applyRepoData(data);
    applyReleaseData(data);
  }
  function fetchLiveFallback() {
    var ghHeaders = { "Accept": "application/vnd.github+json" };
    fetchJSON(API, ghHeaders).then(function (repo) {
      applyRepoData({ stars: repo.stargazers_count });
    }).catch(function () { /* keep static fallbacks */ });
    fetchJSON(API + "/releases/latest", ghHeaders).then(function (rel) {
      var assets = rel.assets || [];
      var apk = assets.filter(function (a) { return /\.apk$/i.test(a.name); })[0];
      var downloads = assets.reduce(function (sum, a) { return sum + (a.download_count || 0); }, 0);
      var m = String(rel.tag_name || "").match(/(\d+\.\d+\.\d+)/);
      applyRepoData({ downloads: downloads });
      if (m) setAll("[data-version]", "v" + m[1]);
      if (apk) {
        applyReleaseData({
          apk_name: apk.name,
          apk_size: apk.size,
          apk_url: apk.browser_download_url,
          apk_sha256: apk.digest ? String(apk.digest).replace(/^sha256:/, "") : null
        });
      }
    }).catch(function () { /* keep static fallbacks */ });
  }
  fetchJSON("assets/github-data.json").then(applySnapshot).catch(fetchLiveFallback);
})();
