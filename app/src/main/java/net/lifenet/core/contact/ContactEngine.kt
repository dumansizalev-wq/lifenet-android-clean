package net.lifenet.core.contact

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.ContactsContract

class ContactEngine(private val context: Context) {

    fun getLifenetContacts(): List<String> {
        val deduped = LinkedHashSet<String>()
        val cursor = context.contentResolver.query(
            ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            arrayOf(ContactsContract.CommonDataKinds.Phone.NUMBER),
            null,
            null,
            null
        )

        cursor?.use {
            val numberIndex = it.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
            if (numberIndex < 0) return@use

            while (it.moveToNext()) {
                val rawNumber = it.getString(numberIndex).orEmpty()
                val normalized = normalizePhone(rawNumber)
                if (normalized.isNotBlank() && isLifenetUser(normalized)) {
                    deduped.add(normalized)
                }
            }
        }

        return deduped.toList()
    }

    fun getInviteIntent(number: String): Intent {
        return Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:$number")).apply {
            putExtra("sms_body", "LIFENET'e Katıl: lifenet://join")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    private fun normalizePhone(number: String): String {
        return number.filter { it.isDigit() || it == '+' }
    }

    private fun isLifenetUser(number: String): Boolean = false
}
