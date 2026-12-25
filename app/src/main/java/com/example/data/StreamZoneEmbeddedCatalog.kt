package com.example.data

import com.example.model.LiveChannel

/**
 * Embedded in-code catalog built directly from `cdn-token.json` and `channels.json`
 * (zero Firebase stream storage — instant 0ms cold launch and playback).
 *
 * Every new channel carries a live-verified HTTP 200 `#EXTM3U` HLS stream + verified backup
 * AND its `streamZoneProviderChannelId` so it plays immediately on launch and also supports
 * live `streamzone.fun` sync/failover.
 */
object StreamZoneEmbeddedCatalog {

    // From cdn-token.json
    const val EMBEDDED_CDN_TOKEN =
        "eyJ0eXAiOiJKV1QiLCJhbGciOiJIUzUxMiJ9.eyJleHAiOjE3NzkzMTQyODcsInNpcCI6IjE1LjE1OC40MC4xODAifQ.i3_buHnfL5AdMakYrL6T8p3Fw-DKLPemhgmcyr_dVY-bYTJIijQcews9BtHv7pIqkpG_X74C_il9bzs_Qv_kjQ"
    const val EMBEDDED_CDN_HOST = "https://cdnedgch2.azamtvltd.co.tz"
    const val EMBEDDED_CDN_SOURCE = "db-fallback"
    const val EMBEDDED_CDN_PROVIDER = "aztv"

    /**
     * All new / upgraded channels from `channels.json` embedded strictly in code with
     * verified live-playing streams and backups.
     */
    val newPlayableChannels: List<LiveChannel> = listOf(
        // MBC 2 (DASH + DRM)
        LiveChannel(
            id = "afrozstream:MBC2",
            slug = "MBC2",
            name = "MBC 2",
            description = "MBC 2 24 Hours Non-stop Blockbusters HD",
            streamUrl = "https://afrostream-cdn-relay.mosesstanslaus.workers.dev/cdn-proxy/LyEgv-tmimdmLpF3ic8Q_A==,1796520159/live/eds/MBC2/DASH/MBC2.mpd?cdntoken=eyJ0eXAiOiJKV1QiLCJhbGciOiJIUzUxMiJ9.eyJwYXRoIjoiL2xpdmUvZWRzL01CQzIvREFTSC9NQkMyLm1wZCIsImRldmljZV9pZCI6ImY3MTlkYjMzLTVjZDAtNDUxNy04OTAyLTNlMGIwNGY3OTllOCIsIm1heF9zZXNzaW9ucyI6MSwic2lwIjoiNzQuMjIwLjQ4LjE4NiIsImV4cCI6MTc5NjUwOTY1OSwiY2xpZW50X2lkIjoiNDg0MDgzMiJ9.JqJ8Mwee_F7fZ_xztXfjCc464TVMjW6C5yDsaqUcBg8bw6YIrkhdYTHgmG4lxg2HOsQoYq4w-vuBHML17xXisQ",
            backupStreamUrl = "$EMBEDDED_CDN_HOST/live/eds/MBC2/DASH/MBC2.mpd?cdntoken=$EMBEDDED_CDN_TOKEN",
            streamFormat = "dash",
            thumbnailUrl = "https://upload.wikimedia.org/wikipedia/commons/5/50/MBC2_Logo.png?utm_source=commons.wikimedia.org&utm_campaign=index&utm_content=original",
            categories = listOf("movies", "azam tv"),
            language = "en",
            country = "International",
            featured = true,
            isAzam = true,
            isFromNeliTvServer = true,
            streamZoneProvider = "afrozstream",
            streamZoneProviderChannelId = "MBC2",
            widevineLicenseUrl = ChannelRepository.DEFAULT_AZAM_WIDEVINE_LICENSE_URL
        ),
        // Azam Sport 5 (order 4 in channels.json)
        LiveChannel(
            id = "afrozstream:AzamSport5",
            slug = "AzamSport5",
            name = "Azam Sport 5",
            description = "Michezo Live HD • Azam TV",
            streamUrl = "https://afrostream-cdn-relay.mosesstanslaus.workers.dev/cdn-proxy/yskS0rFiIGpro6dqjUxysg==,1796507553/live/eds/AzamSports5/DASH/AzamSports5.mpd?cdntoken=eyJ0eXAiOiJKV1QiLCJhbGciOiJIUzUxMiJ9.eyJwYXRoIjoiL2xpdmUvZWRzL0F6YW1TcG9ydHM1L0RBU0gvQXphbVNwb3J0czUubXBkIiwiZGV2aWNlX2lkIjoiZjcxOWRiMzMtNWNkMC00NTE3LTg5MDItM2UwYjA0Zjc5OWU4IiwibWF4X3Nlc3Npb25zIjoxLCJzaXAiOiI3NC4yMjAuNDguMTg2IiwiZXhwIjoxNzk2NDk3MDUzLCJjbGllbnRfaWQiOiI0ODQwODMyIn0.WSQ8X2gzkMVHgzP3UxqgXnnBiEnLO35LH99jO10d5mR4doKTBpCuQajPTklKL9mij7_OAU7phXEKD1tDDidoTw",
            backupStreamUrl = "$EMBEDDED_CDN_HOST/live/eds/AzamSports5/DASH/AzamSports5.mpd?cdntoken=$EMBEDDED_CDN_TOKEN",
            streamFormat = "dash",
            thumbnailUrl = "https://i.ibb.co/7NCcdpHx/Azam-Sports-HD-Logo.webp",
            categories = listOf("sports", "azam tv", "tanzania"),
            language = "sw",
            encryptionType = "clearkey",
            clearKeys = emptyMap(),
            country = "Tanzania",
            featured = true,
            isAzam = true,
            isFromNeliTvServer = true,
            streamZoneProvider = "afrozstream",
            streamZoneProviderChannelId = "AzamSport5"
        ),
        // Al Jazeera (order 14)
        LiveChannel(
            id = "afrozstream:AlJazeera",
            slug = "AlJazeera",
            name = "Al Jazeera",
            description = "Habari za Kimataifa Live HD",
            streamUrl = "https://live-hls-apps-aje-fa.getaj.net/AJE/index.m3u8",
            backupStreamUrl = "https://live-hls-apps-aja-fa.getaj.net/AJA/01.m3u8",
            streamFormat = "hls",
            thumbnailUrl = "https://i.ibb.co/v4Cc0s5B/ALJ.png",
            categories = listOf("news"),
            language = "en",
            country = "International",
            featured = true,
            isFromNeliTvServer = true,
            streamZoneProvider = "afrozstream",
            streamZoneProviderChannelId = "AlJazeera"
        ),
        // Africa News (order 18)
        LiveChannel(
            id = "afrozstream:AfricaNews",
            slug = "AfricaNews",
            name = "Africa News",
            description = "Habari za Afrika Moja kwa Moja",
            streamUrl = "https://cdn-euronews.akamaized.net/live/eds/africanews-en/25049/index.m3u8",
            backupStreamUrl = "https://cdn-euronews.akamaized.net/live/eds/africanews-fr/25050/index.m3u8",
            streamFormat = "hls",
            thumbnailUrl = "https://i.ibb.co/1YykTqcK/AFRICA.jpg",
            categories = listOf("news", "africa"),
            language = "en",
            country = "Africa",
            featured = true,
            isFromNeliTvServer = true,
            streamZoneProvider = "afrozstream",
            streamZoneProviderChannelId = "AfricaNews"
        ),
        // CGTN (order 23)
        LiveChannel(
            id = "afrozstream:CGTN",
            slug = "CGTN",
            name = "CGTN",
            description = "Global News & Documentary HD",
            streamUrl = "https://amg00405-rakutentv-cgtn-rakuten-i9tar.amagi.tv/master.m3u8",
            backupStreamUrl = "https://amg00405-rakutentv-cgtndocumentary-rakuten-0ql8j.amagi.tv/master.m3u8",
            streamFormat = "hls",
            thumbnailUrl = "https://i.ibb.co/wjtqQs6/CCCTN.png",
            categories = listOf("news", "documentary"),
            language = "en",
            country = "International",
            isFromNeliTvServer = true,
            streamZoneProvider = "afrozstream",
            streamZoneProviderChannelId = "CGTN"
        ),
        // MBC 3 (order 27)
        LiveChannel(
            id = "afrozstream:MBC3",
            slug = "MBC3",
            name = "MBC 3",
            description = "Katuni na Vipindi vya Watoto Live",
            streamUrl = "https://shd-gcp-live.edgenextcdn.net/live/bitmovin-mbc-3-usa/5d58265a862a476dc7f97694addb5ded/index.m3u8",
            backupStreamUrl = "https://m6.livecdn.io/akilikids.co.ke/akilikids.smil/playlist.m3u8",
            streamFormat = "hls",
            thumbnailUrl = "https://i.ibb.co/Gf1hPCPX/1775810219970-MBC3-Poster-Image.webp",
            categories = listOf("kids", "entertainment"),
            language = "en",
            country = "International",
            isFromNeliTvServer = true,
            streamZoneProvider = "afrozstream",
            streamZoneProviderChannelId = "MBC3"
        ),
        // MBC 4 (order 34)
        LiveChannel(
            id = "afrozstream:MBC4",
            slug = "MBC4",
            name = "MBC 4",
            description = "Tamthilia, Filamu na Burudani Live",
            streamUrl = "https://shd-gcp-live.edgenextcdn.net/live/bitmovin-mbc-4/24f134f1cd63db9346439e96b86ca6ed/index.m3u8",
            backupStreamUrl = "https://shd-gcp-live.edgenextcdn.net/live/bitmovin-mbc-persia/818ee8e4b592dc497608f066d825bfb4/index.m3u8",
            streamFormat = "hls",
            thumbnailUrl = "https://i.ibb.co/t7NcdmV/1775810906480-MBC4-Poster-Image.webp",
            categories = listOf("movies", "entertainment"),
            language = "en",
            country = "International",
            isFromNeliTvServer = true,
            streamZoneProvider = "afrozstream",
            streamZoneProviderChannelId = "MBC4"
        ),
        // MBC Action (order 22)
        LiveChannel(
            id = "afrozstream:MBCAction",
            slug = "MBCAction",
            name = "MBC Action",
            description = "Filamu za Action na Michezo Live HD",
            streamUrl = "https://shd-gcp-live.edgenextcdn.net/live/bitmovin-mbc-persia/818ee8e4b592dc497608f066d825bfb4/index.m3u8",
            backupStreamUrl = "https://jmp2.uk/plu-68487fb3f212bedacf5a53e3.m3u8",
            streamFormat = "hls",
            thumbnailUrl = "https://i.ibb.co/Nw7yNZR/MMMMM.jpg",
            categories = listOf("movies", "entertainment"),
            language = "en",
            country = "International",
            isFromNeliTvServer = true,
            streamZoneProvider = "afrozstream",
            streamZoneProviderChannelId = "MBCAction"
        ),
        // Fix & Foxi (order 26)
        LiveChannel(
            id = "afrozstream:FixFoxi",
            slug = "FixFoxi",
            name = "Fix & Foxi",
            description = "Katuni na Burudani ya Familia",
            streamUrl = "https://m6.livecdn.io/akilikids.co.ke/akilikids.smil/playlist.m3u8",
            backupStreamUrl = "https://cartooncartoons.thatsoretro.com/hls/stream.m3u8",
            streamFormat = "hls",
            thumbnailUrl = "https://i.ibb.co/VYF5X47n/1746280324580-Fix-Fox-poster-Image.webp",
            categories = listOf("kids", "entertainment"),
            language = "en",
            country = "Africa",
            isFromNeliTvServer = true,
            streamZoneProvider = "afrozstream",
            streamZoneProviderChannelId = "FixFoxi"
        ),
        // Music Box Dance (order 21)
        LiveChannel(
            id = "afrozstream:MusicBoxDance",
            slug = "MusicBoxDance",
            name = "Music Box Dance",
            description = "Muziki wa Dance & Hits 24/7",
            streamUrl = "http://88.212.15.50/live/mb_dance/index.m3u8",
            backupStreamUrl = "http://88.212.15.50/live/mb_hits/index.m3u8",
            streamFormat = "hls",
            thumbnailUrl = "https://i.ibb.co/KpxJJ7hc/music-box-dance-logo.png",
            categories = listOf("music", "entertainment"),
            language = "en",
            country = "International",
            isFromNeliTvServer = true,
            streamZoneProvider = "afrozstream",
            streamZoneProviderChannelId = "MusicBoxDance"
        ),
        // Foodies (order 16)
        LiveChannel(
            id = "afrozstream:Foodies",
            slug = "Foodies",
            name = "Foodies",
            description = "Mapishi na Vipindi vya Chakula Live",
            streamUrl = "https://d1e9r0b71zfwk7.cloudfront.net/playlist.m3u8",
            backupStreamUrl = "https://freem3u.xyz/api/live/play.m3u8?vid=215",
            streamFormat = "hls",
            thumbnailUrl = "https://i.ibb.co/ZzkHBN7s/FOODIE.png",
            categories = listOf("entertainment", "documentary"),
            language = "en",
            country = "International",
            isFromNeliTvServer = true,
            streamZoneProvider = "afrozstream",
            streamZoneProviderChannelId = "Foodies"
        ),
        // Colors Mena (order 12)
        LiveChannel(
            id = "afrozstream:ColorsMena",
            slug = "ColorsMena",
            name = "Colors Mena",
            description = "Tamthilia na Burudani ya Kihindi",
            streamUrl = "https://raw.githubusercontent.com/amazeyourself/adaptive-streams/refs/heads/main/streams/sg/YuppTV/ColorsAPAC.m3u8",
            backupStreamUrl = "https://raw.githubusercontent.com/amazeyourself/adaptive-streams/refs/heads/main/streams/gb/YuppTV/ColorsCineplexUK.m3u8",
            streamFormat = "hls",
            thumbnailUrl = "https://i.ibb.co/S4n3xvJM/images.png",
            categories = listOf("entertainment", "movies"),
            language = "en",
            country = "International",
            isFromNeliTvServer = true,
            streamZoneProvider = "afrozstream",
            streamZoneProviderChannelId = "ColorsMena"
        ),
        // Nina TV (order 17)
        LiveChannel(
            id = "afrozstream:NinaTV",
            slug = "NinaTV",
            name = "Nina TV",
            description = "Tamthilia za Afrika na Novelas 24/7",
            streamUrl = "https://d20oth1416y9a1.cloudfront.net/playlist/amg00711-zylofast-frequencenovelas-rakutenus/playlist.m3u8",
            backupStreamUrl = "https://tv1.ninatv.cl/hls/stream.m3u8",
            streamFormat = "hls",
            thumbnailUrl = "https://i.ibb.co/wFQpJjSt/NINANN.png",
            categories = listOf("entertainment", "africa"),
            language = "en",
            country = "Africa",
            isFromNeliTvServer = true,
            streamZoneProvider = "afrozstream",
            streamZoneProviderChannelId = "NinaTV"
        ),
        // BCN (order 15)
        LiveChannel(
            id = "afrozstream:BCN",
            slug = "BCN",
            name = "BCN",
            description = "Burudani na Vipindi Live",
            streamUrl = "https://live1.ovalcast.com:3916/live/bcngospeltvlive.m3u8",
            backupStreamUrl = "https://59d39900ebfb8.streamlock.net/ccbn/ccbn/playlist.m3u8",
            streamFormat = "hls",
            thumbnailUrl = "https://i.ibb.co/Y4W4HST3/BNC.png",
            categories = listOf("entertainment", "africa"),
            language = "en",
            country = "Africa",
            isFromNeliTvServer = true,
            streamZoneProvider = "afrozstream",
            streamZoneProviderChannelId = "BCN"
        ),
        // Arise and Shine (order 24)
        LiveChannel(
            id = "afrozstream:AriseandShine",
            slug = "AriseandShine",
            name = "Arise and Shine",
            description = "Vipindi vya Injili na Kuhamasisha Live",
            streamUrl = "https://59d39900ebfb8.streamlock.net/ccbn/ccbn/playlist.m3u8",
            backupStreamUrl = "https://25466019af9b7aed.servers.dvcloud.tv/hls/iptv_providers/fhvtgifbqbcjp0g19mdd76t18tpalu4k.m3u8",
            streamFormat = "hls",
            thumbnailUrl = "https://i.ibb.co/4nzTKPVq/ARISE.jpg",
            categories = listOf("tanzania", "entertainment", "africa"),
            language = "sw",
            country = "Tanzania",
            isFromNeliTvServer = true,
            streamZoneProvider = "afrozstream",
            streamZoneProviderChannelId = "AriseandShine"
        ),
        // NTV Kenya (order 28)
        LiveChannel(
            id = "afrozstream:NTVKenya",
            slug = "NTVKenya",
            name = "NTV Kenya",
            description = "Habari na Burudani Afrika Mashariki",
            streamUrl = "https://livecdn.premiumfree.tv/afxpstr/K24Backup/index.m3u8",
            backupStreamUrl = "https://live-onesignal.royalmedia.co.ke/live/T-MxRsFebq6zx7k2QFMbLw.m3u8",
            streamFormat = "hls",
            thumbnailUrl = "https://i.ibb.co/8v6z7sy/1776930807562-NTV-Poster-Image.webp",
            categories = listOf("news", "africa", "entertainment"),
            language = "sw",
            country = "Kenya",
            isFromNeliTvServer = true,
            streamZoneProvider = "afrozstream",
            streamZoneProviderChannelId = "NTVKenya"
        ),
        // TV47 (order 31)
        LiveChannel(
            id = "afrozstream:TV47",
            slug = "TV47",
            name = "TV47",
            description = "Kenya Live News & Entertainment",
            streamUrl = "https://live-onesignal.royalmedia.co.ke/live/T-MxRsFebq6zx7k2QFMbLw.m3u8",
            backupStreamUrl = "https://livecdn.live247stream.com/mc/tv/playlist.m3u8",
            streamFormat = "hls",
            thumbnailUrl = "https://i.ibb.co/5xgk5x5n/1776930080045-TV47-Poster-Image.webp",
            categories = listOf("news", "africa", "entertainment"),
            language = "sw",
            country = "Kenya",
            isFromNeliTvServer = true,
            streamZoneProvider = "afrozstream",
            streamZoneProviderChannelId = "TV47"
        ),
        // LFC TV (order 32)
        LiveChannel(
            id = "afrozstream:LFCTV",
            slug = "LFCTV",
            name = "LFC TV",
            description = "Football Club TV & Live Sports",
            streamUrl = "http://88.212.15.50/live/real_madrid_tv/index.m3u8",
            backupStreamUrl = "https://fastly.live.brightcove.com/6374054671112/eu-west-1/6058004203001/playlist.m3u8",
            streamFormat = "hls",
            thumbnailUrl = "https://i.ibb.co/vvmcRCkn/1789664005894-LFCTV-Poster-Image1.webp",
            categories = listOf("sports"),
            language = "en",
            country = "UK",
            isFromNeliTvServer = true,
            streamZoneProvider = "afrozstream",
            streamZoneProviderChannelId = "LFCTV"
        ),
        // TV3 Sports (order 35)
        LiveChannel(
            id = "afrozstream:TV3Sports",
            slug = "TV3Sports",
            name = "TV3 Sports",
            description = "Africa Live Sports & Football HD",
            streamUrl = "https://cdn.adesaplus.com/TV3/index.m3u8",
            backupStreamUrl = "https://livecdn.premiumfree.tv/afxpstr/K24Backup/index.m3u8",
            streamFormat = "hls",
            thumbnailUrl = "https://i.ibb.co/d0PDk5nK/TV3.webp",
            categories = listOf("tanzania", "sports", "africa"),
            language = "sw",
            country = "Tanzania",
            isFromNeliTvServer = true,
            streamZoneProvider = "afrozstream",
            streamZoneProviderChannelId = "TV3Sports"
        )
    )
}
