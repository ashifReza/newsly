package com.example.newsly.web

import android.net.Uri
import android.webkit.WebResourceResponse
import java.io.ByteArrayInputStream

/**
 * A small built-in ad and tracker blocker for publisher pages shown in the app.
 *
 * Two layers:
 *  1. Network: requests to known ad, tracking and "recommended content" networks are
 *     answered with an empty response, so the ad never downloads ([shouldBlock]).
 *  2. Cosmetic: a stylesheet hides the empty boxes publishers leave for ads ([HIDE_AD_SLOTS_JS]).
 *
 * The list covers the big networks news sites use; it is not a full filter list like EasyList.
 * Publishers' own (first-party) ads and paywalls are left alone.
 */
object AdBlocker {

    /** True if [uri] is served by a blocked domain or any of its subdomains. */
    fun shouldBlock(uri: Uri): Boolean {
        val scheme = uri.scheme?.lowercase()
        if (scheme != "http" && scheme != "https") return false
        var host = uri.host?.lowercase()?.trimEnd('.') ?: return false
        while (true) {
            if (host in BLOCKED_DOMAINS) return true
            val dot = host.indexOf('.')
            if (dot < 0 || host.indexOf('.', dot + 1) < 0) return false // Stop at the registrable domain.
            host = host.substring(dot + 1)
        }
    }

    /** An empty reply that stands in for a blocked request. */
    fun emptyResponse(): WebResourceResponse =
        WebResourceResponse("text/plain", "utf-8", 204, "Blocked", emptyMap(), ByteArrayInputStream(ByteArray(0)))

    /** Adds (once) a stylesheet that collapses common ad slots, sticky ad bars and widgets. */
    val HIDE_AD_SLOTS_JS: String = run {
        val selectors = listOf(
            "ins.adsbygoogle",
            "[id^='google_ads_iframe']",
            "[id^='div-gpt-ad']",
            "[id^='gpt-ad']",
            "[data-google-query-id]",
            "[data-ad-slot]",
            "[data-ad-unit]",
            "[data-adunit]",
            "iframe[src*='doubleclick.net']",
            "iframe[src*='googlesyndication.com']",
            "iframe[src*='amazon-adsystem.com']",
            "[id^='taboola-']",
            ".trc_related_container",
            ".OUTBRAIN",
            "[data-widget-id^='AR_']",
            ".ad-slot", ".ad-container", ".ad-wrapper", ".ad-unit", ".ad-banner",
            ".adslot", ".adunit", ".adbox", ".advert", ".advertisement",
            ".sticky-ad", ".ad-sticky", ".dfp-ad", ".gpt-ad",
            "[class^='ad-slot']", "[class*=' ad-slot']",
            "[aria-label='Advertisement']",
        ).joinToString(",")
        val css = "$selectors{display:none!important}"
        """
        (function(){
          if (document.getElementById('newsly-adblock')) return;
          var s = document.createElement('style');
          s.id = 'newsly-adblock';
          s.textContent = ${'"'}$css${'"'};
          (document.head || document.documentElement).appendChild(s);
        })();
        """.trimIndent()
    }

    /** Ad servers, ad exchanges, trackers and sponsored-content widgets. */
    private val BLOCKED_DOMAINS = hashSetOf(
        // Google ads
        "doubleclick.net", "googlesyndication.com", "googleadservices.com", "googletagservices.com",
        "adservice.google.com", "pagead2.googlesyndication.com", "imasdk.googleapis.com",
        "google-analytics.com", "googletagmanager.com", "2mdn.net", "fundingchoicesmessages.google.com",
        // Amazon, Microsoft, Meta, X, TikTok ads and pixels
        "amazon-adsystem.com", "adnxs.com", "adnxs-simple.com", "bat.bing.com", "clarity.ms",
        "connect.facebook.net", "ads-twitter.com", "static.ads-twitter.com", "analytics.tiktok.com",
        "ads.linkedin.com", "px.ads.linkedin.com", "snap.licdn.com", "sc-static.net", "ct.pinterest.com",
        // Recommended-content widgets ("Around the web", "Sponsored stories")
        "taboola.com", "taboolasyndication.com", "outbrain.com", "outbrainimg.com", "revcontent.com",
        "mgid.com", "zergnet.com", "content.ad", "nativo.com", "ntv.io", "sharethrough.com",
        "dianomi.com", "plista.com", "yieldmo.com", "triplelift.com", "3lift.com",
        // Exchanges, header bidding and SSPs
        "rubiconproject.com", "pubmatic.com", "openx.net", "casalemedia.com", "indexexchange.com",
        "criteo.com", "criteo.net", "smartadserver.com", "adform.net", "adsrvr.org", "contextweb.com",
        "sovrn.com", "lijit.com", "gumgum.com", "media.net", "teads.tv", "33across.com", "spotxchange.com",
        "spotx.tv", "springserve.com", "smaato.net", "inmobi.com", "bidswitch.net", "yahoo-ads.com",
        "advertising.com", "adtech.com", "yieldlab.net", "improvedigital.com", "adkernel.com", "districtm.io",
        "sonobi.com", "onetag-sys.com", "seedtag.com", "e-planning.net", "richaudience.com", "connatix.com",
        "primis.tech", "vidazoo.com", "minutemedia-prebid.com", "kargo.com", "undertone.com", "adyoulike.com",
        "unrulymedia.com", "teads.com", "a-mo.net", "rlcdn.com", "adition.com", "adhese.com",
        "prebid.org", "adsafeprotected.com", "moatads.com", "doubleverify.com", "serving-sys.com",
        "flashtalking.com", "innovid.com", "adroll.com", "quantserve.com", "quantcount.com",
        "scorecardresearch.com", "chartbeat.com", "chartbeat.net", "parsely.com", "hotjar.com",
        "api-js.mixpanel.com", "cdn.mxpnl.com", "api.segment.io", "cdn.segment.com", "api.amplitude.com",
        "cdn.amplitude.com", "js-agent.newrelic.com", "bam.nr-data.net",
        "krxd.net", "bluekai.com", "demdex.net", "omtrdc.net", "everesttech.net", "exelator.com",
        "agkn.com", "tapad.com", "liadm.com", "id5-sync.com", "crwdcntrl.net", "eyeota.net",
        "bounceexchange.com", "bouncex.net", "tynt.com", "33across.net", "mathtag.com", "turn.com",
        "yieldoptimizer.com", "addthis.com", "sharethis.com", "onesignal.com", "pushcrew.com",
        "pushwoosh.com", "izooto.com", "vdo.ai", "playwire.com", "adthrive.com", "mediavine.com",
        "ezoic.net", "ezojs.com", "cpx.to", "adsterra.com", "propellerads.com", "popads.net",
        "popcash.net", "exoclick.com", "juicyads.com", "trafficjunky.net", "admaven.com",
    )
}
