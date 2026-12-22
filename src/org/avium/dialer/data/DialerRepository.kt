package org.avium.dialer.data

import android.Manifest
import android.app.role.RoleManager
import android.content.ComponentName
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.BlockedNumberContract
import android.provider.CallLog
import android.provider.ContactsContract
import android.provider.Settings
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import android.telecom.VideoProfile
import android.telephony.AccessNetworkConstants
import android.telephony.NetworkRegistrationInfo
import android.telephony.PhoneNumberUtils
import android.telephony.ServiceState
import android.telephony.SubscriptionManager
import android.telephony.TelephonyManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.avium.dialer.R
import org.avium.dialer.telecom.CallDisconnectError
import org.avium.dialer.telecom.CallNotificationManager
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

    fun hasWriteCallLogPermission(): Boolean =
        context.checkSelfPermission(Manifest.permission.WRITE_CALL_LOG) ==
            PackageManager.PERMISSION_GRANTED

    fun hasContactsPermission(): Boolean =
        context.checkSelfPermission(Manifest.permission.READ_CONTACTS) ==
            PackageManager.PERMISSION_GRANTED

    fun hasWriteContactsPermission(): Boolean =
        context.checkSelfPermission(Manifest.permission.WRITE_CONTACTS) ==
            PackageManager.PERMISSION_GRANTED

    fun hasPhoneStatePermission(): Boolean =
        context.checkSelfPermission(Manifest.permission.READ_PHONE_STATE) ==
            PackageManager.PERMISSION_GRANTED

    fun hasCallPhonePermission(): Boolean =
        context.checkSelfPermission(Manifest.permission.CALL_PHONE) ==
            PackageManager.PERMISSION_GRANTED

    fun hasRequiredPermissions(): Boolean =
        hasCallLogPermission() && hasContactsPermission() && hasCallPhonePermission()

    fun canManageBlockedNumbers(): Boolean = runCatching {
        BlockedNumberContract.canCurrentUserBlockNumbers(context)
    }.getOrDefault(false)

    suspend fun loadSimAccounts(): List<SimAccountOption> = withContext(Dispatchers.IO) {
        if (!hasPhoneStatePermission()) return@withContext emptyList()
        runCatching {
            val telecom = context.getSystemService(TelecomManager::class.java)
                ?: return@withContext emptyList()
            val subMgr = context.getSystemService(SubscriptionManager::class.java)
            val subs = runCatching { subMgr?.activeSubscriptionInfoList.orEmpty() }
                .getOrDefault(emptyList())
            val handles = telecom.callCapablePhoneAccounts.orEmpty()

            val raw = handles.mapIndexed { idx, handle ->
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
            }.sortedBy { it.slotIndex }

            if (raw.size <= 1) {
                raw.map { sim ->
                    sim.copy(accentColor = sim.accentColor ?: defaultSimAccentColor(sim.slotIndex))
                }
            } else {
                val palette = listOf(
                    0xFF1A73E8.toInt(),
                    0xFF00897B.toInt(),
                    0xFFE65100.toInt(),
                    0xFF7B1FA2.toInt(),
                )
                val usedColors = HashSet<Int>(raw.size)
                raw.map { sim ->
                    val candidate = sim.accentColor?.takeIf { it != 0 && usedColors.add(it) }
                    val distinct = candidate ?: run {
                        val preferred = defaultSimAccentColor(sim.slotIndex)
                        if (usedColors.add(preferred)) {
                            preferred
                        } else {
                            palette.firstOrNull { usedColors.add(it) } ?: preferred
                        }
                    }
                    sim.copy(accentColor = distinct)
                }
            }
        }.getOrDefault(emptyList())
    }

    suspend fun loadCallLogs(
        simAccounts: List<SimAccountOption>,
        contacts: List<ContactItem> = emptyList(),
    ): List<CallLogEntry> =
        withContext(Dispatchers.IO) {
            if (!hasCallLogPermission()) return@withContext emptyList()

            val simByAccountId = simAccounts.associateBy { it.handle.id }
            val telecom = context.getSystemService(TelecomManager::class.java)
            val contactByNormalizedNumber = HashMap<String, ContactItem>(contacts.size * 2)
            val contactByShortNumber = HashMap<String, ContactItem>()
            for (c in contacts) {
                for (num in c.allNumbers) {
                    val digits = T9Matcher.normalizeChinaPhoneDigits(num)
                    if (digits.length >= 7) {
                        val key = if (digits.length > 10) digits.takeLast(10) else digits
                        contactByNormalizedNumber.putIfAbsent(key, c)
                    } else if (digits.length >= 3) {
                        contactByShortNumber.putIfAbsent(digits, c)
                    }
                }
            }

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
                CallLog.Calls.PHONE_ACCOUNT_COMPONENT_NAME,
                CallLog.Calls.NUMBER_PRESENTATION,
            )

            runCatching {
                val results = ArrayList<CallLogEntry>(128)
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
                    val colAccComp = cursor.getColumnIndex(CallLog.Calls.PHONE_ACCOUNT_COMPONENT_NAME)
                    val colPres = cursor.getColumnIndex(CallLog.Calls.NUMBER_PRESENTATION)

                    val resolvedAccountLabels = HashMap<String, String?>()

                    var count = 0
                    while (cursor.moveToNext() && count < 1000) {
                        val id = if (colId >= 0) cursor.getLong(colId) else count.toLong()
                        val number = if (colNum >= 0) cursor.getString(colNum).orEmpty().trim() else ""
                        var cachedName = if (colName >= 0) cursor.getString(colName)?.takeIf { it.isNotBlank() } else null
                        var photoUri = if (colPhoto >= 0) cursor.getString(colPhoto)?.takeIf { it.isNotBlank() } else null
                        var lookupUri = if (colLookup >= 0) cursor.getString(colLookup)?.takeIf { it.isNotBlank() } else null
                        val type = if (colType >= 0) cursor.getInt(colType) else CallLog.Calls.INCOMING_TYPE
                        val date = if (colDate >= 0) cursor.getLong(colDate) else 0L
                        val duration = if (colDuration >= 0) cursor.getLong(colDuration) else 0L
                        val geo = if (colGeo >= 0) cursor.getString(colGeo)?.takeIf { it.isNotBlank() } else null
                        val accId = if (colAccId >= 0) cursor.getString(colAccId)?.takeIf { it.isNotBlank() } else null
                        val accComp = if (colAccComp >= 0) cursor.getString(colAccComp)?.takeIf { it.isNotBlank() } else null
                        val pres = if (colPres >= 0) cursor.getInt(colPres) else CallLog.Calls.PRESENTATION_ALLOWED

                        // Always prefer fresh contact name/photo/lookupUri when matched (including short numbers >= 3 digits)
                        if (pres == CallLog.Calls.PRESENTATION_ALLOWED && number.isNotBlank()) {
                            val digits = T9Matcher.normalizeChinaPhoneDigits(number)
                            val matchedContact = when {
                                digits.length >= 7 -> contactByNormalizedNumber[if (digits.length > 10) digits.takeLast(10) else digits]
                                digits.length >= 3 -> contactByShortNumber[digits]
                                else -> null
                            }
                            if (matchedContact != null) {
                                cachedName = matchedContact.displayName
                                photoUri = matchedContact.photoUri ?: photoUri
                                lookupUri = matchedContact.lookupUri
                            }
                        }

                        val matchedSim = accId?.let { accountId ->
                            simByAccountId[accountId]
                                ?: simAccounts.firstOrNull { opt ->
                                    opt.handle.id.contains(accountId) || accountId.contains(opt.handle.id)
                                }
                        }
                        val simLabel = matchedSim?.label ?: accId?.let { accountId ->
                            resolvedAccountLabels.getOrPut("$accComp|$accountId") {
                                if (telecom != null && accComp != null) {
                                    runCatching {
                                        val cn = ComponentName.unflattenFromString(accComp)
                                            ?: return@runCatching null
                                        telecom.getPhoneAccount(PhoneAccountHandle(cn, accountId))
                                            ?.label?.toString()?.takeIf { it.isNotBlank() }
                                    }.getOrNull()
                                } else {
                                    null
                                }
                            }
                        }
                        val resolvedSim = matchedSim ?: simLabel?.let { lbl ->
                            simAccounts.firstOrNull { it.label == lbl }
                        }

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

                        val isSavedContact = !lookupUri.isNullOrBlank()
                        val resolvedGeo = if (pres == CallLog.Calls.PRESENTATION_ALLOWED && number.isNotBlank()) {
                            PhoneIntelligence.resolveAttribution(context, number, geo)
                        } else {
                            geo
                        }
                        val callerId = if (pres == CallLog.Calls.PRESENTATION_ALLOWED && number.isNotBlank()) {
                            PhoneIntelligence.resolveCallerId(context, number, isInContacts = isSavedContact)
                        } else {
                            null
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
                            geocodedLocation = resolvedGeo,
                            simLabel = simLabel,
                            numberPresentation = pres,
                            dateBucket = bucket,
                            simSlotIndex = resolvedSim?.slotIndex,
                            simAccentColor = resolvedSim?.accentColor,
                            rawGeocodedLocation = geo,
                            callerId = callerId,
                        )
                        results.add(entry)
                        count++
                    }
                }
                T9Matcher.warmUpCache(results.mapNotNull { it.cachedName })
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
            ContactsContract.CommonDataKinds.Phone.TYPE,
            ContactsContract.CommonDataKinds.Phone.LABEL,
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
                val colType = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.TYPE)
                val colLabel = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.LABEL)
                val colPhoto = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.PHOTO_URI)
                val colStarred = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.STARRED)

                while (cursor.moveToNext()) {
                    val id = if (colId >= 0) cursor.getLong(colId) else continue
                    val rawNum = if (colNum >= 0) cursor.getString(colNum)?.trim().orEmpty() else ""
                    if (rawNum.isBlank()) continue
                    val lookupKey = if (colKey >= 0) cursor.getString(colKey).orEmpty() else ""
                    val name = if (colName >= 0) cursor.getString(colName)?.trim().orEmpty() else ""
                    val phoneType = if (colType >= 0) cursor.getInt(colType) else ContactsContract.CommonDataKinds.Phone.TYPE_OTHER
                    val customLabel = if (colLabel >= 0) cursor.getString(colLabel) else null
                    val typeLabel = runCatching {
                        ContactsContract.CommonDataKinds.Phone.getTypeLabel(
                            context.resources,
                            phoneType,
                            customLabel,
                        )?.toString().orEmpty()
                    }.getOrDefault("")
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
                            numbers = linkedMapOf(rawNum to typeLabel),
                        )
                    } else {
                        existing.numbers.putIfAbsent(rawNum, typeLabel)
                        if (existing.photoUri == null && photoUri != null) {
                            existing.photoUri = photoUri
                        }
                        if (starred) existing.isStarred = true
                    }
                }
            }

            grouped.values.map { b ->
                val primary = b.numbers.keys.first()
                val formatted = runCatching {
                    PhoneNumberUtils.formatNumber(primary, countryIso) ?: primary
                }.getOrDefault(primary)
                val letter = T9Matcher.sortInitialFor(b.displayName)
                ContactItem(
                    id = b.id,
                    lookupKey = b.lookupKey,
                    lookupUri = b.lookupUri,
                    displayName = b.displayName,
                    primaryNumber = primary,
                    formattedPrimaryNumber = formatted,
                    allNumbers = b.numbers.keys.toList(),
                    labeledNumbers = b.numbers.entries.map { ContactPhoneNumber(it.key, it.value) },
                    photoUri = b.photoUri,
                    isStarred = b.isStarred,
                    sortLetter = letter,
                )
            }.sortedWith(
                compareBy<ContactItem>(
                    { if (it.sortLetter == "#") 1 else 0 },
                    { it.sortLetter },
                    { T9Matcher.sortKeyFor(it.displayName) },
                ),
            )
        }.getOrDefault(emptyList())
    }

    suspend fun setContactStarred(contactId: Long, starred: Boolean): Boolean = withContext(Dispatchers.IO) {
        if (!hasWriteContactsPermission()) return@withContext false
        runCatching {
            val values = ContentValues().apply {
                put(ContactsContract.Contacts.STARRED, if (starred) 1 else 0)
            }
            val uri = Uri.withAppendedPath(ContactsContract.Contacts.CONTENT_URI, contactId.toString())
            context.contentResolver.update(uri, values, null, null) > 0
        }.getOrDefault(false)
    }

    suspend fun markMissedCallsRead() = withContext(Dispatchers.IO) {
        CallNotificationManager.cancelAllMissedCallNotifications(context)
        runCatching {
            context.getSystemService(TelecomManager::class.java)?.cancelMissedCallsNotification()
        }
        if (!hasWriteCallLogPermission()) return@withContext
        runCatching {
            val values = ContentValues().apply {
                put(CallLog.Calls.NEW, 0)
                put(CallLog.Calls.IS_READ, 1)
            }
            context.contentResolver.update(
                CallLog.Calls.CONTENT_URI,
                values,
                "${CallLog.Calls.TYPE} = ? AND (${CallLog.Calls.NEW} = 1 OR ${CallLog.Calls.IS_READ} = 0 OR ${CallLog.Calls.IS_READ} IS NULL)",
                arrayOf(CallLog.Calls.MISSED_TYPE.toString()),
            )
        }
    }

    suspend fun deleteCallLogEntries(ids: List<Long>): Boolean = withContext(Dispatchers.IO) {
        if (ids.isEmpty() || !hasWriteCallLogPermission()) return@withContext false
        runCatching {
            var totalDeleted = 0
            ids.distinct().chunked(200).forEach { chunk ->
                val placeholders = chunk.joinToString(",") { "?" }
                val args = chunk.map { it.toString() }.toTypedArray()
                totalDeleted += context.contentResolver.delete(
                    CallLog.Calls.CONTENT_URI,
                    "${CallLog.Calls._ID} IN ($placeholders)",
                    args,
                )
            }
            totalDeleted > 0
        }.getOrDefault(false)
    }

    suspend fun deleteCallLogEntry(id: Long): Boolean = deleteCallLogEntries(listOf(id))

    suspend fun clearAllCallLogs(): Boolean = withContext(Dispatchers.IO) {
        if (!hasWriteCallLogPermission()) return@withContext false
        runCatching {
            context.contentResolver.delete(CallLog.Calls.CONTENT_URI, null, null) >= 0
        }.getOrDefault(false)
    }

    suspend fun loadBlockedNumbers(): List<BlockedNumberItem> = withContext(Dispatchers.IO) {
        if (!canManageBlockedNumbers()) return@withContext emptyList()
        val countryIso = Locale.getDefault().country
        runCatching {
            val list = ArrayList<BlockedNumberItem>()
            context.contentResolver.query(
                BlockedNumberContract.BlockedNumbers.CONTENT_URI,
                arrayOf(
                    BlockedNumberContract.BlockedNumbers.COLUMN_ID,
                    BlockedNumberContract.BlockedNumbers.COLUMN_ORIGINAL_NUMBER,
                ),
                null,
                null,
                "${BlockedNumberContract.BlockedNumbers.COLUMN_ID} DESC",
            )?.use { cursor ->
                val colId = cursor.getColumnIndex(BlockedNumberContract.BlockedNumbers.COLUMN_ID)
                val colNum = cursor.getColumnIndex(BlockedNumberContract.BlockedNumbers.COLUMN_ORIGINAL_NUMBER)
                while (cursor.moveToNext()) {
                    val id = if (colId >= 0) cursor.getLong(colId) else continue
                    val raw = if (colNum >= 0) cursor.getString(colNum)?.trim().orEmpty() else ""
                    if (raw.isBlank()) continue
                    val formatted = runCatching { PhoneNumberUtils.formatNumber(raw, countryIso) ?: raw }
                        .getOrDefault(raw)
                    list.add(BlockedNumberItem(id = id, originalNumber = raw, formattedNumber = formatted))
                }
            }
            list
        }.getOrDefault(emptyList())
    }

    suspend fun isNumberBlocked(number: String): Boolean = withContext(Dispatchers.IO) {
        if (number.isBlank()) return@withContext false
        runCatching {
            if (!BlockedNumberContract.canCurrentUserBlockNumbers(context)) return@withContext false
            BlockedNumberContract.isBlocked(context, number)
        }.getOrDefault(false)
    }

    suspend fun blockNumber(number: String): Boolean = withContext(Dispatchers.IO) {
        val cleaned = number.trim()
        if (cleaned.isEmpty()) return@withContext false
        runCatching {
            if (!BlockedNumberContract.canCurrentUserBlockNumbers(context)) return@withContext false
            val values = ContentValues().apply {
                put(BlockedNumberContract.BlockedNumbers.COLUMN_ORIGINAL_NUMBER, cleaned)
            }
            context.contentResolver.insert(BlockedNumberContract.BlockedNumbers.CONTENT_URI, values) != null
        }.getOrDefault(false)
    }

    suspend fun unblockNumber(number: String): Boolean = withContext(Dispatchers.IO) {
        val cleaned = number.trim()
        if (cleaned.isEmpty()) return@withContext false
        runCatching {
            if (!BlockedNumberContract.canCurrentUserBlockNumbers(context)) return@withContext false
            BlockedNumberContract.unblock(context, cleaned) > 0
        }.getOrDefault(false)
    }

    fun getDefaultOutgoingAccount(): PhoneAccountHandle? {
        if (!hasPhoneStatePermission()) return null
        return runCatching {
            val telecom = context.getSystemService(TelecomManager::class.java) ?: return null
            telecom.getDefaultOutgoingPhoneAccount("tel")
        }.getOrNull()
    }

    @Suppress("DEPRECATION")
    fun isEmergencyNumber(number: String): Boolean {
        val cleaned = stripDialSeparators(number)
        if (cleaned.isEmpty()) return false
        val byTelephony = runCatching {
            val tm = context.getSystemService(TelephonyManager::class.java)
            tm?.isEmergencyNumber(cleaned) == true
        }.getOrDefault(false)
        if (byTelephony) return true
        val byUtils = runCatching {
            PhoneNumberUtils.isEmergencyNumber(cleaned)
        }.getOrDefault(false)
        if (byUtils) return true
        return PhoneIntelligence.isEmergencyFallback(cleaned)
    }

    fun isMmiOrUssdCode(number: String): Boolean {
        val cleaned = stripDialSeparators(number)
        return cleaned.length >= 3 &&
            (cleaned.startsWith("*") || cleaned.startsWith("#")) &&
            cleaned.endsWith("#")
    }

    fun handleAutoTriggerCodeIfMatched(input: String): Boolean {
        val cleaned = stripDialSeparators(input)
        if (cleaned == "*#06#") {
            val telecom = context.getSystemService(TelecomManager::class.java)
            if (telecom != null) {
                val handled = runCatching { telecom.handleMmi(cleaned) }.getOrDefault(false)
                if (handled) return true
            }
        }
        return handleSecretCodeIfMatched(cleaned)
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

    fun placeCall(number: String, accountHandle: PhoneAccountHandle? = null, isVideo: Boolean = false): PlaceCallResult {
        val cleaned = stripDialSeparators(number)
        if (cleaned.isEmpty()) return PlaceCallResult.FAILED

        val telecom = context.getSystemService(TelecomManager::class.java)
        val emergency = isEmergencyNumber(cleaned)

        // Handle MMI / USSD codes such as *#06#, *#21#, etc.
        if (telecom != null && (cleaned.startsWith("*") || cleaned.startsWith("#")) && cleaned.endsWith("#")) {
            val mmiHandled = runCatching {
                if (accountHandle != null) {
                    telecom.handleMmi(cleaned, accountHandle)
                } else {
                    telecom.handleMmi(cleaned)
                }
            }.getOrDefault(false)
            if (mmiHandled) return PlaceCallResult.PLACED
        }

        val uri = Uri.fromParts("tel", cleaned, null)

        // Emergency numbers must always be placed directly even if CALL_PHONE runtime permission is revoked.
        if (!emergency && !hasCallPhonePermission()) {
            return PlaceCallResult.PERMISSION_REQUIRED
        }

        if (emergency) {
            val hasPrivileged = context.checkSelfPermission("android.permission.CALL_PRIVILEGED") ==
                PackageManager.PERMISSION_GRANTED
            // 1. Direct Telecom / ACTION_CALL_EMERGENCY ONLY when CALL_PRIVILEGED is actually granted.
            // Without CALL_PRIVILEGED (e.g. sideloaded APK), Telecom silently drops tel:112 without throwing.
            if (hasPrivileged) {
                if (telecom != null) {
                    val placed = runCatching {
                        val extras = Bundle().apply {
                            if (accountHandle != null) {
                                putParcelable(TelecomManager.EXTRA_PHONE_ACCOUNT_HANDLE, accountHandle)
                            }
                        }
                        telecom.placeCall(uri, extras)
                        true
                    }.getOrDefault(false)
                    if (placed) return PlaceCallResult.PLACED
                }
                val directEm = Intent(Intent.ACTION_CALL_EMERGENCY, uri).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK
                }
                if (runCatching { context.startActivity(directEm); true }.getOrDefault(false)) {
                    return PlaceCallResult.PLACED
                }
            }

            // 2. Non-privileged or privileged fallback: hand off to system Emergency Dialer / system dialer
            val handoffActions = listOf(
                "com.android.phone.EmergencyDialer.DIAL",
                "android.intent.action.DIAL_EMERGENCY",
                Intent.ACTION_DIAL,
                Intent.ACTION_CALL_EMERGENCY,
            )
            for (action in handoffActions) {
                if (launchNonSelfEmergencyHandler(action, uri)) {
                    return PlaceCallResult.HANDED_OFF_EMERGENCY
                }
            }
            return PlaceCallResult.FAILED
        }

        if (telecom != null) {
            val extras = Bundle().apply {
                if (accountHandle != null) {
                    putParcelable(TelecomManager.EXTRA_PHONE_ACCOUNT_HANDLE, accountHandle)
                }
                if (isVideo) {
                    putInt(
                        TelecomManager.EXTRA_START_CALL_WITH_VIDEO_STATE,
                        VideoProfile.STATE_BIDIRECTIONAL,
                    )
                }
            }
            val placed = runCatching {
                telecom.placeCall(uri, extras)
                true
            }.getOrDefault(false)
            if (placed) return PlaceCallResult.PLACED
        }

        val callIntent = Intent(Intent.ACTION_CALL, uri).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
            if (accountHandle != null) {
                putExtra(TelecomManager.EXTRA_PHONE_ACCOUNT_HANDLE, accountHandle)
            }
            if (isVideo) {
                putExtra(
                    TelecomManager.EXTRA_START_CALL_WITH_VIDEO_STATE,
                    VideoProfile.STATE_BIDIRECTIONAL,
                )
            }
        }
        val started = runCatching {
            context.startActivity(callIntent)
            true
        }.getOrDefault(false)
        return if (started) PlaceCallResult.PLACED else PlaceCallResult.FAILED
    }

    fun placeVoicemailCall(accountHandle: PhoneAccountHandle? = null): PlaceCallResult {
        val vmNumber = getVoicemailNumber()
        if (!vmNumber.isNullOrBlank()) {
            return placeCall(vmNumber, accountHandle)
        }
        if (!hasCallPhonePermission()) {
            return PlaceCallResult.PERMISSION_REQUIRED
        }
        val telecom = context.getSystemService(TelecomManager::class.java) ?: return PlaceCallResult.FAILED
        val uri = Uri.fromParts("voicemail", "", null)
        val extras = Bundle().apply {
            if (accountHandle != null) {
                putParcelable(TelecomManager.EXTRA_PHONE_ACCOUNT_HANDLE, accountHandle)
            }
        }
        val placed = runCatching {
            telecom.placeCall(uri, extras)
            true
        }.getOrDefault(false)
        return if (placed) PlaceCallResult.PLACED else PlaceCallResult.FAILED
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

    private fun launchNonSelfEmergencyHandler(action: String, uri: Uri): Boolean {
        val pm = context.packageManager
        val baseIntent = Intent(action, uri)
        val candidates = runCatching {
            val defaultMatches = pm.queryIntentActivities(baseIntent, PackageManager.MATCH_DEFAULT_ONLY)
            if (defaultMatches.isNotEmpty()) {
                defaultMatches
            } else {
                pm.queryIntentActivities(baseIntent, 0)
            }
        }.getOrDefault(emptyList())
            .filter { ri ->
                ri.activityInfo != null &&
                    ri.activityInfo.packageName != context.packageName &&
                    ri.activityInfo.exported
            }
            .sortedWith(
                compareByDescending<android.content.pm.ResolveInfo> { ri ->
                    val flags = ri.activityInfo.applicationInfo?.flags ?: 0
                    (flags and (ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP)) != 0
                }.thenBy { ri ->
                    when (ri.activityInfo.packageName) {
                        "com.android.phone", "com.android.emergency" -> 0
                        "com.google.android.dialer", "com.android.dialer" -> 1
                        "com.android.contacts", "com.miui.contacts" -> 2
                        else -> 3
                    }
                },
            )

        for (ri in candidates) {
            val ai = ri.activityInfo
            val explicit = Intent(action, uri).apply {
                component = ComponentName(ai.packageName, ai.name)
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            if (runCatching { context.startActivity(explicit); true }.getOrDefault(false)) {
                return true
            }
        }

        // For system emergency dialer actions where package visibility may hide queryIntentActivities,
        // try direct implicit launch only for non-ACTION_DIAL emergency actions (never loop ACTION_DIAL to self).
        if (action == "com.android.phone.EmergencyDialer.DIAL" ||
            action == "android.intent.action.DIAL_EMERGENCY"
        ) {
            val implicit = Intent(action, uri).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            val resolved = runCatching { pm.resolveActivity(implicit, PackageManager.MATCH_DEFAULT_ONLY) }.getOrNull()
            if (resolved?.activityInfo?.packageName != context.packageName) {
                if (runCatching { context.startActivity(implicit); true }.getOrDefault(false)) {
                    return true
                }
            }
        }
        return false
    }

    fun diagnosePreCallNetwork(accountHandle: PhoneAccountHandle? = null): CallDisconnectError? {
        val title = context.getString(R.string.incall_error_dialog_title)

        // 1. Airplane mode
        val airplaneOn = runCatching {
            Settings.Global.getInt(context.contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0) != 0
        }.getOrDefault(false)
        if (airplaneOn) {
            return CallDisconnectError(
                title = title,
                message = context.getString(R.string.incall_error_airplane_mode),
                showNetworkSettings = true,
                canRetryAnyway = false,
            )
        }

        val tm = context.getSystemService(TelephonyManager::class.java) ?: return null
        val sm = context.getSystemService(SubscriptionManager::class.java)

        // 2. Active SIM check
        val hasPhoneState = hasPhoneStatePermission()
        val activeSubCount = if (hasPhoneState) {
            runCatching { sm?.activeSubscriptionInfoCount ?: -1 }.getOrDefault(-1)
        } else {
            -1
        }
        val simState = runCatching { tm.simState }.getOrDefault(TelephonyManager.SIM_STATE_UNKNOWN)
        if ((activeSubCount == 0 && simState != TelephonyManager.SIM_STATE_READY) ||
            (activeSubCount <= 0 && simState == TelephonyManager.SIM_STATE_ABSENT)
        ) {
            return CallDisconnectError(
                title = title,
                message = context.getString(R.string.incall_error_no_sim),
                showNetworkSettings = true,
                canRetryAnyway = false,
            )
        }

        // 3. Resolve subscription-specific TelephonyManager
        val resolvedSubId = resolveSubIdForAccount(tm, sm, accountHandle)
        val subTm = if (SubscriptionManager.isValidSubscriptionId(resolvedSubId)) {
            runCatching { tm.createForSubscriptionId(resolvedSubId) }.getOrDefault(tm)
        } else {
            tm
        }

        val ss = runCatching { subTm.serviceState }.getOrNull() ?: return null
        val imsRegistered: Boolean? = runCatching { subTm.isImsRegistered }.getOrNull()
        val wlanPsRegistered = runCatching {
            ss.getNetworkRegistrationInfo(
                NetworkRegistrationInfo.DOMAIN_PS,
                AccessNetworkConstants.TRANSPORT_TYPE_WLAN,
            )?.isRegistered == true
        }.getOrDefault(false)

        when (ss.state) {
            ServiceState.STATE_POWER_OFF -> {
                return CallDisconnectError(
                    title = title,
                    message = context.getString(R.string.incall_error_airplane_mode),
                    showNetworkSettings = true,
                    canRetryAnyway = false,
                )
            }
            ServiceState.STATE_EMERGENCY_ONLY -> {
                if (imsRegistered != true && !wlanPsRegistered) {
                    return CallDisconnectError(
                        title = title,
                        message = context.getString(R.string.incall_error_emergency_only),
                        showNetworkSettings = true,
                        canRetryAnyway = false,
                    )
                }
            }
            ServiceState.STATE_OUT_OF_SERVICE -> {
                if (imsRegistered != true && !wlanPsRegistered) {
                    return CallDisconnectError(
                        title = title,
                        message = context.getString(R.string.precall_error_out_of_service),
                        showNetworkSettings = true,
                        canRetryAnyway = true,
                    )
                }
            }
        }

        // 4. CS voice / VoLTE IMS registration check (e.g., LTE/5G data bars visible without VoLTE/IMS)
        val csReg = runCatching {
            ss.getNetworkRegistrationInfo(
                NetworkRegistrationInfo.DOMAIN_CS,
                AccessNetworkConstants.TRANSPORT_TYPE_WWAN,
            )
        }.getOrNull()
        val psReg = runCatching {
            ss.getNetworkRegistrationInfo(
                NetworkRegistrationInfo.DOMAIN_PS,
                AccessNetworkConstants.TRANSPORT_TYPE_WWAN,
            )
        }.getOrNull()
        val csRegistered = csReg?.isRegistered == true
        val psRegistered = psReg?.isRegistered == true

        if (!csRegistered && (imsRegistered == false || ss.state != ServiceState.STATE_IN_SERVICE)) {
            if (psRegistered || imsRegistered == false) {
                return CallDisconnectError(
                    title = title,
                    message = context.getString(R.string.precall_error_ims_unregistered),
                    showNetworkSettings = true,
                    canRetryAnyway = true,
                )
            }
        }

        return null
    }

    private fun resolveSubIdForAccount(
        tm: TelephonyManager,
        sm: SubscriptionManager?,
        accountHandle: PhoneAccountHandle?,
    ): Int {
        if (accountHandle != null) {
            val fromTm = runCatching { tm.getSubscriptionId(accountHandle) }
                .getOrDefault(SubscriptionManager.INVALID_SUBSCRIPTION_ID)
            if (SubscriptionManager.isValidSubscriptionId(fromTm)) return fromTm
            if (hasPhoneStatePermission()) {
                val subs = runCatching { sm?.activeSubscriptionInfoList.orEmpty() }.getOrDefault(emptyList())
                val matched = subs.firstOrNull { sub ->
                    accountHandle.id == sub.subscriptionId.toString() ||
                        (!sub.iccId.isNullOrBlank() && accountHandle.id.contains(sub.iccId))
                }
                if (matched != null) return matched.subscriptionId
            }
        }
        val defaultVoice = runCatching { SubscriptionManager.getDefaultVoiceSubscriptionId() }
            .getOrDefault(SubscriptionManager.INVALID_SUBSCRIPTION_ID)
        return defaultVoice
    }

    private fun stripDialSeparators(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ""
        val sb = StringBuilder(trimmed.length)
        for (ch in trimmed) {
            if (ch.isDigit() || ch == '+' || ch == '*' || ch == '#' || ch == ',' || ch == ';') {
                sb.append(ch)
            }
        }
        return sb.toString()
    }

    private fun defaultSimAccentColor(slotIndex: Int): Int = when (slotIndex) {
        1 -> 0xFF1A73E8.toInt()
        2 -> 0xFF00897B.toInt()
        else -> 0xFFE65100.toInt()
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
        val numbers: LinkedHashMap<String, String>,
    )
}

object PhoneIntelligence {

    private data class OfficialHotline(
        val zhName: String,
        val enName: String,
        val kind: CallerIdKind,
    )

    private val EMERGENCY_FALLBACK_SET = setOf(
        "112", "911", "999", "000", "110", "119", "120", "122", "118",
    )

    private val OFFICIAL_CN_HOTLINES: Map<String, OfficialHotline> = mapOf(
        "10086" to OfficialHotline("中国移动", "China Mobile", CallerIdKind.CARRIER),
        "1008611" to OfficialHotline("中国移动话费查询", "China Mobile Balance", CallerIdKind.CARRIER),
        "10085" to OfficialHotline("中国移动营销服务", "China Mobile Service", CallerIdKind.CARRIER),
        "10088" to OfficialHotline("中国移动VIP客服", "China Mobile VIP", CallerIdKind.CARRIER),
        "10010" to OfficialHotline("中国联通", "China Unicom", CallerIdKind.CARRIER),
        "10011" to OfficialHotline("中国联通充值专线", "China Unicom Recharge", CallerIdKind.CARRIER),
        "10016" to OfficialHotline("中国联通外呼服务", "China Unicom Service", CallerIdKind.CARRIER),
        "10018" to OfficialHotline("中国联通VIP客服", "China Unicom VIP", CallerIdKind.CARRIER),
        "10000" to OfficialHotline("中国电信", "China Telecom", CallerIdKind.CARRIER),
        "10001" to OfficialHotline("中国电信自助服务", "China Telecom Self-Service", CallerIdKind.CARRIER),
        "10009" to OfficialHotline("中国电信服务热线", "China Telecom Service", CallerIdKind.CARRIER),
        "10099" to OfficialHotline("中国广电", "China Broadnet", CallerIdKind.CARRIER),
        "1009911" to OfficialHotline("中国广电自助服务", "China Broadnet Service", CallerIdKind.CARRIER),
        "10039" to OfficialHotline("蜗牛移动", "Snail Mobile", CallerIdKind.CARRIER),
        "10029" to OfficialHotline("小米移动", "Xiaomi Mobile", CallerIdKind.CARRIER),
        "10035" to OfficialHotline("阿里通信", "Ali Telecom", CallerIdKind.CARRIER),
        "10026" to OfficialHotline("京东通信", "JD Telecom", CallerIdKind.CARRIER),
        "95588" to OfficialHotline("中国工商银行", "ICBC", CallerIdKind.BANK),
        "95533" to OfficialHotline("中国建设银行", "CCB", CallerIdKind.BANK),
        "95599" to OfficialHotline("中国农业银行", "ABC", CallerIdKind.BANK),
        "95566" to OfficialHotline("中国银行", "Bank of China", CallerIdKind.BANK),
        "95555" to OfficialHotline("招商银行", "China Merchants Bank", CallerIdKind.BANK),
        "95559" to OfficialHotline("交通银行", "Bank of Communications", CallerIdKind.BANK),
        "95580" to OfficialHotline("中国邮政储蓄银行", "PSBC", CallerIdKind.BANK),
        "95508" to OfficialHotline("广发银行", "China Guangfa Bank", CallerIdKind.BANK),
        "95511" to OfficialHotline("中国平安", "Ping An", CallerIdKind.BANK),
        "95561" to OfficialHotline("兴业银行", "Industrial Bank", CallerIdKind.BANK),
        "95528" to OfficialHotline("浦发银行", "SPD Bank", CallerIdKind.BANK),
        "95558" to OfficialHotline("中信银行", "CITIC Bank", CallerIdKind.BANK),
        "95595" to OfficialHotline("中国光大银行", "Everbright Bank", CallerIdKind.BANK),
        "95568" to OfficialHotline("中国民生银行", "Minsheng Bank", CallerIdKind.BANK),
        "95577" to OfficialHotline("华夏银行", "Huaxia Bank", CallerIdKind.BANK),
        "95516" to OfficialHotline("中国银联", "China UnionPay", CallerIdKind.BANK),
        "95526" to OfficialHotline("北京银行", "Bank of Beijing", CallerIdKind.BANK),
        "95594" to OfficialHotline("上海银行", "Bank of Shanghai", CallerIdKind.BANK),
        "95574" to OfficialHotline("宁波银行", "Bank of Ningbo", CallerIdKind.BANK),
        "95398" to OfficialHotline("杭州银行", "Bank of Hangzhou", CallerIdKind.BANK),
        "95302" to OfficialHotline("南京银行", "Bank of Nanjing", CallerIdKind.BANK),
        "95319" to OfficialHotline("江苏银行", "Bank of Jiangsu", CallerIdKind.BANK),
        "95527" to OfficialHotline("浙商银行", "CZBank", CallerIdKind.BANK),
        "95541" to OfficialHotline("渤海银行", "Bohai Bank", CallerIdKind.BANK),
        "95395" to OfficialHotline("恒丰银行", "Evergrowing Bank", CallerIdKind.BANK),
        "95384" to OfficialHotline("重庆银行", "Bank of Chongqing", CallerIdKind.BANK),
        "95315" to OfficialHotline("徽商银行", "Huishang Bank", CallerIdKind.BANK),
        "95379" to OfficialHotline("成都银行", "Bank of Chengdu", CallerIdKind.BANK),
        "95367" to OfficialHotline("天津银行", "Bank of Tianjin", CallerIdKind.BANK),
        "95335" to OfficialHotline("汉口银行", "Hankou Bank", CallerIdKind.BANK),
        "95332" to OfficialHotline("长沙银行", "Bank of Changsha", CallerIdKind.BANK),
        "95313" to OfficialHotline("广州银行", "Bank of Guangzhou", CallerIdKind.BANK),
        "95340" to OfficialHotline("东莞银行", "Bank of Dongguan", CallerIdKind.BANK),
        "95358" to OfficialHotline("厦门银行", "Bank of Xiamen", CallerIdKind.BANK),
        "95501" to OfficialHotline("平安银行", "Ping An Bank", CallerIdKind.BANK),
        "95382" to OfficialHotline("微众银行", "WeBank", CallerIdKind.BANK),
        "951888" to OfficialHotline("网商银行", "MYbank", CallerIdKind.BANK),
        "4008895558" to OfficialHotline("中信银行信用卡", "CITIC Credit Card", CallerIdKind.BANK),
        "4006695566" to OfficialHotline("中国银行信用卡", "BOC Credit Card", CallerIdKind.BANK),
        "4008205555" to OfficialHotline("招商银行信用卡", "CMB Credit Card", CallerIdKind.BANK),
        "4008009888" to OfficialHotline("交通银行信用卡", "BoCom Credit Card", CallerIdKind.BANK),
        "95500" to OfficialHotline("中国太平洋保险", "CPIC", CallerIdKind.BANK),
        "95518" to OfficialHotline("中国人民保险", "PICC", CallerIdKind.BANK),
        "95519" to OfficialHotline("中国人寿", "China Life", CallerIdKind.BANK),
        "95522" to OfficialHotline("泰康保险", "Taikang Insurance", CallerIdKind.BANK),
        "95567" to OfficialHotline("新华保险", "New China Life", CallerIdKind.BANK),
        "95589" to OfficialHotline("中国太平", "China Taiping", CallerIdKind.BANK),
        "95505" to OfficialHotline("天安财险", "Tianan Insurance", CallerIdKind.BANK),
        "95509" to OfficialHotline("阳光保险", "Sunshine Insurance", CallerIdKind.BANK),
        "95590" to OfficialHotline("中国大地保险", "China Continent Insurance", CallerIdKind.BANK),
        "95585" to OfficialHotline("中华联合保险", "China United Insurance", CallerIdKind.BANK),
        "95502" to OfficialHotline("永安保险", "Yongan Insurance", CallerIdKind.BANK),
        "95510" to OfficialHotline("阳光人寿", "Sunshine Life", CallerIdKind.BANK),
        "95562" to OfficialHotline("华泰证券", "Huatai Securities", CallerIdKind.BANK),
        "95548" to OfficialHotline("中信证券", "CITIC Securities", CallerIdKind.BANK),
        "95521" to OfficialHotline("国泰君安", "Guotai Junan", CallerIdKind.BANK),
        "95536" to OfficialHotline("中金财富", "CICC Wealth", CallerIdKind.BANK),
        "95575" to OfficialHotline("广发证券", "GF Securities", CallerIdKind.BANK),
        "95565" to OfficialHotline("招商证券", "CMS", CallerIdKind.BANK),
        "95532" to OfficialHotline("海通证券", "Haitong Securities", CallerIdKind.BANK),
        "95587" to OfficialHotline("中信建投", "CSC Financial", CallerIdKind.BANK),
        "95579" to OfficialHotline("长江证券", "Changjiang Securities", CallerIdKind.BANK),
        "95523" to OfficialHotline("申万宏源", "Shenwan Hongyuan", CallerIdKind.BANK),
        "95338" to OfficialHotline("顺丰速运", "SF Express", CallerIdKind.DELIVERY),
        "95554" to OfficialHotline("圆通速递", "YTO Express", CallerIdKind.DELIVERY),
        "95311" to OfficialHotline("中通快递", "ZTO Express", CallerIdKind.DELIVERY),
        "95543" to OfficialHotline("申通快递", "STO Express", CallerIdKind.DELIVERY),
        "95546" to OfficialHotline("韵达快递", "Yunda Express", CallerIdKind.DELIVERY),
        "11183" to OfficialHotline("中国邮政EMS", "China Post EMS", CallerIdKind.DELIVERY),
        "11185" to OfficialHotline("中国邮政", "China Post", CallerIdKind.DELIVERY),
        "950616" to OfficialHotline("京东客服", "JD Customer Service", CallerIdKind.DELIVERY),
        "950618" to OfficialHotline("京东物流", "JD Logistics", CallerIdKind.DELIVERY),
        "95318" to OfficialHotline("菜鸟驿站", "Cainiao", CallerIdKind.DELIVERY),
        "95353" to OfficialHotline("德邦快递", "Deppon Express", CallerIdKind.DELIVERY),
        "95320" to OfficialHotline("极兔速递", "J&T Express", CallerIdKind.DELIVERY),
        "95331" to OfficialHotline("百世快递", "Best Express", CallerIdKind.DELIVERY),
        "95380" to OfficialHotline("跨越速运", "Kuayue Express", CallerIdKind.DELIVERY),
        "95300" to OfficialHotline("宅急送", "ZJS Express", CallerIdKind.DELIVERY),
        "95128" to OfficialHotline("出租车电召热线", "Taxi Dispatch", CallerIdKind.OFFICIAL),
        "4008111111" to OfficialHotline("顺丰速运", "SF Express", CallerIdKind.DELIVERY),
        "4006065500" to OfficialHotline("京东客服", "JD Customer Service", CallerIdKind.DELIVERY),
        "4008895543" to OfficialHotline("申通快递", "STO Express", CallerIdKind.DELIVERY),
        "4008216789" to OfficialHotline("韵达快递", "Yunda Express", CallerIdKind.DELIVERY),
        "4008270270" to OfficialHotline("中通快递", "ZTO Express", CallerIdKind.DELIVERY),
        "4006033600" to OfficialHotline("京东物流", "JD Logistics", CallerIdKind.DELIVERY),
        "4008000888" to OfficialHotline("DHL 国际快递", "DHL Express", CallerIdKind.DELIVERY),
        "4008861888" to OfficialHotline("联邦快递 FedEx", "FedEx China", CallerIdKind.DELIVERY),
        "95188" to OfficialHotline("支付宝", "Alipay", CallerIdKind.OFFICIAL),
        "95017" to OfficialHotline("微信支付", "WeChat Pay", CallerIdKind.OFFICIAL),
        "9510211" to OfficialHotline("美团客服", "Meituan", CallerIdKind.OFFICIAL),
        "10107888" to OfficialHotline("美团酒店旅行", "Meituan Travel", CallerIdKind.OFFICIAL),
        "10109777" to OfficialHotline("美团外卖", "Meituan Delivery", CallerIdKind.DELIVERY),
        "10105757" to OfficialHotline("饿了么", "Ele.me", CallerIdKind.DELIVERY),
        "4000000999" to OfficialHotline("滴滴出行", "DiDi", CallerIdKind.OFFICIAL),
        "950800" to OfficialHotline("华为客服", "Huawei Support", CallerIdKind.OFFICIAL),
        "4008308300" to OfficialHotline("华为消费者服务", "Huawei Support", CallerIdKind.OFFICIAL),
        "4001005678" to OfficialHotline("小米客服", "Xiaomi Support", CallerIdKind.OFFICIAL),
        "4006668800" to OfficialHotline("Apple 支持", "Apple Support", CallerIdKind.OFFICIAL),
        "4006272273" to OfficialHotline("Apple 售后", "Apple Care", CallerIdKind.OFFICIAL),
        "95018" to OfficialHotline("荣耀客服", "HONOR Support", CallerIdKind.OFFICIAL),
        "4001666888" to OfficialHotline("OPPO 客服", "OPPO Support", CallerIdKind.OFFICIAL),
        "4006789688" to OfficialHotline("vivo 客服", "vivo Support", CallerIdKind.OFFICIAL),
        "4008105858" to OfficialHotline("三星客服", "Samsung Support", CallerIdKind.OFFICIAL),
        "4009908888" to OfficialHotline("联想客服", "Lenovo Support", CallerIdKind.OFFICIAL),
        "95105105" to OfficialHotline("淘宝天猫客服", "Taobao / Tmall", CallerIdKind.OFFICIAL),
        "4008000000" to OfficialHotline("腾讯客服", "Tencent Support", CallerIdKind.OFFICIAL),
        "95163" to OfficialHotline("网易客服", "NetEase Support", CallerIdKind.OFFICIAL),
        "4008822322" to OfficialHotline("拼多多客服", "Pinduoduo Support", CallerIdKind.OFFICIAL),
        "95715" to OfficialHotline("抖音客服", "Douyin Support", CallerIdKind.OFFICIAL),
        "4009922556" to OfficialHotline("抖音电商客服", "Douyin Shop", CallerIdKind.OFFICIAL),
        "95010" to OfficialHotline("携程旅行", "Trip.com / Ctrip", CallerIdKind.OFFICIAL),
        "10106666" to OfficialHotline("携程客服", "Ctrip Support", CallerIdKind.OFFICIAL),
        "95117" to OfficialHotline("去哪儿旅行", "Qunar", CallerIdKind.OFFICIAL),
        "95095" to OfficialHotline("飞猪旅行", "Fliggy", CallerIdKind.OFFICIAL),
        "4006700700" to OfficialHotline("百度客服", "Baidu Support", CallerIdKind.OFFICIAL),
        "95001111" to OfficialHotline("哔哩哔哩客服", "Bilibili", CallerIdKind.OFFICIAL),
        "4001181188" to OfficialHotline("快手客服", "Kuaishou", CallerIdKind.OFFICIAL),
        "4008816666" to OfficialHotline("小红书客服", "Xiaohongshu", CallerIdKind.OFFICIAL),
        "4008988888" to OfficialHotline("苏宁易购", "Suning", CallerIdKind.OFFICIAL),
        "4008123123" to OfficialHotline("海尔客服", "Haier Support", CallerIdKind.OFFICIAL),
        "4008899315" to OfficialHotline("美的客服", "Midea Support", CallerIdKind.OFFICIAL),
        "4008365315" to OfficialHotline("格力客服", "Gree Support", CallerIdKind.OFFICIAL),
        "4006111111" to OfficialHotline("海信客服", "Hisense Support", CallerIdKind.OFFICIAL),
        "4008123456" to OfficialHotline("TCL 客服", "TCL Support", CallerIdKind.OFFICIAL),
        "4008888888" to OfficialHotline("戴尔客服", "Dell Support", CallerIdKind.OFFICIAL),
        "4008203800" to OfficialHotline("微软中国", "Microsoft China", CallerIdKind.OFFICIAL),
        "4008109888" to OfficialHotline("索尼客服", "Sony Support", CallerIdKind.OFFICIAL),
        "4008881111" to OfficialHotline("大疆客服", "DJI Support", CallerIdKind.OFFICIAL),
        "4009003030" to OfficialHotline("蔚来汽车", "NIO Support", CallerIdKind.OFFICIAL),
        "4008677777" to OfficialHotline("小鹏汽车", "XPeng Support", CallerIdKind.OFFICIAL),
        "4006860900" to OfficialHotline("理想汽车", "Li Auto Support", CallerIdKind.OFFICIAL),
        "4008303666" to OfficialHotline("比亚迪客服", "BYD Support", CallerIdKind.OFFICIAL),
        "4009100707" to OfficialHotline("特斯拉客服", "Tesla China", CallerIdKind.OFFICIAL),
        "4006501111" to OfficialHotline("盒马鲜生", "Freshippo", CallerIdKind.OFFICIAL),
        "4000808808" to OfficialHotline("山姆会员商店", "Sam's Club", CallerIdKind.OFFICIAL),
        "12306" to OfficialHotline("中国铁路", "China Railway 12306", CallerIdKind.GOV),
        "95539" to OfficialHotline("中国南方航空", "China Southern", CallerIdKind.OFFICIAL),
        "95583" to OfficialHotline("中国国际航空", "Air China", CallerIdKind.OFFICIAL),
        "95530" to OfficialHotline("中国东方航空", "China Eastern", CallerIdKind.OFFICIAL),
        "95339" to OfficialHotline("海南航空", "Hainan Airlines", CallerIdKind.OFFICIAL),
        "95557" to OfficialHotline("厦门航空", "Xiamen Air", CallerIdKind.OFFICIAL),
        "95361" to OfficialHotline("深圳航空", "Shenzhen Airlines", CallerIdKind.OFFICIAL),
        "95378" to OfficialHotline("四川航空", "Sichuan Airlines", CallerIdKind.OFFICIAL),
        "95524" to OfficialHotline("春秋航空", "Spring Airlines", CallerIdKind.OFFICIAL),
        "95520" to OfficialHotline("吉祥航空", "Juneyao Air", CallerIdKind.OFFICIAL),
        "95369" to OfficialHotline("山东航空", "Shandong Airlines", CallerIdKind.OFFICIAL),
        "95308" to OfficialHotline("首都航空", "Capital Airlines", CallerIdKind.OFFICIAL),
        "95375" to OfficialHotline("天津航空", "Tianjin Airlines", CallerIdKind.OFFICIAL),
        "950718" to OfficialHotline("华夏航空", "China Express Air", CallerIdKind.OFFICIAL),
        "950712" to OfficialHotline("祥鹏航空", "Lucky Air", CallerIdKind.OFFICIAL),
        "95118" to OfficialHotline("高德地图", "Amap / AutoNavi", CallerIdKind.OFFICIAL),
        "95066" to OfficialHotline("哈啰出行", "Hellobike", CallerIdKind.OFFICIAL),
        "95105888" to OfficialHotline("T3 出行", "T3 Mobility", CallerIdKind.OFFICIAL),
        "4008886608" to OfficialHotline("曹操出行", "CaoCao Mobility", CallerIdKind.OFFICIAL),
        "12122" to OfficialHotline("高速公路救援", "Highway Rescue", CallerIdKind.GOV),
        "95007" to OfficialHotline("中国燃气", "China Gas", CallerIdKind.OFFICIAL),
        "12345" to OfficialHotline("政务服务便民热线", "Gov Service Hotline", CallerIdKind.GOV),
        "12315" to OfficialHotline("消费者投诉举报", "Consumer Protection", CallerIdKind.GOV),
        "12366" to OfficialHotline("纳税缴费服务热线", "Tax Service", CallerIdKind.GOV),
        "12321" to OfficialHotline("不良信息举报中心", "Spam Report Center", CallerIdKind.GOV),
        "12300" to OfficialHotline("工信部电信申诉", "MIIT Telecom Appeal", CallerIdKind.GOV),
        "12333" to OfficialHotline("人力资源社保热线", "Social Security", CallerIdKind.GOV),
        "12328" to OfficialHotline("交通运输服务监督", "Transport Service", CallerIdKind.GOV),
        "12309" to OfficialHotline("检察服务热线", "Procuratorate", CallerIdKind.GOV),
        "12368" to OfficialHotline("人民法院诉讼服务", "Court Service", CallerIdKind.GOV),
        "96110" to OfficialHotline("国家反诈中心专线", "Anti-Fraud Center", CallerIdKind.GOV),
        "12320" to OfficialHotline("卫生健康热线", "Public Health", CallerIdKind.GOV),
        "12319" to OfficialHotline("城市管理服务热线", "Urban Management", CallerIdKind.GOV),
        "12329" to OfficialHotline("住房公积金热线", "Housing Fund", CallerIdKind.GOV),
        "12338" to OfficialHotline("妇女维权公益热线", "Women's Hotline", CallerIdKind.GOV),
        "12355" to OfficialHotline("青少年服务台", "Youth Hotline", CallerIdKind.GOV),
        "12369" to OfficialHotline("生态环境投诉热线", "Environment Report", CallerIdKind.GOV),
        "12380" to OfficialHotline("组织部举报热线", "Organization Dept", CallerIdKind.GOV),
        "12388" to OfficialHotline("纪检监察举报热线", "Discipline Inspection", CallerIdKind.GOV),
        "12389" to OfficialHotline("公安机关举报投诉", "Police Supervision", CallerIdKind.GOV),
        "12395" to OfficialHotline("水上遇险求救电话", "Maritime Rescue", CallerIdKind.GOV),
        "12339" to OfficialHotline("国家安全举报热线", "National Security", CallerIdKind.GOV),
        "12308" to OfficialHotline("外交部领事保护", "Consular Protection", CallerIdKind.GOV),
        "12360" to OfficialHotline("海关服务热线", "Customs Service", CallerIdKind.GOV),
        "12367" to OfficialHotline("国家移民管理服务", "Immigration Service", CallerIdKind.GOV),
        "12305" to OfficialHotline("邮政业申诉热线", "Postal Appeal", CallerIdKind.GOV),
        "12310" to OfficialHotline("机构编制举报", "Public Org Report", CallerIdKind.GOV),
        "12312" to OfficialHotline("商务举报投诉", "Commerce Report", CallerIdKind.GOV),
        "12316" to OfficialHotline("农业农村服务热线", "Agriculture Service", CallerIdKind.GOV),
        "12318" to OfficialHotline("文化市场举报", "Culture Market", CallerIdKind.GOV),
        "12322" to OfficialHotline("防震减灾公益热线", "Earthquake Service", CallerIdKind.GOV),
        "12331" to OfficialHotline("食品药品投诉举报", "Food & Drug Report", CallerIdKind.GOV),
        "12335" to OfficialHotline("海外商务服务热线", "Overseas Commerce", CallerIdKind.GOV),
        "12348" to OfficialHotline("公共法律服务热线", "Legal Aid", CallerIdKind.GOV),
        "12350" to OfficialHotline("安全生产举报", "Work Safety", CallerIdKind.GOV),
        "12351" to OfficialHotline("工会职工维权热线", "Trade Union", CallerIdKind.GOV),
        "12358" to OfficialHotline("价格监督举报", "Price Supervision", CallerIdKind.GOV),
        "12361" to OfficialHotline("儿童权益保护热线", "Child Protection", CallerIdKind.GOV),
        "12377" to OfficialHotline("网络违法信息举报", "Cyber Report", CallerIdKind.GOV),
        "12378" to OfficialHotline("金融消费者投诉", "Financial Supervision", CallerIdKind.GOV),
        "12381" to OfficialHotline("工信部公共服务", "MIIT Public Service", CallerIdKind.GOV),
        "12386" to OfficialHotline("证监会服务热线", "CSRC Service", CallerIdKind.GOV),
        "12398" to OfficialHotline("能源监管投诉举报", "Energy Supervision", CallerIdKind.GOV),
        "95598" to OfficialHotline("国家电网/南方电网", "Power Grid", CallerIdKind.GOV),
        "95105988" to OfficialHotline("中国石化客服", "Sinopec", CallerIdKind.OFFICIAL),
        "956100" to OfficialHotline("中国石油客服", "PetroChina", CallerIdKind.OFFICIAL),
    )

    private val CN_AREA_CODES: Map<String, String> = mapOf(
        "010" to "北京",
        "020" to "广东 广州",
        "021" to "上海",
        "022" to "天津",
        "023" to "重庆",
        "024" to "辽宁 沈阳",
        "025" to "江苏 南京",
        "027" to "湖北 武汉",
        "028" to "四川 成都",
        "029" to "陕西 西安",
        "0310" to "河北 邯郸",
        "0311" to "河北 石家庄",
        "0312" to "河北 保定",
        "0313" to "河北 张家口",
        "0314" to "河北 承德",
        "0315" to "河北 唐山",
        "0316" to "河北 廊坊",
        "0317" to "河北 沧州",
        "0318" to "河北 衡水",
        "0319" to "河北 邢台",
        "0335" to "河北 秦皇岛",
        "0349" to "山西 朔州",
        "0350" to "山西 忻州",
        "0351" to "山西 太原",
        "0352" to "山西 大同",
        "0353" to "山西 阳泉",
        "0354" to "山西 晋中",
        "0355" to "山西 长治",
        "0356" to "山西 晋城",
        "0357" to "山西 临汾",
        "0358" to "山西 吕梁",
        "0359" to "山西 运城",
        "0370" to "河南 商丘",
        "0371" to "河南 郑州",
        "0372" to "河南 安阳",
        "0373" to "河南 新乡",
        "0374" to "河南 许昌",
        "0375" to "河南 平顶山",
        "0376" to "河南 信阳",
        "0377" to "河南 南阳",
        "0378" to "河南 开封",
        "0379" to "河南 洛阳",
        "0391" to "河南 焦作",
        "0392" to "河南 鹤壁",
        "0393" to "河南 濮阳",
        "0394" to "河南 周口",
        "0395" to "河南 漯河",
        "0396" to "河南 驻马店",
        "0398" to "河南 三门峡",
        "0410" to "辽宁 铁岭",
        "0411" to "辽宁 大连",
        "0412" to "辽宁 鞍山",
        "0413" to "辽宁 抚顺",
        "0414" to "辽宁 本溪",
        "0415" to "辽宁 丹东",
        "0416" to "辽宁 锦州",
        "0417" to "辽宁 营口",
        "0418" to "辽宁 阜新",
        "0419" to "辽宁 辽阳",
        "0421" to "辽宁 朝阳",
        "0427" to "辽宁 盘锦",
        "0429" to "辽宁 葫芦岛",
        "0431" to "吉林 长春",
        "0432" to "吉林 吉林",
        "0433" to "吉林 延边",
        "0434" to "吉林 四平",
        "0435" to "吉林 通化",
        "0436" to "吉林 白城",
        "0437" to "吉林 辽源",
        "0438" to "吉林 松原",
        "0439" to "吉林 白山",
        "0451" to "黑龙江 哈尔滨",
        "0452" to "黑龙江 齐齐哈尔",
        "0453" to "黑龙江 牡丹江",
        "0454" to "黑龙江 佳木斯",
        "0455" to "黑龙江 绥化",
        "0456" to "黑龙江 黑河",
        "0457" to "黑龙江 大兴安岭",
        "0458" to "黑龙江 伊春",
        "0459" to "黑龙江 大庆",
        "0464" to "黑龙江 七台河",
        "0467" to "黑龙江 鸡西",
        "0468" to "黑龙江 鹤岗",
        "0469" to "黑龙江 双鸭山",
        "0470" to "内蒙古 呼伦贝尔",
        "0471" to "内蒙古 呼和浩特",
        "0472" to "内蒙古 包头",
        "0473" to "内蒙古 乌海",
        "0474" to "内蒙古 乌兰察布",
        "0475" to "内蒙古 通辽",
        "0476" to "内蒙古 赤峰",
        "0477" to "内蒙古 鄂尔多斯",
        "0478" to "内蒙古 巴彦淖尔",
        "0479" to "内蒙古 锡林郭勒",
        "0482" to "内蒙古 兴安",
        "0483" to "内蒙古 阿拉善",
        "0510" to "江苏 无锡",
        "0511" to "江苏 镇江",
        "0512" to "江苏 苏州",
        "0513" to "江苏 南通",
        "0514" to "江苏 扬州",
        "0515" to "江苏 盐城",
        "0516" to "江苏 徐州",
        "0517" to "江苏 淮安",
        "0518" to "江苏 连云港",
        "0519" to "江苏 常州",
        "0523" to "江苏 泰州",
        "0527" to "江苏 宿迁",
        "0530" to "山东 菏泽",
        "0531" to "山东 济南",
        "0532" to "山东 青岛",
        "0533" to "山东 淄博",
        "0534" to "山东 德州",
        "0535" to "山东 烟台",
        "0536" to "山东 潍坊",
        "0537" to "山东 济宁",
        "0538" to "山东 泰安",
        "0539" to "山东 临沂",
        "0543" to "山东 滨州",
        "0546" to "山东 东营",
        "0550" to "安徽 滁州",
        "0551" to "安徽 合肥",
        "0552" to "安徽 蚌埠",
        "0553" to "安徽 芜湖",
        "0554" to "安徽 淮南",
        "0555" to "安徽 马鞍山",
        "0556" to "安徽 安庆",
        "0557" to "安徽 宿州",
        "0558" to "安徽 阜阳",
        "0559" to "安徽 黄山",
        "0561" to "安徽 淮北",
        "0562" to "安徽 铜陵",
        "0563" to "安徽 宣城",
        "0564" to "安徽 六安",
        "0565" to "安徽 合肥",
        "0566" to "安徽 池州",
        "0570" to "浙江 衢州",
        "0571" to "浙江 杭州",
        "0572" to "浙江 湖州",
        "0573" to "浙江 嘉兴",
        "0574" to "浙江 宁波",
        "0575" to "浙江 绍兴",
        "0576" to "浙江 台州",
        "0577" to "浙江 温州",
        "0578" to "浙江 丽水",
        "0579" to "浙江 金华",
        "0580" to "浙江 舟山",
        "0591" to "福建 福州",
        "0592" to "福建 厦门",
        "0593" to "福建 宁德",
        "0594" to "福建 莆田",
        "0595" to "福建 泉州",
        "0596" to "福建 漳州",
        "0597" to "福建 龙岩",
        "0598" to "福建 三明",
        "0599" to "福建 南平",
        "0631" to "山东 威海",
        "0632" to "山东 枣庄",
        "0633" to "山东 日照",
        "0634" to "山东 济南",
        "0635" to "山东 聊城",
        "0660" to "广东 汕尾",
        "0662" to "广东 阳江",
        "0663" to "广东 揭阳",
        "0668" to "广东 茂名",
        "0691" to "云南 西双版纳",
        "0692" to "云南 德宏",
        "0701" to "江西 鹰潭",
        "0710" to "湖北 襄阳",
        "0711" to "湖北 鄂州",
        "0712" to "湖北 孝感",
        "0713" to "湖北 黄冈",
        "0714" to "湖北 黄石",
        "0715" to "湖北 咸宁",
        "0716" to "湖北 荆州",
        "0717" to "湖北 宜昌",
        "0718" to "湖北 恩施",
        "0719" to "湖北 十堰",
        "0722" to "湖北 随州",
        "0724" to "湖北 荆门",
        "0728" to "湖北 仙桃",
        "0730" to "湖南 岳阳",
        "0731" to "湖南 长沙",
        "0732" to "湖南 湘潭",
        "0733" to "湖南 株洲",
        "0734" to "湖南 衡阳",
        "0735" to "湖南 郴州",
        "0736" to "湖南 常德",
        "0737" to "湖南 益阳",
        "0738" to "湖南 娄底",
        "0739" to "湖南 邵阳",
        "0743" to "湖南 湘西",
        "0744" to "湖南 张家界",
        "0745" to "湖南 怀化",
        "0746" to "湖南 永州",
        "0750" to "广东 江门",
        "0751" to "广东 韶关",
        "0752" to "广东 惠州",
        "0753" to "广东 梅州",
        "0754" to "广东 汕头",
        "0755" to "广东 深圳",
        "0756" to "广东 珠海",
        "0757" to "广东 佛山",
        "0758" to "广东 肇庆",
        "0759" to "广东 湛江",
        "0760" to "广东 中山",
        "0762" to "广东 河源",
        "0763" to "广东 清远",
        "0766" to "广东 云浮",
        "0768" to "广东 潮州",
        "0769" to "广东 东莞",
        "0770" to "广西 防城港",
        "0771" to "广西 南宁",
        "0772" to "广西 柳州",
        "0773" to "广西 桂林",
        "0774" to "广西 梧州",
        "0775" to "广西 玉林",
        "0776" to "广西 百色",
        "0777" to "广西 钦州",
        "0778" to "广西 河池",
        "0779" to "广西 北海",
        "0790" to "江西 新余",
        "0791" to "江西 南昌",
        "0792" to "江西 九江",
        "0793" to "江西 上饶",
        "0794" to "江西 抚州",
        "0795" to "江西 宜春",
        "0796" to "江西 吉安",
        "0797" to "江西 赣州",
        "0798" to "江西 景德镇",
        "0799" to "江西 萍乡",
        "0812" to "四川 攀枝花",
        "0813" to "四川 自贡",
        "0816" to "四川 绵阳",
        "0817" to "四川 南充",
        "0818" to "四川 达州",
        "0825" to "四川 遂宁",
        "0826" to "四川 广安",
        "0827" to "四川 巴中",
        "0830" to "四川 泸州",
        "0831" to "四川 宜宾",
        "0832" to "四川 内江",
        "0833" to "四川 乐山",
        "0834" to "四川 凉山",
        "0835" to "四川 雅安",
        "0836" to "四川 甘孜",
        "0837" to "四川 阿坝",
        "0838" to "四川 德阳",
        "0839" to "四川 广元",
        "0851" to "贵州 贵阳",
        "0852" to "贵州 遵义",
        "0853" to "贵州 安顺",
        "0854" to "贵州 黔南",
        "0855" to "贵州 黔东南",
        "0856" to "贵州 铜仁",
        "0857" to "贵州 毕节",
        "0858" to "贵州 六盘水",
        "0859" to "贵州 黔西南",
        "0870" to "云南 昭通",
        "0871" to "云南 昆明",
        "0872" to "云南 大理",
        "0873" to "云南 红河",
        "0874" to "云南 曲靖",
        "0875" to "云南 保山",
        "0876" to "云南 文山",
        "0877" to "云南 玉溪",
        "0878" to "云南 楚雄",
        "0879" to "云南 普洱",
        "0883" to "云南 临沧",
        "0886" to "云南 怒江",
        "0887" to "云南 迪庆",
        "0888" to "云南 丽江",
        "0891" to "西藏 拉萨",
        "0892" to "西藏 日喀则",
        "0893" to "西藏 山南",
        "0894" to "西藏 林芝",
        "0895" to "西藏 昌都",
        "0896" to "西藏 那曲",
        "0897" to "西藏 阿里",
        "0898" to "海南 海口",
        "0901" to "新疆 塔城",
        "0902" to "新疆 哈密",
        "0903" to "新疆 和田",
        "0906" to "新疆 阿勒泰",
        "0908" to "新疆 克州",
        "0909" to "新疆 博尔塔拉",
        "0911" to "陕西 延安",
        "0912" to "陕西 榆林",
        "0913" to "陕西 渭南",
        "0914" to "陕西 商洛",
        "0915" to "陕西 安康",
        "0916" to "陕西 汉中",
        "0917" to "陕西 宝鸡",
        "0919" to "陕西 铜川",
        "0930" to "甘肃 临夏",
        "0931" to "甘肃 兰州",
        "0932" to "甘肃 定西",
        "0933" to "甘肃 平凉",
        "0934" to "甘肃 庆阳",
        "0935" to "甘肃 武威",
        "0936" to "甘肃 张掖",
        "0937" to "甘肃 酒泉",
        "0938" to "甘肃 天水",
        "0939" to "甘肃 陇南",
        "0941" to "甘肃 甘南",
        "0943" to "甘肃 白银",
        "0951" to "宁夏 银川",
        "0952" to "宁夏 石嘴山",
        "0953" to "宁夏 吴忠",
        "0954" to "宁夏 固原",
        "0955" to "宁夏 中卫",
        "0970" to "青海 海北",
        "0971" to "青海 西宁",
        "0972" to "青海 海东",
        "0973" to "青海 黄南",
        "0974" to "青海 海南州",
        "0975" to "青海 果洛",
        "0976" to "青海 玉树",
        "0977" to "青海 海西",
        "0979" to "青海 格尔木",
        "0990" to "新疆 克拉玛依",
        "0991" to "新疆 乌鲁木齐",
        "0992" to "新疆 奎屯",
        "0993" to "新疆 石河子",
        "0994" to "新疆 昌吉",
        "0995" to "新疆 吐鲁番",
        "0996" to "新疆 巴音郭楞",
        "0997" to "新疆 阿克苏",
        "0998" to "新疆 喀什",
        "0999" to "新疆 伊犁",
    )

    private val CN_EN_PLACES: Map<String, String> = mapOf(
        "上海" to "Shanghai",
        "东莞" to "Dongguan",
        "乌鲁木齐" to "Urumqi",
        "云南" to "Yunnan",
        "佛山" to "Foshan",
        "兰州" to "Lanzhou",
        "内蒙古" to "Inner Mongolia",
        "北京" to "Beijing",
        "南京" to "Nanjing",
        "南宁" to "Nanning",
        "南昌" to "Nanchang",
        "厦门" to "Xiamen",
        "合肥" to "Hefei",
        "吉林" to "Jilin",
        "哈尔滨" to "Harbin",
        "四川" to "Sichuan",
        "大连" to "Dalian",
        "天津" to "Tianjin",
        "太原" to "Taiyuan",
        "宁夏" to "Ningxia",
        "宁波" to "Ningbo",
        "安徽" to "Anhui",
        "山东" to "Shandong",
        "山西" to "Shanxi",
        "常州" to "Changzhou",
        "广东" to "Guangdong",
        "广州" to "Guangzhou",
        "广西" to "Guangxi",
        "成都" to "Chengdu",
        "拉萨" to "Lhasa",
        "新疆" to "Xinjiang",
        "无锡" to "Wuxi",
        "昆明" to "Kunming",
        "杭州" to "Hangzhou",
        "武汉" to "Wuhan",
        "江苏" to "Jiangsu",
        "江西" to "Jiangxi",
        "沈阳" to "Shenyang",
        "河北" to "Hebei",
        "河南" to "Henan",
        "泉州" to "Quanzhou",
        "济南" to "Jinan",
        "浙江" to "Zhejiang",
        "海南" to "Hainan",
        "海口" to "Haikou",
        "深圳" to "Shenzhen",
        "温州" to "Wenzhou",
        "湖北" to "Hubei",
        "湖南" to "Hunan",
        "珠海" to "Zhuhai",
        "甘肃" to "Gansu",
        "石家庄" to "Shijiazhuang",
        "福州" to "Fuzhou",
        "福建" to "Fujian",
        "苏州" to "Suzhou",
        "襄阳" to "Xiangyang",
        "西宁" to "Xining",
        "西安" to "Xi'an",
        "西藏" to "Tibet",
        "贵州" to "Guizhou",
        "贵阳" to "Guiyang",
        "辽宁" to "Liaoning",
        "郑州" to "Zhengzhou",
        "重庆" to "Chongqing",
        "银川" to "Yinchuan",
        "长春" to "Changchun",
        "长沙" to "Changsha",
        "陕西" to "Shaanxi",
        "青岛" to "Qingdao",
        "青海" to "Qinghai",
        "黑龙江" to "Heilongjiang",
    )

    // Ordered longest calling code first for unambiguous prefix matching
    private val INTL_CODE_TO_ISO: List<Pair<String, String>> = listOf(
        "351" to "PT",
        "353" to "IE",
        "358" to "FI",
        "380" to "UA",
        "420" to "CZ",
        "852" to "HK",
        "853" to "MO",
        "855" to "KH",
        "856" to "LA",
        "880" to "BD",
        "886" to "TW",
        "966" to "SA",
        "971" to "AE",
        "972" to "IL",
        "20" to "EG",
        "27" to "ZA",
        "30" to "GR",
        "31" to "NL",
        "32" to "BE",
        "33" to "FR",
        "34" to "ES",
        "36" to "HU",
        "39" to "IT",
        "40" to "RO",
        "41" to "CH",
        "43" to "AT",
        "44" to "GB",
        "45" to "DK",
        "46" to "SE",
        "47" to "NO",
        "48" to "PL",
        "49" to "DE",
        "51" to "PE",
        "52" to "MX",
        "54" to "AR",
        "55" to "BR",
        "56" to "CL",
        "57" to "CO",
        "60" to "MY",
        "61" to "AU",
        "62" to "ID",
        "63" to "PH",
        "64" to "NZ",
        "65" to "SG",
        "66" to "TH",
        "81" to "JP",
        "82" to "KR",
        "84" to "VN",
        "86" to "CN",
        "90" to "TR",
        "91" to "IN",
        "92" to "PK",
        "94" to "LK",
        "95" to "MM",
        "1" to "US",
        "7" to "RU",
    )

    private val ISO_TO_INTL_CODE: Map<String, String> = mapOf(
        "AE" to "971",
        "AR" to "54",
        "AT" to "43",
        "AU" to "61",
        "BD" to "880",
        "BE" to "32",
        "BR" to "55",
        "CA" to "1",
        "CH" to "41",
        "CL" to "56",
        "CN" to "86",
        "CO" to "57",
        "CZ" to "420",
        "DE" to "49",
        "DK" to "45",
        "EG" to "20",
        "ES" to "34",
        "FI" to "358",
        "FR" to "33",
        "GB" to "44",
        "GR" to "30",
        "HK" to "852",
        "HU" to "36",
        "ID" to "62",
        "IE" to "353",
        "IL" to "972",
        "IN" to "91",
        "IT" to "39",
        "JP" to "81",
        "KH" to "855",
        "KR" to "82",
        "KZ" to "7",
        "LA" to "856",
        "LK" to "94",
        "MM" to "95",
        "MO" to "853",
        "MX" to "52",
        "MY" to "60",
        "NL" to "31",
        "NO" to "47",
        "NZ" to "64",
        "PE" to "51",
        "PH" to "63",
        "PK" to "92",
        "PL" to "48",
        "PR" to "1",
        "PT" to "351",
        "RO" to "40",
        "RU" to "7",
        "SA" to "966",
        "SE" to "46",
        "SG" to "65",
        "TH" to "66",
        "TR" to "90",
        "TW" to "886",
        "UA" to "380",
        "US" to "1",
        "VN" to "84",
        "ZA" to "27",
    )

    private val OUTDATED_CITY_RENAMES: List<Pair<String, String>> = listOf(
        "襄樊市" to "襄阳",
        "襄樊" to "襄阳",
        "崇文区" to "北京",
        "宣武区" to "北京",
        "思茅市" to "普洱",
        "思茅" to "普洱",
        "莱芜市" to "济南",
        "莱芜" to "济南",
        "大庸市" to "张家界",
        "大庸" to "张家界",
        "巢湖市" to "合肥",
        "沙市" to "荆州",
        "徽州" to "黄山",
        "达县" to "达州",
        "浑江" to "白山",
        "南坪" to "阿坝",
    )

    private val CN_MUNICIPALITIES = setOf("北京", "上海", "天津", "重庆")

    private val CN_PROVINCE_NAMES = listOf(
        "黑龙江", "内蒙古",
        "北京", "上海", "天津", "重庆",
        "河北", "山西", "辽宁", "吉林", "江苏", "浙江", "安徽", "福建", "江西", "山东",
        "河南", "湖北", "湖南", "广东", "海南", "四川", "贵州", "云南", "陕西", "甘肃",
        "青海", "广西", "西藏", "宁夏", "新疆",
    )

    private val inFlightHlrPrefixes = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    private val inFlightCallerIds = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

    fun detectHomeCountryIso(context: Context): String {
        val tm = context.getSystemService(TelephonyManager::class.java)
        val simIso = runCatching { tm?.simCountryIso?.trim()?.uppercase(Locale.US) }.getOrNull()
        if (!simIso.isNullOrBlank() && simIso.length == 2) return simIso
        val netIso = runCatching { tm?.networkCountryIso?.trim()?.uppercase(Locale.US) }.getOrNull()
        if (!netIso.isNullOrBlank() && netIso.length == 2) return netIso
        val locIso = Locale.getDefault().country.trim().uppercase(Locale.US)
        return if (locIso.length == 2) locIso else "US"
    }

    fun isHomeRegionChina(context: Context): Boolean = detectHomeCountryIso(context) == "CN"

    fun homeCallingCode(context: Context): String {
        val iso = detectHomeCountryIso(context)
        return ISO_TO_INTL_CODE[iso] ?: "1"
    }

    fun extractInternationalCallingCode(rawNumber: String): String? {
        val trimmed = rawNumber.trim()
        val afterPrefix = when {
            trimmed.startsWith("+") -> trimmed.substring(1).filter { it.isDigit() }
            trimmed.startsWith("00") -> {
                val d = trimmed.filter { it.isDigit() }
                if (d == "000" || d.length < 6) return null
                d.substring(2)
            }
            else -> return null
        }
        if (afterPrefix.isEmpty()) return null
        return INTL_CODE_TO_ISO.firstOrNull { (code, _) -> afterPrefix.startsWith(code) }?.first
    }

    fun isOverseasNumber(context: Context, rawNumber: String): Boolean {
        val callingCode = extractInternationalCallingCode(rawNumber) ?: return false
        val homeCode = homeCallingCode(context)
        return callingCode != homeCode
    }

    fun isChinaNumber(context: Context, rawNumber: String): Boolean {
        val callingCode = extractInternationalCallingCode(rawNumber)
        if (callingCode != null) return callingCode == "86"
        return isHomeRegionChina(context)
    }

    fun normalizeDomesticChinaDigits(rawNumber: String): String {
        val trimmed = rawNumber.trim()
        val digits = trimmed.filter { it.isDigit() }
        if (digits.isEmpty()) return ""
        val stripped = when {
            trimmed.startsWith("+86") && digits.length > 2 -> digits.substring(2)
            digits.startsWith("0086") && digits.length > 4 -> digits.substring(4)
            else -> digits
        }
        return if ((trimmed.startsWith("+86") || digits.startsWith("0086")) &&
            stripped.length in 9..11 &&
            !stripped.startsWith("0") &&
            !stripped.startsWith("1") &&
            !stripped.startsWith("400") &&
            !stripped.startsWith("800") &&
            !stripped.startsWith("95") &&
            !stripped.startsWith("96")
        ) {
            "0$stripped"
        } else {
            stripped
        }
    }

    fun isEmergencyFallback(rawNumber: String): Boolean {
        val cleaned = rawNumber.filter { it.isDigit() }
        return cleaned in EMERGENCY_FALLBACK_SET
    }

    fun resolveChinaMobileCarrier(context: Context, domestic11: String): String? {
        if (domestic11.length != 11 || !domestic11.startsWith("1")) return null
        val p4 = domestic11.substring(0, 4)
        val p3 = domestic11.substring(0, 3)
        val resId = when {
            p4 == "1349" || p4 == "1740" -> R.string.carrier_satellite
            p3 in setOf("162", "165", "167", "170", "171") -> R.string.carrier_virtual_mvno
            p3 == "192" -> R.string.carrier_china_broadnet
            p4 == "1440" || p3 in setOf(
                "134", "135", "136", "137", "138", "139",
                "147", "148",
                "150", "151", "152", "157", "158", "159",
                "172", "178",
                "182", "183", "184", "187", "188",
                "195", "197", "198",
            ) -> R.string.carrier_china_mobile
            p3 in setOf(
                "130", "131", "132",
                "145", "146",
                "155", "156",
                "166",
                "175", "176",
                "185", "186",
                "196",
            ) -> R.string.carrier_china_unicom
            p3 in setOf(
                "133",
                "149",
                "153",
                "173", "177",
                "180", "181", "189",
                "190", "191", "193", "199",
            ) -> R.string.carrier_china_telecom
            else -> return null
        }
        return context.getString(resId)
    }

    private fun normalizeChinaRegionText(raw: String?): String? {
        var s = raw?.trim().orEmpty()
        if (s.isEmpty()) return null
        for ((oldName, newName) in OUTDATED_CITY_RENAMES) {
            if (s.contains(oldName)) {
                s = s.replace(oldName, newName)
            }
        }
        val lower = s.lowercase(Locale.US)
        if (s == "中国" || s == "中国大陆" || lower == "china" || lower == "cn") {
            return null
        }
        // Remove carrier suffixes if CallLog geo already mixed them in
        val stripWords = listOf(
            "中国移动", "中国联通", "中国电信", "中国广电", "虚拟运营商",
            "移动", "联通", "电信", "广电",
            "维吾尔自治区", "回族自治区", "壮族自治区", "自治区", "特别行政区",
            "中国", "省", "市", "地区",
        )
        for (w in stripWords) {
            s = s.replace(w, " ")
        }
        s = s.replace("·", " ").replace("-", " ").replace(",", " ").trim()
        val rawTokens = s.split(Regex("\\s+")).filter { it.isNotBlank() }
        if (rawTokens.isEmpty()) return null

        // Split glued ProvinceCity token such as "湖北襄阳" -> ["湖北", "襄阳"]
        val tokens = ArrayList<String>(2)
        for (tok in rawTokens) {
            val matchedProv = CN_PROVINCE_NAMES.firstOrNull { prov ->
                tok.startsWith(prov) && tok.length > prov.length
            }
            if (matchedProv != null) {
                tokens.add(matchedProv)
                val rest = tok.substring(matchedProv.length).trim()
                if (rest.isNotEmpty()) tokens.add(rest)
            } else {
                tokens.add(tok)
            }
        }
        val deduped = ArrayList<String>(2)
        for (t in tokens) {
            if (deduped.isEmpty() || deduped.last() != t) {
                deduped.add(t)
            }
        }
        if (deduped.isEmpty()) return null
        if (deduped.first() in CN_MUNICIPALITIES) {
            return deduped.first()
        }
        return deduped.take(2).joinToString(" ")
    }

    private fun localizeChinaPlaceIfNeeded(zhPlace: String): String {
        val parts = zhPlace.split(" ").filter { it.isNotBlank() }
        if (Locale.getDefault().language == "zh") {
            return parts.joinToString("")
        }
        val translated = parts.mapNotNull { CN_EN_PLACES[it] }
        return when {
            translated.size == 2 -> "${translated[1]}, ${translated[0]}"
            translated.size == 1 -> translated[0]
            else -> Locale("", "CN").getDisplayCountry(Locale.getDefault())
        }
    }

    private fun formatChinaAttribution(placeDisplay: String?, carrierOrType: String?): String? {
        val p = placeDisplay?.trim().orEmpty()
        val c = carrierOrType?.trim().orEmpty()
        if (p.isEmpty() && c.isEmpty()) return null
        if (p.isEmpty()) return c
        if (c.isEmpty()) return p
        return if (Locale.getDefault().language == "zh") {
            "$p $c"
        } else {
            "$p, $c"
        }
    }

    private fun resolveOfflineGeocoder(rawNumber: String, defaultRegion: String): String? = runCatching {
        val utilCls = Class.forName("com.android.i18n.phonenumbers.PhoneNumberUtil")
        val util = utilCls.getMethod("getInstance").invoke(null)
        val parseMethod = utilCls.getMethod("parse", CharSequence::class.java, String::class.java)
        val parsed = parseMethod.invoke(util, rawNumber, defaultRegion) ?: return@runCatching null
        val geoCls = Class.forName("com.android.i18n.phonenumbers.geocoding.PhoneNumberOfflineGeocoder")
        val geo = geoCls.getMethod("getInstance").invoke(null)
        val descMethod = geoCls.getMethod(
            "getDescriptionForNumber",
            Class.forName("com.android.i18n.phonenumbers.Phonenumber\$PhoneNumber"),
            Locale::class.java,
        )
        (descMethod.invoke(geo, parsed, Locale.getDefault()) as? String)?.trim()?.takeIf { it.isNotEmpty() }
    }.getOrNull()

    fun resolveAttribution(context: Context, rawNumber: String, rawGeo: String? = null): String? {
        val trimmed = rawNumber.trim()
        if (trimmed.isEmpty()) return rawGeo?.takeIf { it.isNotBlank() }

        if (isChinaNumber(context, trimmed)) {
            val domestic = normalizeDomesticChinaDigits(trimmed)
            if (domestic.length < 3) return null

            // Layer 1 + 3 + 4: 11-digit China mobile numbers
            if (domestic.length == 11 && domestic.startsWith("1")) {
                val carrier = resolveChinaMobileCarrier(context, domestic)
                val prefix7 = domestic.substring(0, 7)
                val cached = DialerPreferences.getCachedHlrGeo(context, prefix7)
                val hlrRegion = cached?.let { entry ->
                    val combined = listOf(entry.province, entry.city)
                        .filter { it.isNotBlank() }
                        .joinToString(" ")
                    normalizeChinaRegionText(combined)
                }
                val rawNormalized = if (hlrRegion == null) {
                    val candidateGeo = rawGeo?.takeIf { it.isNotBlank() }
                        ?: resolveOfflineGeocoder(trimmed, "CN")
                    normalizeChinaRegionText(candidateGeo)
                } else {
                    null
                }
                val regionDisplay = when {
                    hlrRegion != null -> localizeChinaPlaceIfNeeded(hlrRegion)
                    rawNormalized != null -> {
                        val isLatinGeo = rawGeo != null &&
                            rawGeo.isNotBlank() &&
                            Locale.getDefault().language != "zh" &&
                            rawGeo.all { it.code < 128 } &&
                            !rawGeo.equals("China", ignoreCase = true)
                        if (isLatinGeo) rawGeo.trim() else localizeChinaPlaceIfNeeded(rawNormalized)
                    }
                    else -> null
                }
                val spFromCache = cached?.sp?.takeIf { it.isNotBlank() }?.let { sp ->
                    when {
                        sp.contains("移动") -> context.getString(R.string.carrier_china_mobile)
                        sp.contains("联通") -> context.getString(R.string.carrier_china_unicom)
                        sp.contains("电信") -> context.getString(R.string.carrier_china_telecom)
                        sp.contains("广电") -> context.getString(R.string.carrier_china_broadnet)
                        else -> null
                    }
                }
                val finalCarrier = carrier ?: spFromCache
                return formatChinaAttribution(regionDisplay, finalCarrier)
            }

            // Layer 2: China Landline Area Codes (250+ cities)
            if (domestic.startsWith("0") && domestic.length in 10..12) {
                val area3 = domestic.substring(0, 3)
                val area4 = domestic.substring(0, 4)
                val matchedZh = CN_AREA_CODES[area3] ?: CN_AREA_CODES[area4]
                if (matchedZh != null) {
                    val place = if (Locale.getDefault().language == "zh") {
                        localizeChinaPlaceIfNeeded(matchedZh)
                    } else {
                        rawGeo?.takeIf { it.isNotBlank() && !it.equals("China", ignoreCase = true) }
                            ?: localizeChinaPlaceIfNeeded(matchedZh)
                    }
                    return formatChinaAttribution(place, context.getString(R.string.attr_landline))
                }
            }

            // Fallback normalization for other CN numbers
            val cleanedGeo = normalizeChinaRegionText(rawGeo)
            return cleanedGeo?.let { localizeChinaPlaceIfNeeded(it) }
        }

        // Global International Attribution (non-CN numbers)
        val homeIso = detectHomeCountryIso(context)
        val existingGeo = rawGeo?.trim()?.takeIf { it.isNotEmpty() }
            ?: resolveOfflineGeocoder(trimmed, homeIso)
        if (!existingGeo.isNullOrBlank()) {
            return existingGeo
        }
        val intlCode = extractInternationalCallingCode(trimmed)
        if (intlCode != null) {
            val iso = INTL_CODE_TO_ISO.firstOrNull { it.first == intlCode }?.second
            if (iso != null) {
                return Locale("", iso).getDisplayCountry(Locale.getDefault()).takeIf { it.isNotBlank() }
            }
        }
        return null
    }

    fun needsHlrLookup(context: Context, rawNumber: String, rawGeo: String?): Boolean {
        if (!DialerPreferences.isOnlineLookupEnabled(context)) return false
        if (!isChinaNumber(context, rawNumber)) return false
        val domestic = normalizeDomesticChinaDigits(rawNumber)
        if (domestic.length != 11 || !domestic.startsWith("1")) return false
        val prefix7 = domestic.substring(0, 7)
        if (DialerPreferences.getCachedHlrGeo(context, prefix7) != null) return false
        val normalizedExisting = normalizeChinaRegionText(rawGeo)
        return normalizedExisting.isNullOrBlank()
    }

    suspend fun fetchHlrGeoIfNeeded(context: Context, rawNumber: String): Boolean = withContext(Dispatchers.IO) {
        if (!DialerPreferences.isOnlineLookupEnabled(context)) return@withContext false
        if (!isChinaNumber(context, rawNumber)) return@withContext false
        val domestic = normalizeDomesticChinaDigits(rawNumber)
        if (domestic.length != 11 || !domestic.startsWith("1")) return@withContext false
        val prefix7 = domestic.substring(0, 7)
        if (DialerPreferences.getCachedHlrGeo(context, prefix7) != null) return@withContext false
        if (!inFlightHlrPrefixes.add(prefix7)) return@withContext false
        try {
            // STRICT PRIVACY: ONLY send 7-digit HLR prefix + "0000" (never last 4 digits!)
            val masked = "${prefix7}0000"
            val result = query360Hlr(masked) ?: queryBaiduHlr(masked)
            if (result != null) {
                DialerPreferences.putCachedHlrGeo(context, prefix7, result)
                true
            } else {
                false
            }
        } finally {
            inFlightHlrPrefixes.remove(prefix7)
        }
    }

    private fun query360Hlr(masked11: String): DialerPreferences.HlrGeoEntry? = runCatching {
        val body = httpGetString(
            url = "https://cx.shouji.360.cn/phonearea.php?number=$masked11",
            timeoutMs = 3000,
            maxBytes = 16 * 1024,
        ) ?: return@runCatching null
        val json = org.json.JSONObject(body)
        if (json.optInt("code", -1) != 0) return@runCatching null
        val data = json.optJSONObject("data") ?: return@runCatching null
        val prov = data.optString("province").trim()
        val city = data.optString("city").trim()
        val sp = data.optString("sp").trim()
        if (prov.isEmpty() && city.isEmpty()) return@runCatching null
        DialerPreferences.HlrGeoEntry(province = prov, city = city, sp = sp)
    }.getOrNull()

    private fun queryBaiduHlr(masked11: String): DialerPreferences.HlrGeoEntry? = runCatching {
        val body = httpGetString(
            url = "https://mobsec-dianhua.baidu.com/dianhua_api/open/location?tel=$masked11",
            timeoutMs = 3000,
            maxBytes = 16 * 1024,
        ) ?: return@runCatching null
        val json = org.json.JSONObject(body)
        val resp = json.optJSONObject("response") ?: return@runCatching null
        val item = resp.optJSONObject(masked11) ?: return@runCatching null
        val detail = item.optJSONObject("detail") ?: return@runCatching null
        val prov = detail.optString("province").trim()
        val areaArr = detail.optJSONArray("area")
        val city = areaArr?.optJSONObject(0)?.optString("city")?.trim().orEmpty()
        val op = detail.optString("operator").trim()
        if (prov.isEmpty() && city.isEmpty()) return@runCatching null
        DialerPreferences.HlrGeoEntry(province = prov, city = city, sp = op)
    }.getOrNull()

    fun isOfficialWhitelisted(context: Context, rawNumber: String): Boolean {
        if (!isChinaNumber(context, rawNumber)) return false
        val domestic = normalizeDomesticChinaDigits(rawNumber)
        return OFFICIAL_CN_HOTLINES.containsKey(domestic)
    }

    fun resolveCallerId(
        context: Context,
        rawNumber: String,
        isInContacts: Boolean,
    ): CallerIdInfo? {
        val trimmed = rawNumber.trim()
        if (trimmed.isEmpty()) return null

        // 1. User custom tag always has top priority
        val userTag = DialerPreferences.getCustomNumberTag(context, trimmed)
        if (userTag != null && userTag.label.isNotBlank()) {
            return CallerIdInfo(
                label = userTag.label,
                kind = CallerIdKind.USER_TAG,
                isSpamOrRisk = userTag.isSpam,
                isVerified = false,
                isUserTag = true,
            )
        }

        // 2. Global emergency number badge
        val digitsOnly = trimmed.filter { it.isDigit() }
        if (digitsOnly in EMERGENCY_FALLBACK_SET) {
            return CallerIdInfo(
                label = context.getString(R.string.caller_id_emergency_service),
                kind = CallerIdKind.EMERGENCY,
                isSpamOrRisk = false,
                isVerified = true,
            )
        }

        // 3. Verified China official hotlines (only when China number)
        val isCn = isChinaNumber(context, trimmed)
        val domesticCn = if (isCn) normalizeDomesticChinaDigits(trimmed) else ""
        if (isCn && domesticCn.isNotEmpty()) {
            OFFICIAL_CN_HOTLINES[domesticCn]?.let { hotline ->
                val name = if (Locale.getDefault().language == "zh") hotline.zhName else hotline.enName
                return CallerIdInfo(
                    label = name,
                    kind = hotline.kind,
                    isSpamOrRisk = false,
                    isVerified = true,
                )
            }
        }

        // Never run spam heuristics or online spam tags for saved contacts
        if (isInContacts) return null

        // 4. Cached Online Caller-ID / Spam Tag (only when China number + online lookup enabled)
        if (isCn && DialerPreferences.isOnlineLookupEnabled(context) && domesticCn.length >= 7) {
            val cached = DialerPreferences.getCachedOnlineCallerId(context, domesticCn)
            if (cached != null && cached.label.isNotBlank()) {
                val kind = runCatching { CallerIdKind.valueOf(cached.kindName) }
                    .getOrDefault(CallerIdKind.SPAM_ONLINE)
                val localized = localizeOnlineMarkLabel(context, cached.label)
                val display = if (cached.reportCount > 0) {
                    context.getString(R.string.caller_id_online_reports_fmt, localized, cached.reportCount)
                } else {
                    localized
                }
                return CallerIdInfo(
                    label = display,
                    kind = kind,
                    isSpamOrRisk = kind == CallerIdKind.SPAM_ONLINE,
                    isVerified = kind == CallerIdKind.SERVICE_ONLINE,
                    reportCount = cached.reportCount,
                )
            }
        }

        // 5. Smart Heuristic Rules
        if (isOverseasNumber(context, trimmed)) {
            return CallerIdInfo(
                label = context.getString(R.string.caller_id_overseas_risk),
                kind = CallerIdKind.OVERSEAS_RISK,
                isSpamOrRisk = true,
            )
        }

        if (isCn && domesticCn.isNotEmpty()) {
            if (domesticCn.length >= 6 &&
                (domesticCn.startsWith("952") ||
                    domesticCn.startsWith("954") ||
                    domesticCn.startsWith("950") ||
                    domesticCn.startsWith("951"))
            ) {
                return CallerIdInfo(
                    label = context.getString(R.string.caller_id_spam_promo),
                    kind = CallerIdKind.SPAM_PROMO,
                    isSpamOrRisk = true,
                )
            }
            if (domesticCn.length == 10 &&
                (domesticCn.startsWith("400") || domesticCn.startsWith("800"))
            ) {
                return CallerIdInfo(
                    label = context.getString(R.string.caller_id_spam_400),
                    kind = CallerIdKind.SPAM_400,
                    isSpamOrRisk = true,
                )
            }
            if (domesticCn.length == 11 &&
                domesticCn.substring(0, 3) in setOf("170", "171", "162", "165", "167")
            ) {
                return CallerIdInfo(
                    label = context.getString(R.string.caller_id_virtual_carrier),
                    kind = CallerIdKind.VIRTUAL_CARRIER,
                    isSpamOrRisk = true,
                )
            }
        }

        return null
    }

    fun canQueryOnlineCallerId(context: Context, rawNumber: String, isInContacts: Boolean): Boolean {
        if (!DialerPreferences.isOnlineLookupEnabled(context)) return false
        if (isInContacts) return false
        if (!isChinaNumber(context, rawNumber)) return false
        val domestic = normalizeDomesticChinaDigits(rawNumber)
        if (domestic.length < 7) return false
        if (domestic in EMERGENCY_FALLBACK_SET) return false
        if (OFFICIAL_CN_HOTLINES.containsKey(domestic)) return false
        if (DialerPreferences.getCustomNumberTag(context, rawNumber) != null) return false
        return DialerPreferences.getCachedOnlineCallerId(context, domestic) == null
    }

    suspend fun fetchOnlineCallerIdIfNeeded(
        context: Context,
        rawNumber: String,
        isInContacts: Boolean,
    ): Boolean = withContext(Dispatchers.IO) {
        if (!canQueryOnlineCallerId(context, rawNumber, isInContacts)) return@withContext false
        val domestic = normalizeDomesticChinaDigits(rawNumber)
        if (!inFlightCallerIds.add(domestic)) return@withContext false
        try {
            val found = queryBaiduCallerId(domestic) ?: querySo360CallerId(domestic)
            val now = System.currentTimeMillis()
            if (found != null) {
                DialerPreferences.putCachedOnlineCallerId(
                    context = context,
                    canonicalNumber = domestic,
                    entry = found.copy(timestampMillis = now),
                )
                true
            } else {
                // Negative cache for 24h so we do not repeatedly query unmarked numbers
                DialerPreferences.putCachedOnlineCallerId(
                    context = context,
                    canonicalNumber = domestic,
                    entry = DialerPreferences.OnlineCallerIdEntry(
                        label = "",
                        kindName = CallerIdKind.NONE.name,
                        reportCount = 0,
                        timestampMillis = now,
                    ),
                )
                false
            }
        } finally {
            inFlightCallerIds.remove(domestic)
        }
    }

    private fun queryBaiduCallerId(domesticNumber: String): DialerPreferences.OnlineCallerIdEntry? = runCatching {
        val body = httpGetString(
            url = "https://mobsec-dianhua.baidu.com/dianhua_api/open/location?tel=$domesticNumber",
            timeoutMs = 2500,
            maxBytes = 24 * 1024,
        ) ?: return@runCatching null
        val json = org.json.JSONObject(body)
        val resp = json.optJSONObject("response") ?: return@runCatching null
        val item = resp.optJSONObject(domesticNumber) ?: return@runCatching null
        val detail = item.optJSONObject("detail")
        val candidate = listOf(
            item.optString("name"),
            item.optString("tag"),
            detail?.optString("name").orEmpty(),
            detail?.optString("tag").orEmpty(),
        ).map { it.trim() }
            .firstOrNull { it.isNotEmpty() && it != domesticNumber && !it.all { ch -> ch.isDigit() } }
            ?: return@runCatching null
        val kind = classifyOnlineLabel(candidate)
        DialerPreferences.OnlineCallerIdEntry(
            label = candidate.take(24),
            kindName = kind.name,
            reportCount = 0,
            timestampMillis = System.currentTimeMillis(),
        )
    }.getOrNull()

    private fun querySo360CallerId(domesticNumber: String): DialerPreferences.OnlineCallerIdEntry? = runCatching {
        val html = httpGetString(
            url = "https://www.so.com/s?q=$domesticNumber",
            timeoutMs = 2500,
            maxBytes = 160 * 1024,
            userAgent = "Mozilla/5.0 (Linux; Android 15; Pixel 9) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36",
        ) ?: return@runCatching null

        // Structured 360 mark pattern: "被N位...标记为XXX"
        val countRegex = Regex("被\\s*(\\d+)\\s*位[^<]{0,24}?标记为\\s*(?:<[^>]+>\\s*)*([^<\"'\\s]{2,16})")
        val countMatch = countRegex.find(html)
        if (countMatch != null) {
            val count = countMatch.groupValues[1].toIntOrNull() ?: 0
            val rawLabel = countMatch.groupValues[2].trim().trim('"', '\'', '，', '。', '！')
            if (rawLabel.isNotEmpty()) {
                return@runCatching DialerPreferences.OnlineCallerIdEntry(
                    label = rawLabel.take(20),
                    kindName = classifyOnlineLabel(rawLabel).name,
                    reportCount = count,
                    timestampMillis = System.currentTimeMillis(),
                )
            }
        }

        // Scoped mohe-phm / mohe-mobilecheck card snippet
        val cardIdx = listOf(
            html.indexOf("mohe-mobilecheck"),
            html.indexOf("mohe-phm"),
            html.indexOf("mohe-tips"),
        ).filter { it >= 0 }.minOrNull()
        if (cardIdx != null) {
            val snippet = html.substring(cardIdx, (cardIdx + 4000).coerceAtMost(html.length))
            val knownLabels = listOf(
                "诈骗电话", "疑似诈骗", "骚扰电话", "疑似骚扰", "广告推销",
                "房产中介", "保险理财", "响一声", "快递送餐", "外卖送餐",
                "快递物流", "外卖", "客服电话", "出租车",
            )
            val matchedLabel = knownLabels.firstOrNull { snippet.contains(it) }
            if (matchedLabel != null) {
                val numMatch = Regex("(\\d+)\\s*位").find(snippet)
                val count = numMatch?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
                return@runCatching DialerPreferences.OnlineCallerIdEntry(
                    label = matchedLabel,
                    kindName = classifyOnlineLabel(matchedLabel).name,
                    reportCount = count,
                    timestampMillis = System.currentTimeMillis(),
                )
            }
        }
        null
    }.getOrNull()

    private fun classifyOnlineLabel(label: String): CallerIdKind {
        val spamKeywords = listOf(
            "诈骗", "骚扰", "广告", "推销", "中介", "保险", "理财", "贷款", "催收", "响一声", "营销",
        )
        return if (spamKeywords.any { label.contains(it) }) {
            CallerIdKind.SPAM_ONLINE
        } else {
            CallerIdKind.SERVICE_ONLINE
        }
    }

    private fun localizeOnlineMarkLabel(context: Context, rawLabel: String): String {
        if (Locale.getDefault().language == "zh") return rawLabel
        return when {
            rawLabel.contains("诈骗") -> context.getString(R.string.tag_preset_fraud)
            rawLabel.contains("骚扰") -> context.getString(R.string.tag_preset_spam)
            rawLabel.contains("广告") || rawLabel.contains("推销") -> context.getString(R.string.tag_preset_promo)
            rawLabel.contains("中介") -> context.getString(R.string.tag_preset_agency)
            rawLabel.contains("快递") || rawLabel.contains("外卖") || rawLabel.contains("送餐") ->
                context.getString(R.string.tag_preset_delivery)
            rawLabel.contains("保险") || rawLabel.contains("理财") -> context.getString(R.string.tag_preset_finance)
            else -> rawLabel
        }
    }

    private fun httpGetString(
        url: String,
        timeoutMs: Int,
        maxBytes: Int,
        userAgent: String? = null,
    ): String? {
        val conn = (java.net.URL(url).openConnection() as? java.net.HttpURLConnection) ?: return null
        return try {
            conn.requestMethod = "GET"
            conn.connectTimeout = timeoutMs
            conn.readTimeout = timeoutMs
            conn.instanceFollowRedirects = true
            if (userAgent != null) {
                conn.setRequestProperty("User-Agent", userAgent)
            }
            conn.setRequestProperty("Accept", "*/*")
            if (conn.responseCode !in 200..299) return null
            conn.inputStream.use { stream ->
                val out = java.io.ByteArrayOutputStream()
                val buf = ByteArray(4096)
                var total = 0
                while (total < maxBytes) {
                    val n = stream.read(buf, 0, minOf(buf.size, maxBytes - total))
                    if (n <= 0) break
                    out.write(buf, 0, n)
                    total += n
                }
                out.toString(Charsets.UTF_8.name())
            }
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { conn.disconnect() }
        }
    }
}

