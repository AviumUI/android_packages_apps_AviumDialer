package org.avium.dialer.data

import android.Manifest
import android.app.role.RoleManager
import android.content.ComponentName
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
import android.telecom.VideoProfile
import android.telephony.PhoneNumberUtils
import android.telephony.SubscriptionManager
import android.telephony.TelephonyManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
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
                            simLabel = simLabel,
                            numberPresentation = pres,
                            dateBucket = bucket,
                            simSlotIndex = resolvedSim?.slotIndex,
                            simAccentColor = resolvedSim?.accentColor,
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
        return cleaned in setOf("112", "911", "110", "119", "120", "122")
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
            // Prefer TelecomManager.placeCall when we hold CALL_PRIVILEGED or are default dialer;
            // fall back to ACTION_CALL_EMERGENCY / ACTION_CALL_PRIVILEGED directly so 112/911 always connects.
            val hasPrivileged = context.checkSelfPermission("android.permission.CALL_PRIVILEGED") ==
                PackageManager.PERMISSION_GRANTED
            if (telecom != null && (hasPrivileged || isDefaultDialer())) {
                val placed = runCatching {
                    telecom.placeCall(uri, Bundle())
                    true
                }.getOrDefault(false)
                if (placed) return PlaceCallResult.PLACED
            }
            val emergencyActions = listOf(
                Intent.ACTION_CALL_EMERGENCY,
                "android.intent.action.CALL_PRIVILEGED",
            )
            for (action in emergencyActions) {
                val emIntent = Intent(action, uri).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK
                }
                val started = runCatching {
                    context.startActivity(emIntent)
                    true
                }.getOrDefault(false)
                if (started) return PlaceCallResult.PLACED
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
