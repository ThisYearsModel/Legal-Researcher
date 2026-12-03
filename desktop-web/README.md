# E&W Legal Research Workstation — Desktop Edition

This folder contains a **zero-server-cost, zero-build desktop web application** for Windows, macOS, Linux, and ChromeOS computers that do not run Android.

## Running Locally on Any Desktop
1. Open `desktop-web/index.html` directly in Chrome, Edge, Firefox, or Safari — or serve the folder locally:
   ```bash
   python3 -m http.server 8080 --directory desktop-web
   ```
   Then visit `http://localhost:8080`.
2. Click **⚙ BYOK Settings** in the top header and paste your free Google AI Studio API key from `aistudio.google.com`.
   - Your key is saved solely in browser `localStorage` and sent directly to Google's Gemini API (`google_search: {}` enabled).
   - Completed research packs are cached in browser `IndexedDB` so revisiting past queries or exporting `.md` packs uses zero API tokens.

## GitHub Pages Hosting
The repository includes `.github/workflows/deploy-desktop-web.yml`, which publishes `desktop-web/` to GitHub Pages automatically on pushes to `main`.
