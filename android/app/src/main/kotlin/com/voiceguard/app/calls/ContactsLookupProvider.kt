package com.voiceguard.app.calls

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.ContactsContract
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

enum class ContactLookupStatus {
  KNOWN_CONTACT,
  UNKNOWN_CALLER,
  PERMISSION_DENIED
}

/**
 * Local-only contacts abstraction.
 * Contacts are never logged, never backed up, and never leave the device.
 */
interface ContactsLookupProvider {
  suspend fun lookupNumber(rawNumber: String): ContactLookupStatus
}

class AndroidContactsLookupProvider(
  private val context: Context
) : ContactsLookupProvider {

  override suspend fun lookupNumber(rawNumber: String): ContactLookupStatus =
    withContext(Dispatchers.IO) {
      if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) !=
        PackageManager.PERMISSION_GRANTED
      ) {
        return@withContext ContactLookupStatus.PERMISSION_DENIED
      }

      val normalized = PhoneNumberNormalizer.normalize(rawNumber, defaultRegion = "IN")
      val lookupTarget = normalized.e164 ?: rawNumber.trim()
      if (lookupTarget.isEmpty()) {
        return@withContext ContactLookupStatus.UNKNOWN_CALLER
      }

      val uri = Uri.withAppendedPath(
        ContactsContract.PhoneLookup.CONTENT_FILTER_URI,
        Uri.encode(lookupTarget)
      )

      val found = runCatching {
        context.contentResolver.query(
          uri,
          arrayOf(ContactsContract.PhoneLookup._ID),
          null,
          null,
          null
        )?.use { cursor ->
          cursor.moveToFirst()
        } ?: false
      }.getOrDefault(false)

      if (found) ContactLookupStatus.KNOWN_CONTACT else ContactLookupStatus.UNKNOWN_CALLER
    }
}
