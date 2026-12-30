(() => {
  "use strict";
  const $ = selector => document.querySelector(selector);
  const all = selector => Array.from(document.querySelectorAll(selector));
  const rtl = document.documentElement.dir === "rtl";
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

  function updateNavigation() {
    const threshold = (innerHeight + header.offsetHeight) / 2;
    let active = 0;
    sections.forEach((section, index) => {
      if (section.getBoundingClientRect().top < threshold) active = index;
    });
    if (scrollY + innerHeight >= document.documentElement.scrollHeight - 2) active = links.length - 1;
    links.forEach((link, index) => {
      if (index === active) link.setAttribute("aria-current", "location");
      else link.removeAttribute("aria-current");
    });
  }
  addEventListener("scroll", updateNavigation, { passive: true });
  addEventListener("resize", updateNavigation);
  updateNavigation();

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
