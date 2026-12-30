# CodeSkiff website

The English and Arabic pages share fonts, styles, navigation and release metadata. The site uses the launcher logo for link previews and the SVG logo for navigation. The press kit contains the project description, license and logo.

Run `bash scripts/build-website.sh _site` and `python3 -m http.server 8000 -d _site`. Check both `/` and `/ar/`. Run `python3 -m unittest discover -s tests -p test_public_site.py` before publishing.

GitHub Pages refreshes the release data using `scripts/fetch-site-data.py`. The download links fall back to GitHub Releases when the snapshot is unavailable.
