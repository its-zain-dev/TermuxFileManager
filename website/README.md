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

## Design and accessibility

The English page and Arabic RTL page share the same stylesheet, JavaScript,
release data and gallery. Both work as static pages. The download links point
to GitHub Releases until the snapshot identifies the signed CodeSkiff APK.
Use the same version in both pages and the fallback snapshot when releasing.

The opening screen uses the real Android assistant capture, with the sail
mark and a responsive WebP landscape. The five scenes follow a guest login
bug through the command palette, assistant, Mission control, terminal and
Project studio. The last scene shows the Remote tab and links to the SSH
guide. The gallery links to the seven full-resolution Android captures.

- Narrow screens show a relevant crop under each scene. Wide screens use a
  sticky phone that changes with the text. Reduced motion disables smooth
  scrolling, fades and image movement.
- Screenshots open in a native dialog with swipe, arrow keys, Escape and
  focus restoration. Without dialog support they open as regular images.
- Fonts load locally from `assets/fonts/` (Inter and Noto Sans Arabic).
- Both pages include canonical and alternate links, SoftwareApplication
  metadata and localized social previews.

## Structure

```
website/
  index.html
  ar/index.html
  robots.txt
  sitemap.xml
  assets/
    style.css
    script.js
    github-data.json
    coast-*.webp
    sail.svg
    skiff.svg
    gulls.svg
    favicon.svg
    fonts/
```

## Local preview

```sh
bash scripts/build-website.sh          # assembles _site/
python3 -m http.server 3000 -d _site   # http://localhost:3000/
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

Edit both HTML files and the shared CSS or JS under `website/assets/`.
For new captures, follow [the capture guide](../docs/SCREENSHOTS.md) and
keep the links, alt text and gallery captions in both pages in sync.
Run `python3 -m unittest discover -s tests -p test_public_site.py` to check
the Pages build, including its repository rename support.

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
