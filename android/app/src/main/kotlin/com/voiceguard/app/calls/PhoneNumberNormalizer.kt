package com.voiceguard.app.calls

import com.google.i18n.phonenumbers.PhoneNumberUtil
import com.google.i18n.phonenumbers.Phonenumber

data class NormalizedPhoneInfo(
  val rawInput: String,
  val e164: String?,
  val countryCode: Int?,
  val isValidIndianOrGlobalNumber: Boolean,
  val isPossibleVoipOrInternational: Boolean,
  val isTraiHeader: Boolean
)

/**
 * Normalizes incoming phone numbers using Google libphonenumber (default region IN).
 */
object PhoneNumberNormalizer {

  private val phoneUtil: PhoneNumberUtil = PhoneNumberUtil.getInstance()
  private val traiHeaderRegex = Regex("""^[A-Za-z]{2}-[A-Za-z0-9]{3,9}(?:-[A-Za-z0-9]{1,4})?$""")

  fun normalize(rawNumber: String, defaultRegion: String = "IN"): NormalizedPhoneInfo {
    val trimmed = rawNumber.trim()
    if (trimmed.isEmpty()) {
      return NormalizedPhoneInfo(
        rawInput = rawNumber,
        e164 = null,
        countryCode = null,
        isValidIndianOrGlobalNumber = false,
        isPossibleVoipOrInternational = false,
        isTraiHeader = false
      )
    }

    if (traiHeaderRegex.matches(trimmed)) {
      return NormalizedPhoneInfo(
        rawInput = trimmed,
        e164 = null,
        countryCode = null,
        isValidIndianOrGlobalNumber = false,
        isPossibleVoipOrInternational = false,
        isTraiHeader = true
      )
    }

    val parsed: Phonenumber.PhoneNumber? = runCatching {
      phoneUtil.parse(trimmed, defaultRegion)
    }.getOrNull()

    if (parsed == null) {
      return NormalizedPhoneInfo(
        rawInput = trimmed,
        e164 = null,
        countryCode = null,
        isValidIndianOrGlobalNumber = false,
        isPossibleVoipOrInternational = false,
        isTraiHeader = false
      )
    }

    val isValid = phoneUtil.isValidNumber(parsed)
    val e164 = if (isValid || phoneUtil.isPossibleNumber(parsed)) {
      phoneUtil.format(parsed, PhoneNumberUtil.PhoneNumberFormat.E164)
    } else {
      null
    }
    val isVoip = runCatching {
      phoneUtil.getNumberType(parsed) == PhoneNumberUtil.PhoneNumberType.VOIP
    }.getOrDefault(false)
    val isInternational = parsed.hasCountryCode() && parsed.countryCode != 91

    return NormalizedPhoneInfo(
      rawInput = trimmed,
      e164 = e164,
      countryCode = if (parsed.hasCountryCode()) parsed.countryCode else null,
      isValidIndianOrGlobalNumber = isValid,
      isPossibleVoipOrInternational = isVoip || isInternational,
      isTraiHeader = false
    )
  }
}
