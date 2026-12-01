package com.voiceguard.app.sms

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SmsLinkAnalyzerTest {

  @Test
  fun detectsLookalikeBankKycPhishingSmsFromPersonalNumber() {
    val result = SmsLinkAnalyzer.analyzeLocal(
      messageText = "Dear customer, your SBI KYC update is pending. Account blocked tonight! Click sbi-kyc-verify.xyz/update",
      sender = "+919876543210"
    )

    assertEquals(LinkVerdict.DANGEROUS, result.verdict)
    assertEquals(SmsCategory.KYC, result.category)
    assertEquals(SenderTrustLevel.PERSONAL_NUMBER_INSTITUTION_MISMATCH, result.senderTrust)
    assertTrue(result.overallPercent in 65..99)
    assertTrue(result.urls.isNotEmpty())
    val finding = result.urls.first()
    assertTrue(finding.hasRiskyTld)
    assertEquals("SBI", finding.lookalikeOfBrand)
  }

  @Test
  fun detectsShortenerAndFakeCourierPattern() {
    val result = SmsLinkAnalyzer.analyzeLocal(
      messageText = "IndiaPost: your parcel delivery failed due to incomplete address. Update immediately at bit.ly/track-parcel-99",
      sender = "VM-INDPST"
    )

    assertTrue(result.verdict == LinkVerdict.SUSPICIOUS || result.verdict == LinkVerdict.DANGEROUS)
    assertEquals(SmsCategory.FAKE_COURIER, result.category)
    assertEquals(SenderTrustLevel.TRAI_VERIFIED_HEADER, result.senderTrust)
    assertTrue(result.urls.first().isShortener)
  }

  @Test
  fun detectsIpLiteralAndApkDownloadInLoanScam() {
    val result = SmsLinkAnalyzer.analyzeLocal(
      messageText = "Instant loan approved! Download app http://192.0.2.45/loan.apk and pay processing fee.",
      sender = "9123456789"
    )

    assertEquals(LinkVerdict.DANGEROUS, result.verdict)
    assertEquals(SmsCategory.LOAN, result.category)
    assertTrue(result.urls.first().isIpLiteral)
  }

  @Test
  fun detectsPunycodeAndHomographDomain() {
    val finding = SmsLinkAnalyzer.analyzeUrlLocally("https://xn--hdfcbnk-9wa.com/login")
    assertTrue(finding.hasPunycodeOrHomograph)
    assertNotNull(finding.reasons.find { it.contains("punycode", ignoreCase = true) })
  }

  @Test
  fun detectsHindiElectricityAndDigitalArrestKeywords() {
    val result = SmsLinkAnalyzer.analyzeLocal(
      messageText = "सीबीआई डिजिटल अरेस्ट वारंट जारी, तुरंत क्लिक करें https://cbi-notice.top",
      sender = "+919988776655"
    )
    assertEquals(LinkVerdict.DANGEROUS, result.verdict)
    assertEquals(SmsCategory.DIGITAL_ARREST, result.category)
  }

  @Test
  fun legitimateBankAlertWithOfficialDomainAndTraiHeaderRemainsSafe() {
    val result = SmsLinkAnalyzer.analyzeLocal(
      messageText = "Your monthly e-statement is available at https://www.hdfcbank.com. Do not share credentials.",
      sender = "AX-HDFCBK"
    )
    assertEquals(LinkVerdict.SAFE, result.verdict)
    assertEquals(SenderTrustLevel.TRAI_VERIFIED_HEADER, result.senderTrust)
  }
}
