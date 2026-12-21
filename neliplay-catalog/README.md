# NeliPlay Unlimited Catalog CDN + Live Edge Search

Mfumo huu unafanya vitu viwili kwa pamoja kwenye **Cloudflare Workers (BURE)**:
1. **Unlimited Sharded Archive (`sync.mjs` + GitHub Actions kila dakika 15)**:
   - Unasoma idadi halisi ya pages zote za server ya Hongniu (bila kikomo cha 3,000 au page 180 — hata zikiwa 50,000 au 1,000,000+!).
   - Unaweka `public/catalog.json` (titles 3,500 mpya zenye TMDB posters ili app ifunguke ndani ya <0.5s kama YouTube).
   - Unaweka titles ZOTE zilizobaki ndani ya `public/shards/s_000.json`, `s_001.json`, ... (vipande vya titles 2,500 kila kimoja ili isivuke kikomo cha 25 MiB cha Cloudflare).
   - Kila movie mpya ikiongezwa kwenye server ya Hongniu, GitHub Actions inaivuta kiotomatiki ndani ya dakika 15.
2. **Cloudflare Edge Live Search (`src/worker.js` — `/api/search`)**:
   - User akisearch movie yoyote kwenye app, Cloudflare Worker inatafuta kwa wakati mmoja kwenye **shards zote** NA **live moja kwa moja kwenye server za Hongniu**, hivyo **100% ya movies zote za server zinapatikana na ku-play papo hapo hata kama ziko 1,000,000+**!

## Hatua za Ku-Deploy kwenye Repo Yako ya `neliplay-catalog`
1. Copy/push folder hili lote kwenye repo yako ya GitHub (`neliplay-catalog`):
   - `wrangler.jsonc`
   - `src/worker.js`
   - `sync.mjs`
   - `.github/workflows/sync.yml`
   - `public/index.html`
   - `public/_headers`
2. Hakikisha GitHub Secret `TMDB_API_KEY` ipo (Settings → Secrets and variables → Actions).
3. Fungua tab ya **Actions** → **Sync NeliPlay Unlimited Catalog** → bonyeza **Run workflow**.
4. Cloudflare itapokea push mpya, ita-deploy `src/worker.js` + `public/` moja kwa moja kwenye URL yako (`https://neliplay-catalog.aibaynith.workers.dev`).
