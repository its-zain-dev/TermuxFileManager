/* Termux File Manager website — live GitHub data + small interactions.
   No trackers, no cookies: only public GitHub REST API reads. */
(function () {
  "use strict";

  var REPO = "its-zain-dev/TermuxFileManager";
  var API = "https://api.github.com/repos/" + REPO;

  function $(sel, root) { return (root || document).querySelector(sel); }
  function $$(sel, root) { return Array.prototype.slice.call((root || document).querySelectorAll(sel)); }

  /* ---------- footer year ---------- */
  var yearEl = $("[data-year]");
  if (yearEl) yearEl.textContent = String(new Date().getFullYear());

  /* ---------- mobile nav ---------- */
  var toggle = $(".nav-toggle"), nav = $("#site-nav");
  if (toggle && nav) {
    toggle.addEventListener("click", function () {
      var open = nav.classList.toggle("open");
      toggle.setAttribute("aria-expanded", open ? "true" : "false");
    });
    nav.addEventListener("click", function (e) {
      if (e.target.closest("a")) { nav.classList.remove("open"); toggle.setAttribute("aria-expanded", "false"); }
    });
  }

  /* ---------- scroll reveal (progressive enhancement) ---------- */
  var revealEls = $$(".reveal");
  if ("IntersectionObserver" in window && !window.matchMedia("(prefers-reduced-motion: reduce)").matches) {
    var io = new IntersectionObserver(function (entries) {
      entries.forEach(function (en) {
        if (en.isIntersecting) { en.target.classList.add("visible"); io.unobserve(en.target); }
      });
    }, { threshold: 0.08 });
    revealEls.forEach(function (el) { io.observe(el); });
  } else {
    revealEls.forEach(function (el) { el.classList.add("visible"); });
  }

  /* ---------- copy buttons ---------- */
  $$(".copy-btn").forEach(function (btn) {
    btn.addEventListener("click", function () {
      var target = document.getElementById(btn.getAttribute("data-copy-target"));
      if (!target) return;
      var text = target.innerText;
      function done() {
        var old = btn.textContent;
        btn.textContent = "Copied ✓"; btn.classList.add("copied");
        setTimeout(function () { btn.textContent = old; btn.classList.remove("copied"); }, 1800);
      }
      if (navigator.clipboard && navigator.clipboard.writeText) {
        navigator.clipboard.writeText(text).then(done, done);
      } else {
        var ta = document.createElement("textarea");
        ta.value = text; document.body.appendChild(ta); ta.select();
        try { document.execCommand("copy"); } catch (e) { /* noop */ }
        ta.remove(); done();
      }
    });
  });

  /* ---------- screenshot lightbox ---------- */
  var lightbox = $("#lightbox"), lbImg = $("#lightbox-img"), lbCap = $("#lightbox-caption");
  var shots = $$("[data-lightbox]");
  var current = 0, lastFocus = null;

  function openLightbox(i) {
    current = i; lastFocus = document.activeElement;
    updateLightbox();
    lightbox.hidden = false;
    document.body.style.overflow = "hidden";
    $(".lightbox-close", lightbox).focus();
  }
  function updateLightbox() {
    var btn = shots[current];
    lbImg.src = btn.getAttribute("data-lightbox");
    lbImg.alt = btn.getAttribute("data-caption") || "";
    lbCap.textContent = btn.getAttribute("data-caption") || "";
  }
  function closeLightbox() {
    lightbox.hidden = true;
    document.body.style.overflow = "";
    if (lastFocus) lastFocus.focus();
  }
  shots.forEach(function (btn, i) {
    btn.addEventListener("click", function () { openLightbox(i); });
  });
  if (lightbox) {
    $(".lightbox-close", lightbox).addEventListener("click", closeLightbox);
    $(".lightbox-nav.prev", lightbox).addEventListener("click", function () {
      current = (current - 1 + shots.length) % shots.length; updateLightbox();
    });
    $(".lightbox-nav.next", lightbox).addEventListener("click", function () {
      current = (current + 1) % shots.length; updateLightbox();
    });
    lightbox.addEventListener("click", function (e) { if (e.target === lightbox) closeLightbox(); });
    document.addEventListener("keydown", function (e) {
      if (lightbox.hidden) return;
      if (e.key === "Escape") closeLightbox();
      if (e.key === "ArrowLeft") { current = (current - 1 + shots.length) % shots.length; updateLightbox(); }
      if (e.key === "ArrowRight") { current = (current + 1) % shots.length; updateLightbox(); }
    });
  }

  /* ---------- live GitHub data (with static fallbacks in the HTML) ---------- */
  function fmtDate(iso) {
    var d = new Date(iso);
    if (isNaN(d)) return "";
    return d.toLocaleDateString("en-GB", { day: "numeric", month: "short", year: "numeric" });
  }
  function fmtSize(bytes) {
    if (!bytes) return "";
    return (bytes / 1048576).toFixed(1) + " MB";
  }
  function setAll(sel, value) {
    if (value == null || value === "") return;
    $$(sel).forEach(function (el) { el.textContent = value; });
  }
  function setHrefAll(sel, href) {
    if (!href) return;
    $$(sel).forEach(function (el) { el.setAttribute("href", href); });
  }
  function fetchJSON(url) {
    return fetch(url, { headers: { "Accept": "application/vnd.github+json" } })
      .then(function (r) { if (!r.ok) throw new Error(r.status); return r.json(); });
  }

  /* Repo stats: stars / forks / open issues */
  fetchJSON(API).then(function (repo) {
    setAll('[data-gh="stars"]', repo.stargazers_count);
    setAll('[data-gh="forks"]', repo.forks_count);
    setAll('[data-gh="issues"]', repo.open_issues_count);
  }).catch(function () { /* keep static fallbacks */ });

  /* Latest release: APK download link, checksum, size, version, release list */
  fetchJSON(API + "/releases/latest").then(function (rel) {
    var apk = (rel.assets || []).filter(function (a) { return /\.apk$/i.test(a.name); })[0];
    var totalDownloads = (rel.assets || []).reduce(function (s, a) { return s + (a.download_count || 0); }, 0);

    setAll("[data-release-tag]", rel.tag_name);
    setAll("[data-release-name]", rel.name);
    setAll("[data-release-date]", fmtDate(rel.published_at));
    setAll("[data-apk-downloads]", totalDownloads);
    if (apk) {
      setHrefAll("[data-download]", apk.browser_download_url);
      setAll("[data-apk-name]", apk.name);
      setAll("[data-apk-size]", fmtSize(apk.size));
      if (apk.digest) setAll("[data-apk-sha256]", apk.digest.replace(/^sha256:/, ""));
    }
    setHrefAll("[data-release-url]", rel.html_url);
    var ver = (rel.tag_name || "").match(/^v?([0-9]+\.[0-9]+\.[0-9]+)/);
    if (ver) setAll("[data-version]", "v" + ver[1]);
  }).catch(function () { /* keep static fallbacks */ });

  fetchJSON(API + "/releases?per_page=5").then(function (releases) {
    var list = $("#release-list");
    if (!list || !releases.length) return;
    list.innerHTML = "";
    releases.forEach(function (rel) {
      var li = document.createElement("li");
      var a = document.createElement("a");
      a.href = rel.html_url; a.target = "_blank"; a.rel = "noopener";
      a.textContent = rel.name || rel.tag_name;
      var span = document.createElement("span");
      span.textContent = rel.tag_name + " · " + fmtDate(rel.published_at);
      li.appendChild(a); li.appendChild(span);
      list.appendChild(li);
    });
  }).catch(function () { /* keep static fallback item */ });
})();
