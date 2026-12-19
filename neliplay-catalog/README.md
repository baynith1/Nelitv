# NeliPlay Pre-Synced Catalog CDN (GitHub Actions + Cloudflare)

Mfumo huu unavuta movies, series, anime na Short TV kutoka **Hongniu API** kila dakika 30, unazipatia **HD posters na majina ya Kiingereza kutoka TMDB mara moja tu**, kisha unapakia `public/catalog.json` kwenye **Cloudflare** bure (Unlimited Bandwidth) ili app ya **NeliPlay** ifunguke ndani ya chini ya sekunde 0.5 kama YouTube.

## Kwa nini Cloudflare ilifeli awali (`Could not detect a directory containing static files`)?
Cloudflare ilijaribu kuendesha `npx wrangler deploy` lakini repo haikuwa na faili la `wrangler.jsonc` wala folder la `public/` lenye `index.html`. Sasa faili zote mbili zimo ndani ya folder hili (`wrangler.jsonc` + `public/index.html` + `public/catalog.json`), kwa hiyo deploy itapita papo hapo!

## Hatua za Kusetup (Step-by-Step)
1. **Weka faili zote zilizomo ndani ya folder hili (`neliplay-catalog/`) kwenye root ya GitHub repo yako (`neliplay-catalog`)**:
   - `wrangler.jsonc`
   - `package.json`
   - `sync.mjs`
   - `.github/workflows/sync.yml`
   - `public/index.html`
   - `public/_headers`
   - `public/catalog.json`
   - `public/meta.json`
2. **Weka `TMDB_API_KEY` kwenye GitHub Secrets**:
   - Fungua repo yako GitHub → **Settings → Secrets and variables → Actions → New repository secret**
   - Name: `TMDB_API_KEY`
   - Value: Weka TMDB API key yako.
3. **Endesha Sync ya Kwanza**:
   - Nenda tab ya **Actions** kwenye GitHub → chagua **Sync NeliPlay Catalog (Hongniu + TMDB)** → bonyeza **Run workflow**.
   - Subiri sekunde ~30–60; itajaza `public/catalog.json` na ku-push kiotomatiki.
4. **Cloudflare Deploy**:
   - Cloudflare itaona commit mpya, itaendesha `npx wrangler deploy` na **itafaulu** kwa sababu `wrangler.jsonc` inaelekeza `assets.directory = "./public"`.
   - Fungua URL yako ya Cloudflare (mfano `https://neliplay-catalog.<jina>.workers.dev/catalog.json` au `https://neliplay-catalog.pages.dev/catalog.json`) — utaona JSON yenye movies na series zako!
5. **Unganisha na App ya NeliPlay (Android & TV)**:
   - Fungua **Secrets panel** hapa AI Studio (au `.env`), ongeza:
     `NELIPLAY_CDN_CATALOG_URL=https://<URL-yako-ya-Cloudflare>/catalog.json`
   - Build / fungua app — sasa NeliPlay itasoma catalog yote papo hapo kutoka Cloudflare CDN!
