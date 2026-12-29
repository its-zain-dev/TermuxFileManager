(() => {
  "use strict";
  const $ = selector => document.querySelector(selector);
  const all = selector => Array.from(document.querySelectorAll(selector));
  const rtl = document.documentElement.dir === "rtl";
  const motion = matchMedia("(prefers-reduced-motion: no-preference)");
  const compact = matchMedia("(max-width: 939px)");
  const header = $("header");
  const menu = $(".menu");
  const nav = $("#nav");
  const links = all('#nav a[href^="#"]');
  const sections = links.map(link => $(link.hash));
  const assetBase = new URL(".", document.currentScript.src);
  $("#year").textContent = new Date().getFullYear();

  function showMenu(open) {
    menu.setAttribute("aria-expanded", String(open));
    nav.hidden = compact.matches && !open;
  }
  menu.hidden = false;
  showMenu(false);
  menu.addEventListener("click", () => showMenu(nav.hidden));
  compact.addListener(() => showMenu(false));
  document.addEventListener("click", event => {
    if (!menu.contains(event.target)) showMenu(false);
  });
  document.addEventListener("focusin", event => {
    if (!event.target.closest("header")) showMenu(false);
  });
  document.addEventListener("keydown", event => {
    if (event.key === "Escape" && menu.getAttribute("aria-expanded") === "true") {
      showMenu(false);
      menu.focus();
    }
  });

  // On wide screens the inline shots share one fixed position in the story.
  const scenes = all(".scene");
  const stage = $(".stage");
  const wide = matchMedia("(min-width: 760px) and (min-height: 540px)");
  const phone = document.createElement("a");
  phone.className = "phone";
  phone.setAttribute("data-view", "");
  const frames = scenes.map(scene => {
    const frame = new Image(1080, 2160);
    frame.alt = scene.querySelector("img").alt;
    frame.decoding = "async";
    phone.appendChild(frame);
    return frame;
  });
  stage.appendChild(phone);
  let activeScene = -1;
  function loadFrame(index) {
    const frame = frames[index];
    if (!frame.src) frame.src = scenes[index].querySelector("img").src;
  }
  if ("IntersectionObserver" in window) {
    const near = new IntersectionObserver(entries => {
      for (const { target, isIntersecting } of entries) {
        if (wide.matches && isIntersecting) loadFrame(scenes.indexOf(target));
      }
    }, { rootMargin: "400px" });
    scenes.forEach(scene => near.observe(scene));
  }
  function changeScene(index) {
    if (index === activeScene) return;
    activeScene = index;
    loadFrame(index);
    phone.href = frames[index].src;
    phone.setAttribute("aria-label", frames[index].alt);
    frames.forEach((frame, i) => {
      frame.classList.toggle("current", i === index);
      frame.setAttribute("aria-hidden", String(i !== index));
    });
  }

  let activeLink = 0;
  let pending = false;
  function update() {
    pending = false;
    const middle = (innerHeight + header.offsetHeight) / 2;
    let current = 0;
    sections.forEach((section, i) => {
      if (section.getBoundingClientRect().top < middle) current = i;
    });
    if (scrollY + innerHeight >= document.documentElement.scrollHeight - 2) current = links.length - 1;
    if (current !== activeLink) {
      links[activeLink].removeAttribute("aria-current");
      links[current].setAttribute("aria-current", "location");
      activeLink = current;
    }
    if (wide.matches && current === 1) {
      let index = 0;
      scenes.forEach((scene, i) => {
        if (scene.getBoundingClientRect().top <= middle) index = i;
      });
      changeScene(index);
    }
  }
  function layout() {
    stage.hidden = !wide.matches;
    $(".tour").classList.toggle("enhanced", wide.matches);
    if (wide.matches && activeScene < 0) changeScene(0);
    update();
    galleryState();
  }
  window.addEventListener("scroll", () => {
    if (!pending) requestAnimationFrame(update);
    pending = true;
  }, { passive: true });
  if ("IntersectionObserver" in window && motion.matches) {
    const appear = new IntersectionObserver(entries => {
      for (const entry of entries) {
        if (!entry.isIntersecting) continue;
        entry.target.classList.add("revealed");
        appear.unobserve(entry.target);
      }
    }, { threshold: .12 });
    all(".narrative, .gallery-head, .install > div").forEach(node => appear.observe(node));
  }

  // The gallery remains a native scrolling list, including in RTL.
  const gallery = $(".gallery");
  const items = all("[data-lightbox]");
  const controls = $(".controls");
  function galleryState() {
    const end = gallery.scrollWidth - gallery.clientWidth;
    const pos = Math.abs(gallery.scrollLeft);
    controls.hidden = end <= 1;
    $(".controls .prev").disabled = pos < 1;
    $(".controls .next").disabled = pos > end - 1;
  }
  function advance(direction) {
    const step = Math.abs(items[1].offsetLeft - items[0].offsetLeft);
    gallery.scrollBy({ left: direction * step * (rtl ? -1 : 1), behavior: motion.matches ? "smooth" : "instant" });
  }
  $(".controls .prev").onclick = () => advance(-1);
  $(".controls .next").onclick = () => advance(1);
  gallery.addEventListener("scroll", galleryState, { passive: true });
  let drag;
  gallery.addEventListener("pointerdown", event => {
    if (event.pointerType === "mouse" && event.button === 0) {
      drag = { x: event.clientX, start: gallery.scrollLeft };
    }
  });
  gallery.addEventListener("dragstart", event => event.preventDefault());
  gallery.addEventListener("pointermove", event => {
    if (!drag || !event.buttons) return;
    const distance = drag.x - event.clientX;
    if (Math.abs(distance) > 5 && !drag.active) {
      gallery.setPointerCapture(event.pointerId);
      gallery.style.scrollSnapType = "none";
      drag.active = true;
    }
    if (drag.active) gallery.scrollLeft = drag.start + distance;
  });
  function stopDrag() {
    if (drag) gallery.style.scrollSnapType = "";
    drag = null;
  }
  window.addEventListener("pointerup", stopDrag);
  window.addEventListener("pointercancel", stopDrag);

  // Native modal keeps keyboard focus inside. Older browsers follow the JPEG link.
  const viewer = $("dialog");
  const image = $("dialog img");
  let selected;
  function view(index) {
    selected = (index + items.length) % items.length;
    const item = items[selected];
    image.alt = item.querySelector("img").alt;
    image.src = item.href;
    const count = (selected + 1) + (rtl ? " من " : " / ") + items.length;
    $(".viewer-bar span").textContent = item.querySelector("span").textContent + " · " + count;
  }
  if (viewer.showModal) {
    all("[data-view], [data-lightbox]").forEach(link => {
      link.addEventListener("click", event => {
        if (event.ctrlKey || event.metaKey || event.shiftKey || event.altKey) return;
        event.preventDefault();
        view(items.findIndex(item => item.href === link.href));
        viewer.showModal();
        document.body.classList.add("viewing");
      });
    });
    $("dialog .prev").onclick = () => view(selected - 1);
    $("dialog .next").onclick = () => view(selected + 1);
    $(".close").onclick = () => viewer.close();
    viewer.addEventListener("close", () => document.body.classList.remove("viewing"));
    viewer.addEventListener("click", event => {
      if (event.target === viewer) viewer.close();
    });
    function move(right) { view(selected + (right === rtl ? -1 : 1)); }
    viewer.addEventListener("keydown", event => {
      if (event.key === "ArrowRight" || event.key === "ArrowLeft") move(event.key === "ArrowRight");
    });
    let touch;
    viewer.addEventListener("touchstart", event => {
      touch = event.touches.length === 1 ? event.touches[0] : null;
    }, { passive: true });
    viewer.addEventListener("touchend", event => {
      if (!touch) return;
      const dx = event.changedTouches[0].clientX - touch.clientX;
      const dy = event.changedTouches[0].clientY - touch.clientY;
      if (Math.abs(dx) > Math.max(48, Math.abs(dy))) move(dx < 0);
      touch = null;
    });
  }
  layout();
  window.addEventListener("resize", layout);

  // Copy the exact verifier command, or share the canonical localized page.
  function enableCopy(button, getText) {
    const original = button.innerHTML;
    let reset;
    button.hidden = false;
    button.onclick = async () => {
      const text = getText();
      try {
        await navigator.clipboard.writeText(text);
        button.textContent = rtl ? "تم النسخ" : "Copied";
        clearTimeout(reset);
        reset = setTimeout(() => { button.innerHTML = original; }, 1700);
      } catch {
        window.prompt(rtl ? "انسخ النص" : "Copy text", text);
      }
    };
  }
  enableCopy($("[data-copy]"), () => $("#verify-cmd").textContent);
  const share = $("[data-share]");
  const url = $('link[rel="canonical"]').href;
  if (navigator.share) {
    share.hidden = false;
    share.onclick = () => navigator.share({ title: "CodeSkiff", url }).catch(() => {});
  } else if (navigator.clipboard) {
    enableCopy(share, () => url);
  }

  // Prefer the deployment snapshot. Keep the official release page as a safe fallback.
  const repo = "its-zain-dev/TermuxFileManager";
  function release(data) {
    if (data.repo !== repo) return;
    for (const [selector, value] of [["[data-gh]", data.stars], ["[data-apk-downloads]", data.downloads]]) {
      if (!Number.isInteger(value) || value < 0) continue;
      $(selector).textContent = value.toLocaleString(document.documentElement.lang);
      $(selector).parentElement.hidden = false;
    }
    if (!/^v\d+\.\d+\.\d+$/.test(data.version)) return;
    all("[data-version]").forEach(el => { el.textContent = data.version; });
    const name = "CodeSkiff-" + data.version + "-Android-signed.apk";
    $("[data-apk-name]").textContent = name;
    if (data.apk_name !== name) return;
    const base = "https://github.com/" + repo + "/releases/download/";
    if (data.apk_url && data.apk_url.startsWith(base) && data.apk_url.endsWith("/" + name)) {
      all("[data-download]").forEach(link => { link.href = data.apk_url; });
    }
    if (data.apk_size > 0) {
      const size = $("[data-apk-size]");
      size.textContent = (data.apk_size / 1048576).toFixed(1) + " MB";
      size.hidden = false;
    }
    const digest = String(data.apk_sha256 || "").replace(/^sha256:/, "");
    if (/^[a-f0-9]{64}$/i.test(digest)) {
      $("[data-apk-sha]").textContent = digest;
      $("[data-apk-sha]").parentElement.hidden = false;
    }
  }
  async function json(path) {
    const response = await fetch(path);
    if (!response.ok) throw new Error(String(response.status));
    return response.json();
  }
  async function loadRelease() {
    try {
      const saved = await json(new URL("github-data.json", assetBase));
      if (saved.repo !== repo || !saved.version) throw new Error("Missing release");
      release(saved);
    } catch {
      const api = "https://api.github.com/repos/" + repo;
      json(api).then(info => release({ repo, stars: info.stargazers_count })).catch(() => {});
      const latest = await json(api + "/releases/latest");
      const apk = latest.assets.find(file => file.name.endsWith("-Android-signed.apk")) || {};
      release({ repo, version: String(latest.tag_name).split("-")[0], apk_name: apk.name, apk_url: apk.browser_download_url,
        apk_size: apk.size, apk_sha256: apk.digest, downloads: apk.download_count });
    }
  }
  loadRelease().catch(() => {});
})();
