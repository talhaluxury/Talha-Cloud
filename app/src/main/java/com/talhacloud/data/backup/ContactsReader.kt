package com.talhacloud.data.backup

import android.content.ContentResolver
import android.provider.ContactsContract
import android.provider.ContactsContract.CommonDataKinds.Email
import android.provider.ContactsContract.CommonDataKinds.Event
import android.provider.ContactsContract.CommonDataKinds.Note
import android.provider.ContactsContract.CommonDataKinds.Organization
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.provider.ContactsContract.CommonDataKinds.StructuredName
import android.provider.ContactsContract.CommonDataKinds.StructuredPostal
import com.talhacloud.domain.backup.ContactData
import javax.inject.Inject
import javax.inject.Singleton

/** Reads contacts from the system Contacts Provider. Caller must have checked READ_CONTACTS. */
@Singleton
class ContactsReader @Inject constructor() {

    private class Builder(val id: Long) {
        var displayName: String = ""
        var family: String? = null
        var given: String? = null
        var middle: String? = null
        var prefix: String? = null
        var suffix: String? = null
        val phones = mutableListOf<Pair<String, String>>()
        val emails = mutableListOf<String>()
        var org: String? = null
        var title: String? = null
        val addresses = mutableListOf<String>()
        var birthday: String? = null
        var note: String? = null

        fun build() = ContactData(
            displayName = displayName.ifBlank { listOfNotNull(given, family).joinToString(" ") },
            familyName = family, givenName = given, middleName = middle, prefix = prefix, suffix = suffix,
            phones = phones, emails = emails, organization = org, title = title,
            addresses = addresses, birthday = birthday, note = note,
        )
    }

    fun readAll(resolver: ContentResolver): List<ContactData> {
        val d = ContactsContract.Data.CONTENT_URI
        val projection = arrayOf(
            ContactsContract.Data.CONTACT_ID,
            ContactsContract.Data.DISPLAY_NAME_PRIMARY,
            ContactsContract.Data.MIMETYPE,
            ContactsContract.Data.DATA1,
            ContactsContract.Data.DATA2,
            ContactsContract.Data.DATA3,
            ContactsContract.Data.DATA4,
            ContactsContract.Data.DATA5,
            ContactsContract.Data.DATA6,
        )
        val mimeTypes = arrayOf(
            StructuredName.CONTENT_ITEM_TYPE, Phone.CONTENT_ITEM_TYPE, Email.CONTENT_ITEM_TYPE,
            Organization.CONTENT_ITEM_TYPE, StructuredPostal.CONTENT_ITEM_TYPE,
            Note.CONTENT_ITEM_TYPE, Event.CONTENT_ITEM_TYPE,
        )
        val selection = mimeTypes.joinToString(prefix = "${ContactsContract.Data.MIMETYPE} IN (", postfix = ")", separator = ",") { "?" }
        val byId = LinkedHashMap<Long, Builder>()
        resolver.query(d, projection, selection, mimeTypes, "${ContactsContract.Data.CONTACT_ID} ASC")?.use { c ->
            while (c.moveToNext()) {
                val id = c.getLong(0)
                val b = byId.getOrPut(id) { Builder(id) }
                if (b.displayName.isBlank()) b.displayName = c.getString(1).orEmpty()
                val data1 = c.getString(3)
                when (c.getString(2)) {
                    StructuredName.CONTENT_ITEM_TYPE -> {
                        b.given = c.getString(4); b.family = c.getString(5)
                        b.prefix = c.getString(6); b.middle = c.getString(7); b.suffix = c.getString(8)
                    }
                    Phone.CONTENT_ITEM_TYPE -> if (!data1.isNullOrBlank()) {
                        val type = when (c.getInt(4)) {
                            Phone.TYPE_MOBILE -> "CELL"
                            Phone.TYPE_HOME -> "HOME"
                            Phone.TYPE_WORK -> "WORK"
                            else -> "VOICE"
                        }
                        b.phones += data1 to type
                    }
                    Email.CONTENT_ITEM_TYPE -> if (!data1.isNullOrBlank()) b.emails += data1
                    Organization.CONTENT_ITEM_TYPE -> { b.org = data1; b.title = c.getString(6) }
                    StructuredPostal.CONTENT_ITEM_TYPE -> if (!data1.isNullOrBlank()) b.addresses += data1
                    Note.CONTENT_ITEM_TYPE -> b.note = data1
                    Event.CONTENT_ITEM_TYPE -> if (c.getInt(4) == Event.TYPE_BIRTHDAY) b.birthday = data1
                }
            }
        }
        return byId.values.map { it.build() }.filter { it.displayName.isNotBlank() || it.phones.isNotEmpty() || it.emails.isNotEmpty() }
    }
}
