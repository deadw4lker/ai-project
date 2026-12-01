package com.voiceguard.app.sms

import com.voiceguard.app.detection.ScamKeywordDetector
import com.voiceguard.app.security.SecurityUtils
import java.net.URI
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * L3 SMS classifier abstraction so heuristic classification can be swapped cleanly
 * for a quantized MuRIL/IndicBERT/DistilBERT TFLite model in Phase 4.
 */
interface SmsClassifier {
  fun classify(text: String, keywordMatches: List<String>, urlFindings: List<UrlFinding>): Pair<SmsCategory, Double>
}

class HeuristicSmsClassifier : SmsClassifier {
  override fun classify(
    text: String,
    keywordMatches: List<String>,
    urlFindings: List<UrlFinding>
  ): Pair<SmsCategory, Double> {
    val lower = text.lowercase(Locale.ROOT)
    val hasBadUrl = urlFindings.any { it.riskScore >= 0.40 }

    val scores = mapOf(
      SmsCategory.DIGITAL_ARREST to countHits(
        lower,
        listOf("digital arrest", "डिजिटल अरेस्ट", "cbi", "सीबीआई", "police", "पुलिस", "arrest warrant", "customs", "money laundering", "trai")
      ),
      SmsCategory.KYC to countHits(
        lower,
        listOf("kyc", "केवाईसी", "pan card", "पैन कार्ड", "aadhaar", "आधार", "account blocked", "खाता बंद", "sim block", "electricity bill", "disconnect")
      ),
      SmsCategory.FAKE_COURIER to countHits(
        lower,
        listOf("parcel", "courier", "कूरियर", "delivery failed", "india post", "indiapost", "bluedart", "delhivery", "warehouse", "address incomplete")
      ),
      SmsCategory.LOAN to countHits(
        lower,
        listOf("loan approved", "instant loan", "pre-approved loan", "लोन", "processing fee", "zero cibil", "disbursed")
      ),
      SmsCategory.LOTTERY to countHits(
        lower,
        listOf("lottery", "लॉटरी", "prize money", "congratulations", "won rs", "lucky draw", "kbc", "gift card", "गिफ्ट कार्ड")
      ),
      SmsCategory.PHISHING to (
        countHits(lower, listOf("click link", "verify now", "urgent", "तुरंत", "otp", "ओटीपी", "refund", "reward points", "apk")) +
          if (hasBadUrl) 2 else 0
        )
    )

    val top = scores.maxByOrNull { it.value }
    if (top == null || top.value == 0) {
      return if (hasBadUrl) SmsCategory.PHISHING to 0.55 else SmsCategory.SAFE to 0.05
    }

    val confidence = (0.35 + top.value * 0.16 + if (hasBadUrl) 0.15 else 0.0).coerceIn(0.0, 0.96)
    return top.key to confidence
  }

  private fun countHits(text: String, tokens: List<String>): Int =
    tokens.count { text.contains(it) }
}

/**
 * Multi-layer SMS & phishing URL analyzer (L1 rules, L2 lookalike/punycode/homograph,
 * L3 classifier, L4 sender trust).
 */
object SmsLinkAnalyzer {

  private val urlRegex = Regex(
    """(?:https?://|www\.)[^\s<>"{}|\\^`\[\]]+|(?:[a-zA-Z0-9-]+\.)+(?:com|in|co\.in|org|net|xyz|top|click|loan|buzz|tk|ml|ga|cf|gq|icu|vip|work|support|info|ly|gd|gy|co)(?:/[^\s<>"{}|\\^`\[\]]*)?""",
    RegexOption.IGNORE_CASE
  )

  private val shortenerDomains = setOf(
    "bit.ly", "tinyurl.com", "t.co", "cutt.ly", "rb.gy", "is.gd",
    "shorturl.at", "rebrand.ly", "ow.ly", "goo.gl", "tiny.cc", "short.io"
  )

  private val riskyTlds = setOf(
    "xyz", "top", "click", "loan", "buzz", "tk", "ml", "ga", "cf",
    "gq", "icu", "vip", "work", "support", "info", "cfd", "sbs", "rest"
  )

  private val smsUrgencyTerms = listOf(
    "electricity bill", "power disconnect", "disconnect tonight", "last warning",
    "verify immediately", "update pan", "pan update", "reward points expire",
    "parcel held", "delivery failed", "update address", "instant loan",
    "processing fee", "download apk", ".apk", "बिजली बिल", "तुरंत क्लिक",
    "लॉटरी", "कूरियर", "लोन अप्रूव", "केवाईसी अपडेट"
  )

  private data class ProtectedBrand(val brand: String, val officialDomains: Set<String>, val keyword: String)

  private val protectedBrands = listOf(
    ProtectedBrand("SBI", setOf("sbi.co.in", "onlinesbi.sbi", "sbi.bank.in"), "sbi"),
    ProtectedBrand("HDFC Bank", setOf("hdfcbank.com"), "hdfc"),
    ProtectedBrand("ICICI Bank", setOf("icicibank.com"), "icici"),
    ProtectedBrand("Axis Bank", setOf("axisbank.com"), "axisbank"),
    ProtectedBrand("Kotak Bank", setOf("kotak.com"), "kotak"),
    ProtectedBrand("Paytm", setOf("paytm.com"), "paytm"),
    ProtectedBrand("PhonePe", setOf("phonepe.com"), "phonepe"),
    ProtectedBrand("NPCI / BHIM", setOf("npci.org.in", "bhimupi.org.in"), "npci"),
    ProtectedBrand("India Post", setOf("indiapost.gov.in"), "indiapost"),
    ProtectedBrand("BlueDart", setOf("bluedart.com"), "bluedart"),
    ProtectedBrand("Delhivery", setOf("delhivery.com"), "delhivery"),
    ProtectedBrand("UIDAI Aadhaar", setOf("uidai.gov.in"), "uidai"),
    ProtectedBrand("Income Tax India", setOf("incometax.gov.in"), "incometax"),
    ProtectedBrand("Cybercrime Portal", setOf("cybercrime.gov.in"), "cybercrime")
  )

  private val traiHeaderRegex = Regex("""^[A-Za-z]{2}-[A-Za-z0-9]{3,9}(?:-[A-Za-z0-9]{1,4})?$""")
  private val personalPhoneRegex = Regex("""^(?:\+?91)?[6-9]\d{9}$""")

  fun extractUrls(text: String): List<String> =
    urlRegex.findAll(text)
      .map { it.value.trimEnd('.', ',', ')', ']', ';', '!', '?') }
      .distinct()
      .toList()

  fun analyzeLocal(
    messageText: String,
    sender: String = "",
    isKnownContact: Boolean = false,
    reportedSenderHashes: Set<String> = emptySet(),
    deviceSalt: String = "voiceguard-local",
    classifier: SmsClassifier = HeuristicSmsClassifier()
  ): SmsLinkAnalysisResult {
    val urls = extractUrls(messageText)
    val urlFindings = urls.map { analyzeUrlLocally(it) }

    val baseKeywordResult = ScamKeywordDetector.analyze(messageText)
    val lower = messageText.lowercase(Locale.ROOT)
    val extraHits = smsUrgencyTerms.filter { lower.contains(it) }
    val allKeywords = (baseKeywordResult.matchedLabels + extraHits).distinct()
    val extraKeywordScore = (extraHits.size * 0.22).coerceAtMost(0.60)
    val combinedKeywordScore = max(baseKeywordResult.score, (baseKeywordResult.score + extraKeywordScore * 0.5).coerceAtMost(0.95))

    val (category, categoryConfidence) = classifier.classify(messageText, allKeywords, urlFindings)
    val (senderTrust, senderHash, senderRisk) = evaluateSenderTrust(
      sender = sender,
      category = category,
      isKnownContact = isKnownContact,
      reportedSenderHashes = reportedSenderHashes,
      deviceSalt = deviceSalt
    )

    val maxUrlRisk = urlFindings.maxOfOrNull { it.riskScore } ?: 0.0
    val rawOverall = maxOf(
      maxUrlRisk,
      combinedKeywordScore * 0.85,
      0.45 * maxUrlRisk + 0.35 * combinedKeywordScore + 0.20 * senderRisk +
        if (category != SmsCategory.SAFE) categoryConfidence * 0.15 else 0.0
    ).coerceIn(0.0, 0.99)

    val overallPercent = (rawOverall * 100).roundToInt().coerceIn(0, 99)
    val verdict = when {
      rawOverall >= 0.65 -> LinkVerdict.DANGEROUS
      rawOverall >= 0.35 -> LinkVerdict.SUSPICIOUS
      else -> LinkVerdict.SAFE
    }

    val reasons = buildList {
      urlFindings.forEach { finding -> addAll(finding.reasons) }
      if (allKeywords.isNotEmpty()) {
        add("Matched high-risk scam terms: ${allKeywords.take(4).joinToString(", ")}")
      }
      when (senderTrust) {
        SenderTrustLevel.PERSONAL_NUMBER_INSTITUTION_MISMATCH ->
          add("Sent from a personal 10-digit mobile number while claiming bank/government/courier urgency.")
        SenderTrustLevel.COMMUNITY_REPORTED ->
          add("Sender hash matched community-reported fraud list.")
        SenderTrustLevel.TRAI_VERIFIED_HEADER ->
          add("Sender matches TRAI DLT header format (still verify links independently).")
        else -> Unit
      }
      if (isEmpty()) {
        add("No suspicious link patterns or known scam keywords detected.")
      }
    }.distinct()

    return SmsLinkAnalysisResult(
      verdict = verdict,
      category = category,
      overallScore = rawOverall,
      overallPercent = overallPercent,
      senderTrust = senderTrust,
      senderHashPreview = senderHash?.take(12),
      urls = urlFindings,
      matchedKeywords = allKeywords,
      reasons = reasons,
      safetyAdvice = adviceForCategory(category, verdict)
    )
  }

  fun analyzeUrlLocally(rawUrl: String): UrlFinding {
    val normalized = if (rawUrl.startsWith("http://", ignoreCase = true) ||
      rawUrl.startsWith("https://", ignoreCase = true)
    ) {
      rawUrl
    } else {
      "https://$rawUrl"
    }

    val host = runCatching { URI(normalized).host?.lowercase(Locale.ROOT) }.getOrNull()
      ?: rawUrl.substringAfter("://").substringBefore("/").substringBefore(":").lowercase(Locale.ROOT)

    val cleanHost = host.removePrefix("www.")
    val isShortener = shortenerDomains.any { cleanHost == it || cleanHost.endsWith(".$it") }
    val isIpLiteral = isIpHost(cleanHost)
    val tld = cleanHost.substringAfterLast('.', "")
    val hasRiskyTld = tld in riskyTlds
    val hasPunycodeOrHomograph = cleanHost.contains("xn--") || containsNonAsciiOrMixedScript(cleanHost)
    val lookalikeBrand = detectLookalikeBrand(cleanHost)

    val reasons = mutableListOf<String>()
    var score = 0.05

    if (isIpLiteral) {
      score += 0.55
      reasons.add("Link uses a raw IP address ($cleanHost) instead of a legitimate domain.")
    }
    if (isShortener) {
      score += 0.35
      reasons.add("Link uses a URL shortener ($cleanHost) hiding the final destination.")
    }
    if (hasRiskyTld) {
      score += 0.30
      reasons.add("Domain uses a high-abuse top-level domain (.$tld).")
    }
    if (hasPunycodeOrHomograph) {
      score += 0.45
      reasons.add("Domain contains punycode (xn--) or non-ASCII homograph characters.")
    }
    if (lookalikeBrand != null) {
      score += 0.52
      reasons.add("Domain '$cleanHost' looks like an impersonation of $lookalikeBrand.")
    }
    if (normalized.lowercase(Locale.ROOT).endsWith(".apk")) {
      score += 0.55
      reasons.add("Link points directly to an Android APK installer (common loan/bank malware vector).")
    }
    if (normalized.startsWith("http://", ignoreCase = true) && !isIpLiteral) {
      score += 0.12
      reasons.add("Unencrypted http:// link.")
    }

    return UrlFinding(
      originalUrl = rawUrl,
      expandedUrl = rawUrl,
      host = cleanHost,
      isShortener = isShortener,
      isIpLiteral = isIpLiteral,
      hasRiskyTld = hasRiskyTld,
      hasPunycodeOrHomograph = hasPunycodeOrHomograph,
      lookalikeOfBrand = lookalikeBrand,
      riskScore = score.coerceIn(0.0, 0.99),
      reasons = reasons
    )
  }

  private fun evaluateSenderTrust(
    sender: String,
    category: SmsCategory,
    isKnownContact: Boolean,
    reportedSenderHashes: Set<String>,
    deviceSalt: String
  ): Triple<SenderTrustLevel, String?, Double> {
    val trimmed = sender.trim()
    if (trimmed.isEmpty()) {
      return Triple(SenderTrustLevel.UNKNOWN, null, 0.10)
    }
    val hash = SecurityUtils.hashIdentifier(trimmed, deviceSalt)
    if (hash in reportedSenderHashes) {
      return Triple(SenderTrustLevel.COMMUNITY_REPORTED, hash, 0.85)
    }
    if (isKnownContact) {
      return Triple(SenderTrustLevel.LOCAL_CONTACT, hash, 0.0)
    }
    val compactPhone = trimmed.replace(" ", "").replace("-", "")
    if (personalPhoneRegex.matches(compactPhone) && category != SmsCategory.SAFE) {
      return Triple(SenderTrustLevel.PERSONAL_NUMBER_INSTITUTION_MISMATCH, hash, 0.60)
    }
    if (traiHeaderRegex.matches(trimmed)) {
      return Triple(SenderTrustLevel.TRAI_VERIFIED_HEADER, hash, 0.05)
    }
    return Triple(SenderTrustLevel.UNKNOWN, hash, 0.15)
  }

  private fun detectLookalikeBrand(host: String): String? {
    if (host.isBlank()) return null
    val sld = host.substringBeforeLast('.')
    for (entry in protectedBrands) {
      val isOfficial = entry.officialDomains.any { official ->
        host == official || host.endsWith(".$official")
      }
      if (isOfficial) return null

      if (host.contains(entry.keyword)) {
        return entry.brand
      }
      for (official in entry.officialDomains) {
        val officialSld = official.substringBeforeLast('.')
        val dist = levenshtein(sld, officialSld)
        if (dist in 1..2 && officialSld.length >= 4) {
          return entry.brand
        }
      }
    }
    return null
  }

  private fun isIpHost(host: String): Boolean {
    val ipv4 = Regex("""^\d{1,3}(\.\d{1,3}){3}$""")
    return ipv4.matches(host) || host.startsWith("[") && host.endsWith("]")
  }

  private fun containsNonAsciiOrMixedScript(host: String): Boolean =
    host.any { it.code > 127 }

  internal fun levenshtein(a: String, b: String): Int {
    if (a == b) return 0
    if (a.isEmpty()) return b.length
    if (b.isEmpty()) return a.length
    var prev = IntArray(b.length + 1) { it }
    var curr = IntArray(b.length + 1)
    for (i in 1..a.length) {
      curr[0] = i
      for (j in 1..b.length) {
        val cost = if (a[i - 1] == b[j - 1]) 0 else 1
        curr[j] = min(min(curr[j - 1] + 1, prev[j] + 1), prev[j - 1] + cost)
      }
      val tmp = prev
      prev = curr
      curr = tmp
    }
    return prev[b.length]
  }

  private fun adviceForCategory(category: SmsCategory, verdict: LinkVerdict): String = when (category) {
    SmsCategory.KYC ->
      "Banks and utilities never ask you to update KYC or pay bills via random SMS links. Open your bank's official app directly."
    SmsCategory.FAKE_COURIER ->
      "Do not pay small 'redelivery' fees or enter card details on unfamiliar tracking links. Check only on indiapost.gov.in or your courier's official app."
    SmsCategory.DIGITAL_ARREST ->
      "Indian police, CBI, and TRAI never conduct 'digital arrests' or demand money over calls/links. Disconnect and verify via 1930."
    SmsCategory.LOAN ->
      "Avoid installing APKs or paying upfront 'processing fees' for unsolicited loan offers."
    SmsCategory.LOTTERY ->
      "Unsolicited prize or refund links asking for UPI PIN/OTP are scams. Never enter your PIN to 'receive' money."
    SmsCategory.PHISHING ->
      "Do not tap this link or enter credentials. Visit the official website by typing the address manually."
    SmsCategory.SAFE -> if (verdict == LinkVerdict.SAFE) {
      "No obvious phishing patterns detected, though you should always verify unexpected requests independently."
    } else {
      "Treat unexpected links cautiously and verify with the sender through an official channel."
    }
  }
}
