package org.avium.dialer.data

import android.Manifest
import android.app.role.RoleManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.BlockedNumberContract
import android.provider.CallLog
import android.provider.ContactsContract
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import android.telephony.PhoneNumberUtils
import android.telephony.SubscriptionManager
import android.telephony.TelephonyManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Calendar
import java.util.Locale

class DialerRepository(private val context: Context) {

    fun isDefaultDialer(): Boolean {
        val roleManager = context.getSystemService(RoleManager::class.java)
        if (roleManager != null && roleManager.isRoleAvailable(RoleManager.ROLE_DIALER)) {
            if (roleManager.isRoleHeld(RoleManager.ROLE_DIALER)) return true
        }
        val telecom = context.getSystemService(TelecomManager::class.java)
        return telecom?.defaultDialerPackage == context.packageName
    }

    fun hasCallLogPermission(): Boolean =
        context.checkSelfPermission(Manifest.permission.READ_CALL_LOG) ==
            PackageManager.PERMISSION_GRANTED

    fun hasContactsPermission(): Boolean =
        context.checkSelfPermission(Manifest.permission.READ_CONTACTS) ==
            PackageManager.PERMISSION_GRANTED

    fun hasPhoneStatePermission(): Boolean =
        context.checkSelfPermission(Manifest.permission.READ_PHONE_STATE) ==
            PackageManager.PERMISSION_GRANTED

    fun hasCallPhonePermission(): Boolean =
        context.checkSelfPermission(Manifest.permission.CALL_PHONE) ==
            PackageManager.PERMISSION_GRANTED

    fun hasRequiredPermissions(): Boolean =
        hasCallLogPermission() && hasContactsPermission() && hasCallPhonePermission()

    suspend fun loadSimAccounts(): List<SimAccountOption> = withContext(Dispatchers.IO) {
        if (!hasPhoneStatePermission()) return@withContext emptyList()
        runCatching {
            val telecom = context.getSystemService(TelecomManager::class.java)
                ?: return@withContext emptyList()
            val subMgr = context.getSystemService(SubscriptionManager::class.java)
            val subs = runCatching { subMgr?.activeSubscriptionInfoList.orEmpty() }
                .getOrDefault(emptyList())
            val handles = telecom.callCapablePhoneAccounts.orEmpty()

            handles.mapIndexed { idx, handle ->
                val account = runCatching { telecom.getPhoneAccount(handle) }.getOrNull()
                val matchingSub = subs.firstOrNull { sub ->
                    handle.id == sub.subscriptionId.toString() ||
                        (!sub.iccId.isNullOrBlank() && handle.id.contains(sub.iccId))
                } ?: subs.getOrNull(idx)

                val label = matchingSub?.displayName?.toString()?.takeIf { it.isNotBlank() }
                    ?: account?.label?.toString()?.takeIf { it.isNotBlank() }
                    ?: "SIM ${idx + 1}"
                val slot = (matchingSub?.simSlotIndex ?: idx) + 1
                val accent = (matchingSub?.iconTint?.takeIf { it != 0 })
                    ?: (account?.highlightColor?.takeIf { it != 0 })

                SimAccountOption(
                    handle = handle,
                    label = label,
                    slotIndex = slot,
                    accentColor = accent,
                )
            }
        }.getOrDefault(emptyList())
    }

    suspend fun loadCallLogs(simAccounts: List<SimAccountOption>): List<CallLogEntry> =
        withContext(Dispatchers.IO) {
            if (!hasCallLogPermission()) return@withContext emptyList()

            val simMap = simAccounts.associateBy({ it.handle.id }, { it.label })
            val todayStart = startOfDayMillis(0)
            val yesterdayStart = startOfDayMillis(-1)
            val countryIso = Locale.getDefault().country

            val projection = arrayOf(
                CallLog.Calls._ID,
                CallLog.Calls.NUMBER,
                CallLog.Calls.CACHED_NAME,
                CallLog.Calls.CACHED_PHOTO_URI,
                CallLog.Calls.CACHED_LOOKUP_URI,
                CallLog.Calls.TYPE,
                CallLog.Calls.DATE,
                CallLog.Calls.DURATION,
                CallLog.Calls.GEOCODED_LOCATION,
                CallLog.Calls.PHONE_ACCOUNT_ID,
                CallLog.Calls.NUMBER_PRESENTATION,
            )

            runCatching {
                val results = ArrayList<CallLogEntry>(64)
                context.contentResolver.query(
                    CallLog.Calls.CONTENT_URI,
                    projection,
                    null,
                    null,
                    "${CallLog.Calls.DATE} DESC",
                )?.use { cursor ->
                    val colId = cursor.getColumnIndex(CallLog.Calls._ID)
                    val colNum = cursor.getColumnIndex(CallLog.Calls.NUMBER)
                    val colName = cursor.getColumnIndex(CallLog.Calls.CACHED_NAME)
                    val colPhoto = cursor.getColumnIndex(CallLog.Calls.CACHED_PHOTO_URI)
                    val colLookup = cursor.getColumnIndex(CallLog.Calls.CACHED_LOOKUP_URI)
                    val colType = cursor.getColumnIndex(CallLog.Calls.TYPE)
                    val colDate = cursor.getColumnIndex(CallLog.Calls.DATE)
                    val colDuration = cursor.getColumnIndex(CallLog.Calls.DURATION)
                    val colGeo = cursor.getColumnIndex(CallLog.Calls.GEOCODED_LOCATION)
                    val colAccId = cursor.getColumnIndex(CallLog.Calls.PHONE_ACCOUNT_ID)
                    val colPres = cursor.getColumnIndex(CallLog.Calls.NUMBER_PRESENTATION)

                    var count = 0
                    while (cursor.moveToNext() && count < 300) {
                        val id = if (colId >= 0) cursor.getLong(colId) else count.toLong()
                        val number = if (colNum >= 0) cursor.getString(colNum).orEmpty().trim() else ""
                        val cachedName = if (colName >= 0) cursor.getString(colName)?.takeIf { it.isNotBlank() } else null
                        val photoUri = if (colPhoto >= 0) cursor.getString(colPhoto)?.takeIf { it.isNotBlank() } else null
                        val lookupUri = if (colLookup >= 0) cursor.getString(colLookup)?.takeIf { it.isNotBlank() } else null
                        val type = if (colType >= 0) cursor.getInt(colType) else CallLog.Calls.INCOMING_TYPE
                        val date = if (colDate >= 0) cursor.getLong(colDate) else 0L
                        val duration = if (colDuration >= 0) cursor.getLong(colDuration) else 0L
                        val geo = if (colGeo >= 0) cursor.getString(colGeo)?.takeIf { it.isNotBlank() } else null
                        val accId = if (colAccId >= 0) cursor.getString(colAccId) else null
                        val pres = if (colPres >= 0) cursor.getInt(colPres) else CallLog.Calls.PRESENTATION_ALLOWED

                        val formatted = if (number.isNotBlank()) {
                            runCatching { PhoneNumberUtils.formatNumber(number, countryIso) ?: number }
                                .getOrDefault(number)
                        } else {
                            ""
                        }

                        val bucket = when {
                            date >= todayStart -> DateBucket.TODAY
                            date >= yesterdayStart -> DateBucket.YESTERDAY
                            else -> DateBucket.EARLIER
                        }

                        val entry = CallLogEntry(
                            id = id,
                            number = number,
                            formattedNumber = formatted,
                            cachedName = cachedName,
                            photoUri = photoUri,
                            lookupUri = lookupUri,
                            callType = type,
                            dateMillis = date,
                            durationSeconds = duration,
                            geocodedLocation = geo,
                            simLabel = accId?.let { simMap[it] },
                            numberPresentation = pres,
                            dateBucket = bucket,
                        )
                        val prev = results.lastOrNull()
                        if (prev != null && canGroupConsecutive(prev, entry)) {
                            results[results.lastIndex] = prev.copy(
                                groupCount = prev.groupCount + 1,
                                groupedIds = prev.groupedIds + id,
                            )
                        } else {
                            results.add(entry)
                        }
                        count++
                    }
                }
                results
            }.getOrDefault(emptyList())
        }

    suspend fun loadContacts(): List<ContactItem> = withContext(Dispatchers.IO) {
        if (!hasContactsPermission()) return@withContext emptyList()
        val countryIso = Locale.getDefault().country

        val projection = arrayOf(
            ContactsContract.CommonDataKinds.Phone.CONTACT_ID,
            ContactsContract.CommonDataKinds.Phone.LOOKUP_KEY,
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME_PRIMARY,
            ContactsContract.CommonDataKinds.Phone.NUMBER,
            ContactsContract.CommonDataKinds.Phone.PHOTO_URI,
            ContactsContract.CommonDataKinds.Phone.STARRED,
        )

        runCatching {
            val grouped = LinkedHashMap<Long, MutableContactBuilder>()
            context.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                projection,
                null,
                null,
                "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME_PRIMARY} COLLATE LOCALIZED ASC",
            )?.use { cursor ->
                val colId = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.CONTACT_ID)
                val colKey = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.LOOKUP_KEY)
                val colName = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME_PRIMARY)
                val colNum = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
                val colPhoto = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.PHOTO_URI)
                val colStarred = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.STARRED)

                while (cursor.moveToNext()) {
                    val id = if (colId >= 0) cursor.getLong(colId) else continue
                    val rawNum = if (colNum >= 0) cursor.getString(colNum)?.trim().orEmpty() else ""
                    if (rawNum.isBlank()) continue
                    val lookupKey = if (colKey >= 0) cursor.getString(colKey).orEmpty() else ""
                    val name = if (colName >= 0) cursor.getString(colName)?.trim().orEmpty() else ""
                    val photoUri = if (colPhoto >= 0) cursor.getString(colPhoto)?.takeIf { it.isNotBlank() } else null
                    val starred = colStarred >= 0 && cursor.getInt(colStarred) == 1

                    val existing = grouped[id]
                    if (existing == null) {
                        val displayName = name.ifBlank { rawNum }
                        val lookupUri = ContactsContract.Contacts.getLookupUri(id, lookupKey)?.toString()
                            ?: Uri.withAppendedPath(ContactsContract.Contacts.CONTENT_URI, id.toString()).toString()
                        grouped[id] = MutableContactBuilder(
                            id = id,
                            lookupKey = lookupKey,
                            lookupUri = lookupUri,
                            displayName = displayName,
                            photoUri = photoUri,
                            isStarred = starred,
                            numbers = linkedSetOf(rawNum),
                        )
                    } else {
                        existing.numbers.add(rawNum)
                        if (existing.photoUri == null && photoUri != null) {
                            existing.photoUri = photoUri
                        }
                        if (starred) existing.isStarred = true
                    }
                }
            }

            grouped.values.map { b ->
                val primary = b.numbers.first()
                val formatted = runCatching {
                    PhoneNumberUtils.formatNumber(primary, countryIso) ?: primary
                }.getOrDefault(primary)
                val firstChar = b.displayName.firstOrNull()?.uppercaseChar()
                val letter = when {
                    firstChar == null -> "#"
                    firstChar in 'A'..'Z' -> firstChar.toString()
                    firstChar.isLetter() -> firstChar.toString()
                    else -> "#"
                }
                ContactItem(
                    id = b.id,
                    lookupKey = b.lookupKey,
                    lookupUri = b.lookupUri,
                    displayName = b.displayName,
                    primaryNumber = primary,
                    formattedPrimaryNumber = formatted,
                    allNumbers = b.numbers.toList(),
                    photoUri = b.photoUri,
                    isStarred = b.isStarred,
                    sortLetter = letter,
                )
            }
        }.getOrDefault(emptyList())
    }

    suspend fun deleteCallLogEntries(ids: List<Long>): Boolean = withContext(Dispatchers.IO) {
        if (ids.isEmpty()) return@withContext false
        if (context.checkSelfPermission(Manifest.permission.WRITE_CALL_LOG) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return@withContext false
        }
        runCatching {
            val placeholders = ids.joinToString(",") { "?" }
            val args = ids.map { it.toString() }.toTypedArray()
            val deleted = context.contentResolver.delete(
                CallLog.Calls.CONTENT_URI,
                "${CallLog.Calls._ID} IN ($placeholders)",
                args,
            )
            deleted > 0
        }.getOrDefault(false)
    }

    suspend fun deleteCallLogEntry(id: Long): Boolean = deleteCallLogEntries(listOf(id))

    suspend fun isNumberBlocked(number: String): Boolean = withContext(Dispatchers.IO) {
        if (number.isBlank()) return@withContext false
        runCatching {
            if (!BlockedNumberContract.canCurrentUserBlockNumbers(context)) return@withContext false
            BlockedNumberContract.isBlocked(context, number)
        }.getOrDefault(false)
    }

    suspend fun blockNumber(number: String): Boolean = withContext(Dispatchers.IO) {
        if (number.isBlank()) return@withContext false
        runCatching {
            if (!BlockedNumberContract.canCurrentUserBlockNumbers(context)) return@withContext false
            val values = ContentValues().apply {
                put(BlockedNumberContract.BlockedNumbers.COLUMN_ORIGINAL_NUMBER, number)
            }
            context.contentResolver.insert(BlockedNumberContract.BlockedNumbers.CONTENT_URI, values) != null
        }.getOrDefault(false)
    }

    suspend fun unblockNumber(number: String): Boolean = withContext(Dispatchers.IO) {
        if (number.isBlank()) return@withContext false
        runCatching {
            if (!BlockedNumberContract.canCurrentUserBlockNumbers(context)) return@withContext false
            BlockedNumberContract.unblock(context, number) > 0
        }.getOrDefault(false)
    }

    fun getDefaultOutgoingAccount(): PhoneAccountHandle? {
        if (!hasPhoneStatePermission()) return null
        return runCatching {
            val telecom = context.getSystemService(TelecomManager::class.java) ?: return null
            telecom.getDefaultOutgoingPhoneAccount("tel")
        }.getOrNull()
    }

    fun isEmergencyNumber(number: String): Boolean {
        val cleaned = number.trim()
        if (cleaned.isEmpty()) return false
        return runCatching {
            val tm = context.getSystemService(TelephonyManager::class.java)
            tm?.isEmergencyNumber(cleaned) == true
        }.getOrDefault(false)
    }

    fun handleSecretCodeIfMatched(input: String): Boolean {
        if (input.length <= 8 || !input.startsWith("*#*#") || !input.endsWith("#*#*")) {
            return false
        }
        val secretCode = input.substring(4, input.length - 4)
        if (secretCode.isEmpty()) return false
        return runCatching {
            val tm = context.getSystemService(TelephonyManager::class.java) ?: return false
            tm.sendDialerSpecialCode(secretCode)
            true
        }.getOrDefault(false)
    }

    fun placeCall(number: String, accountHandle: PhoneAccountHandle? = null): Boolean {
        val cleaned = number.trim()
        if (cleaned.isEmpty()) return false

        val telecom = context.getSystemService(TelecomManager::class.java)
        if (telecom != null && (cleaned.startsWith("*") || cleaned.startsWith("#")) && cleaned.endsWith("#")) {
            val mmiHandled = runCatching {
                if (accountHandle != null) {
                    telecom.handleMmi(cleaned, accountHandle)
                } else {
                    telecom.handleMmi(cleaned)
                }
            }.getOrDefault(false)
            if (mmiHandled) return true
        }

        val uri = Uri.fromParts("tel", cleaned, null)

        if (hasCallPhonePermission() && telecom != null) {
            val extras = Bundle().apply {
                if (accountHandle != null) {
                    putParcelable(TelecomManager.EXTRA_PHONE_ACCOUNT_HANDLE, accountHandle)
                }
            }
            val placed = runCatching {
                telecom.placeCall(uri, extras)
                true
            }.getOrDefault(false)
            if (placed) return true
        }

        val fallbackIntent = Intent(Intent.ACTION_DIAL, uri).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        return runCatching {
            context.startActivity(fallbackIntent)
            true
        }.getOrDefault(false)
    }

    fun getVoicemailNumber(): String? {
        if (!hasPhoneStatePermission()) return null
        return runCatching {
            val telecom = context.getSystemService(TelecomManager::class.java) ?: return null
            val candidates = buildList {
                telecom.getDefaultOutgoingPhoneAccount("tel")?.let { add(it) }
                telecom.callCapablePhoneAccounts.orEmpty().forEach { handle ->
                    if (!contains(handle)) add(handle)
                }
            }
            candidates.firstNotNullOfOrNull { handle ->
                runCatching { telecom.getVoiceMailNumber(handle)?.takeIf { it.isNotBlank() } }.getOrNull()
            }
        }.getOrNull()
    }

    private fun canGroupConsecutive(prev: CallLogEntry, next: CallLogEntry): Boolean {
        if (!prev.hasCallableNumber || !next.hasCallableNumber) return false
        if (prev.dateBucket != next.dateBucket) return false
        if (prev.callType != next.callType) return false
        val prevDigits = prev.number.filter { it.isDigit() || it == '+' }
        val nextDigits = next.number.filter { it.isDigit() || it == '+' }
        if (prevDigits.isEmpty() || nextDigits.isEmpty()) return false
        return prevDigits == nextDigits
    }

    private fun startOfDayMillis(dayOffset: Int): Long {
        val cal = Calendar.getInstance().apply {
            add(Calendar.DAY_OF_YEAR, dayOffset)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        return cal.timeInMillis
    }

    private class MutableContactBuilder(
        val id: Long,
        val lookupKey: String,
        val lookupUri: String,
        val displayName: String,
        var photoUri: String?,
        var isStarred: Boolean,
        val numbers: LinkedHashSet<String>,
    )
}
