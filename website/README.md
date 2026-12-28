# CodeSkiff — website

Official project website: **https://its-zain-dev.github.io/TermuxFileManager/**

A dependency-free static site (HTML/CSS/JS, no framework, no trackers) that
stays connected to this GitHub repository:

- **Download buttons, version, APK size, SHA-256, stars and download counts**
  are read from a same-origin snapshot (`assets/github-data.json`) generated
  at deploy time by `scripts/fetch-site-data.py`. Visitors don't hit the
  rate-limited public GitHub API; the browser only falls back to
  `api.github.com` if the snapshot can't be loaded, and hardcoded values cover
  offline/error cases.
- **Screenshots and the app icon** are not duplicated here: the deploy step
  copies `docs/screenshots/v3-*.jpg` and the Fastlane icon/feature graphic into
  `assets/` when assembling the site.
- Every link (source, releases, issues, docs, Arabic guide) points back to
  this repository.

## Design

- Dark, quiet layout: one accent colour for actions, no badges, pills,
  gradient text or coloured highlights.
- Short page: example task and optional app tour → scroll-driven showcase → feature grid → draggable
  screenshot gallery → install/verify → footer.
- Motion: masked headline rise, drifting aurora background, floating phone
  with a slideshow of Android emulator captures (still images when reduced motion is enabled)
  and pointer-driven 3D tilt, scroll-velocity marquee strip, scroll-progress
  bar, auto-hiding header with animated nav underline, directional staggered
  reveal-on-scroll, animated counters, gallery cards that rise in sequence,
  line-drawing feature icons, sticky showcase that crossfades screenshots,
  slides its steps in and tracks scroll progress, gallery drag/arrows, plus a
  screenshot lightbox with prev/next arrows, keyboard and swipe navigation,
  image counter, focus trap and inert background. All motion is disabled under
  `prefers-reduced-motion`.
- Self-hosted Inter variable font (`assets/fonts/inter-latin.woff2`, latin
  subset, 48 KB) so there are no third-party font requests.
- SEO basics: canonical URL, complete Open Graph/Twitter metadata,
  `robots.txt` and `sitemap.xml`.

## Structure

```
website/
  index.html            # the whole page
  robots.txt
  sitemap.xml
  assets/
    style.css           # responsive styling, animation, reduced-motion rules
    script.js           # data snapshot/API fallback + scroll interactions
    github-data.json    # last known GitHub snapshot (refreshed on deploy)
  ar/                   # Arabic landing page
    favicon.svg
    fonts/inter-latin.woff2
  README.md             # this file
```

## Local preview

```sh
bash scripts/build-website.sh          # assembles _site/
python3 -m http.server 8000 -d _site   # http://localhost:8000/
```

## Deployment

Pushing changes under `website/`, `docs/screenshots/`, the Fastlane images,
`scripts/build-website.sh`, `scripts/fetch-site-data.py`, or
`.github/workflows/pages.yml` to `main` triggers the **Deploy website to GitHub
Pages** workflow, which runs the same `scripts/build-website.sh` on the runner,
refreshes `_site/assets/github-data.json` from the GitHub API with the
workflow token, and publishes via `actions/upload-pages-artifact` +
`actions/deploy-pages`. The workflow also runs after successful main release builds, every 6 hours, on release
publishes/edits and on new stars (`watch`), so the snapshot stays current
without any visitor-facing rate limits. (GitHub repo → Settings → Pages →
Source: **GitHub Actions**.)

## Editing

Edit `website/index.html`, `assets/style.css` or `assets/script.js`, preview
locally with the commands above, and push — the live site updates itself.
Refresh screenshots by replacing files in `docs/screenshots/` and updating
the matching `src`/`data-lightbox` paths in `index.html`.

## Press kit

The site build uses Python 3 to package the [English and Arabic copy](../docs/PRESS.md), license, artwork and emulator gallery into `CodeSkiff-press-kit.zip`. Both language pages link to this download.

## CodeSkiff artwork

The launcher mark lives in `assets/favicon.svg`. Its sail doubles as a terminal prompt.
Export it at 512 × 512 for both Fastlane icons. The Android vectors include a
smaller foreground for adaptive masks and a single-colour silhouette.

The [store banner source](../docs/assets/feature-graphic.html) uses the same
mark and local Inter font. Capture the page at 1024 × 500 CSS pixels, scale 1,
after fonts load. Append `?ar` for the Arabic edition with Noto Sans Arabic
installed. The login example illustrates a workflow and uses fictional data.
See [the capture guide](../docs/SCREENSHOTS.md) to refresh the gallery and app tour.
