name: Sync NeliPlay Catalog (Hongniu + TMDB)

on:
  schedule:
    # Runs automatically every 30 minutes (UTC)
    - cron: "*/30 * * * *"
  workflow_dispatch:

permissions:
  contents: write

concurrency:
  group: neliplay-catalog-sync
  cancel-in-progress: false

jobs:
  sync:
    runs-on: ubuntu-latest
    timeout-minutes: 10
    steps:
      - name: Checkout repository
        uses: actions/checkout@v4
        with:
          fetch-depth: 1

      - name: Setup Node.js 20
        uses: actions/setup-node@v4
        with:
          node-version: "20"

      - name: Sync Hongniu VOD API & Enrich with TMDB
        env:
          TMDB_API_KEY: ${{ secrets.TMDB_API_KEY }}
          PAGES_TO_SYNC: "12"
          MAX_CATALOG_ITEMS: "900"
          MAX_TMDB_NEW_LOOKUPS: "180"
        run: node sync.mjs

      - name: Commit & Push Updated Catalog (Triggers Cloudflare Deploy)
        run: |
          git config user.name "neliplay-sync-bot"
          git config user.email "neliplay-sync-bot@users.noreply.github.com"
          git add public/catalog.json public/meta.json
          if git diff --cached --quiet; then
            echo "No catalog changes to commit."
            exit 0
          fi
          git commit -m "chore(catalog): sync Hongniu + TMDB ($(date -u +'%Y-%m-%d %H:%M UTC'))"
          git push
