# Termux File Manager — website

Official project website: **https://its-zain-dev.github.io/TermuxFileManager/**

A dependency-free static site (HTML/CSS/JS, no build framework, no trackers)
that stays connected to this GitHub repository:

- **Download buttons, version, APK size and SHA-256** are filled live from
  `GET /repos/its-zain-dev/TermuxFileManager/releases/latest` (with the last
  known values hardcoded as offline fallbacks).
- **Stars, forks and open-issue counts** and the **latest-5 releases list**
  also come from the public GitHub API at page load.
- **Screenshots and the app icon** are not duplicated here: the deploy step
  copies `docs/screenshots/*.jpg` and the Fastlane icon/feature graphic into
  `assets/` when assembling the site.
- Every link (source, releases, issues, docs, Arabic guide) points back to
  this repository.

## Structure

```
website/
  index.html          # the whole page (hero, features, screenshots, install,
                      # AI/OpenCode, releases, FAQ, build-from-source)
  assets/
    style.css         # dark "Midnight Emerald" styling, responsive, RTL-safe
    script.js         # GitHub API data, lightbox, copy buttons, mobile nav
    favicon.svg
  README.md           # this file
```

## Local preview

```sh
bash scripts/build-website.sh          # assembles _site/
python3 -m http.server 8000 -d _site   # http://localhost:8000/
```

## Deployment

Pushing changes under `website/`, `docs/screenshots/`, the Fastlane images,
`scripts/build-website.sh`, or `.github/workflows/pages.yml` to `main`
triggers the **Deploy website to GitHub Pages** workflow, which runs the same
`scripts/build-website.sh` on the runner and publishes via
`actions/upload-pages-artifact` + `actions/deploy-pages`.
(GitHub repo → Settings → Pages → Source: **GitHub Actions**.)

## Editing

Edit `website/index.html` / `assets/style.css` / `assets/script.js`, preview
locally with the commands above, and push — the live site updates itself.
Screenshots are refreshed by replacing files in `docs/screenshots/`.
