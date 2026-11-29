package com.example.data.contacts

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.ContactsContract
import androidx.core.content.ContextCompat
import com.example.domain.model.CountryCodes
import com.example.domain.model.DeviceContact
import com.example.domain.util.ValidationUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Reads phone contacts strictly on-device when READ_CONTACTS is granted.
 * Contact names and address books are never persisted in Firestore.
 */
class DeviceContactsReader(private val context: Context) {

  fun hasContactsPermission(): Boolean =
    ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) ==
      PackageManager.PERMISSION_GRANTED

  suspend fun readPhoneContacts(
    defaultDialCode: String = CountryCodes.DEFAULT.dialCode,
  ): Result<List<DeviceContact>> =
    withContext(Dispatchers.IO) {
      if (!hasContactsPermission()) {
        return@withContext Result.failure(
          SecurityException("Contacts permission has not been granted.")
        )
      }
      return@withContext try {
        val byNormalizedPhone = linkedMapOf<String, DeviceContact>()
        val projection =
          arrayOf(
            ContactsContract.CommonDataKinds.Phone.CONTACT_ID,
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME_PRIMARY,
            ContactsContract.CommonDataKinds.Phone.NUMBER,
          )
        context.contentResolver
          .query(
            ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            projection,
            null,
            null,
            "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME_PRIMARY} ASC",
          )
          ?.use { cursor ->
            val idIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.CONTACT_ID)
            val nameIdx =
              cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME_PRIMARY)
            val numIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)

            while (cursor.moveToNext()) {
              val rawPhone = if (numIdx >= 0) cursor.getString(numIdx).orEmpty() else ""
              val normalized = ValidationUtils.normalizePhoneNumber(rawPhone, defaultDialCode)
              if (!ValidationUtils.isValidPhoneNumber(normalized, defaultDialCode)) continue

              val displayName =
                (if (nameIdx >= 0) cursor.getString(nameIdx) else null)?.trim().orEmpty()
              val contactId =
                (if (idIdx >= 0) cursor.getString(idIdx) else null).orEmpty().ifBlank { normalized }

              val existing = byNormalizedPhone[normalized]
              if (existing == null || (existing.displayName.isBlank() && displayName.isNotBlank())) {
                byNormalizedPhone[normalized] =
                  DeviceContact(
                    contactId = contactId,
                    displayName = displayName.ifBlank { normalized },
                    rawPhone = rawPhone.trim(),
                    normalizedPhone = normalized,
                  )
              }
            }
          }
        Result.success(byNormalizedPhone.values.sortedBy { it.displayName.lowercase() })
      } catch (e: Exception) {
        Result.failure(e)
      }
    }
}
