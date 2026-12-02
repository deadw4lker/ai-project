package com.voiceguard.app.calls

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

private class FakeContactsLookupProvider(
  private val knownE164Numbers: Set<String>,
  private val permissionGranted: Boolean = true
) : ContactsLookupProvider {
  override suspend fun lookupNumber(rawNumber: String): ContactLookupStatus {
    if (!permissionGranted) return ContactLookupStatus.PERMISSION_DENIED
    val e164 = PhoneNumberNormalizer.normalize(rawNumber, "IN").e164 ?: rawNumber
    return if (e164 in knownE164Numbers) {
      ContactLookupStatus.KNOWN_CONTACT
    } else {
      ContactLookupStatus.UNKNOWN_CALLER
    }
  }
}

class PreAnswerRiskEvaluatorTest {

  @Test
  fun knownSavedContactProducesSafeAndAllowsCall() = runTest {
    val contacts = FakeContactsLookupProvider(setOf("+919876543210"))
    val status = contacts.lookupNumber("098765 43210")

    val assessment = PreAnswerRiskEvaluator.evaluate(
      rawNumber = "098765 43210",
      contactStatus = status,
      stirShakenStatus = PreAnswerRiskEvaluator.VERIFICATION_PASSED,
      reputationScore = 0.90,
      blockHighRiskCallsOptIn = true
    )

    assertEquals(CallRiskLevel.SAFE, assessment.level)
    assertTrue(assessment.decision.allowCall)
    assertFalse(assessment.decision.silenceCall)
    assertFalse(assessment.decision.rejectCall)
  }

  @Test
  fun unknownNumberAloneProducesInfoLevelNeverHighAndAlwaysAllowsCall() = runTest {
    val contacts = FakeContactsLookupProvider(emptySet())
    val status = contacts.lookupNumber("+919111222333")

    val assessment = PreAnswerRiskEvaluator.evaluate(
      rawNumber = "+919111222333",
      contactStatus = status,
      stirShakenStatus = PreAnswerRiskEvaluator.VERIFICATION_FAILED,
      reputationScore = 0.0,
      blockHighRiskCallsOptIn = true
    )

    assertEquals(CallRiskLevel.INFO_UNKNOWN, assessment.level)
    assertTrue(assessment.message.contains("Unknown caller"))
    assertTrue(assessment.decision.allowCall)
    assertFalse(assessment.decision.silenceCall)
  }

  @Test
  fun unknownAndReportedCallerProducesHighRiskButStillAllowsByDefault() {
    val assessment = PreAnswerRiskEvaluator.evaluate(
      rawNumber = "+919111222333",
      contactStatus = ContactLookupStatus.UNKNOWN_CALLER,
      stirShakenStatus = PreAnswerRiskEvaluator.VERIFICATION_FAILED,
      reputationScore = 0.85,
      blockHighRiskCallsOptIn = false
    )

    assertEquals(CallRiskLevel.HIGH, assessment.level)
    assertTrue(assessment.overallPercent in 65..99)
    assertTrue(assessment.decision.allowCall)
    assertFalse(assessment.decision.silenceCall)
    assertFalse(assessment.decision.rejectCall)
  }

  @Test
  fun highRiskCallSilencedOnlyWhenUserExplicitlyOptsIn() {
    val assessment = PreAnswerRiskEvaluator.evaluate(
      rawNumber = "+919111222333",
      contactStatus = ContactLookupStatus.UNKNOWN_CALLER,
      stirShakenStatus = PreAnswerRiskEvaluator.VERIFICATION_FAILED,
      reputationScore = 0.85,
      blockHighRiskCallsOptIn = true
    )

    assertEquals(CallRiskLevel.HIGH, assessment.level)
    assertFalse(assessment.decision.allowCall)
    assertTrue(assessment.decision.silenceCall)
    assertFalse(assessment.decision.rejectCall)
  }

  @Test
  fun contactsPermissionDeniedFallsBackToGracefulReducedMode() = runTest {
    val contacts = FakeContactsLookupProvider(setOf("+919876543210"), permissionGranted = false)
    val status = contacts.lookupNumber("+919876543210")
    assertEquals(ContactLookupStatus.PERMISSION_DENIED, status)

    val assessment = PreAnswerRiskEvaluator.evaluate(
      rawNumber = "+919876543210",
      contactStatus = status
    )
    assertEquals(CallRiskLevel.INFO_UNKNOWN, assessment.level)
    assertTrue(assessment.decision.allowCall)
  }
}
