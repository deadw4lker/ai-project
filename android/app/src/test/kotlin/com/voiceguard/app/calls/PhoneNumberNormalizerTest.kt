package com.voiceguard.app.calls

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PhoneNumberNormalizerTest {

  @Test
  fun normalizesIndianLocalAndFormattedNumbersToE164() {
    val localZero = PhoneNumberNormalizer.normalize("098765 43210", defaultRegion = "IN")
    val formatted = PhoneNumberNormalizer.normalize("+91-98765-43210", defaultRegion = "IN")

    assertEquals("+919876543210", localZero.e164)
    assertEquals("+919876543210", formatted.e164)
    assertTrue(localZero.isValidIndianOrGlobalNumber)
    assertFalse(localZero.isPossibleVoipOrInternational)
  }

  @Test
  fun flagsInternationalNumbersAndTraiHeaders() {
    val intl = PhoneNumberNormalizer.normalize("+1 415 555 0199", defaultRegion = "IN")
    assertEquals("+14155550199", intl.e164)
    assertTrue(intl.isPossibleVoipOrInternational)

    val trai = PhoneNumberNormalizer.normalize("AX-SBIBNK", defaultRegion = "IN")
    assertTrue(trai.isTraiHeader)
  }
}
