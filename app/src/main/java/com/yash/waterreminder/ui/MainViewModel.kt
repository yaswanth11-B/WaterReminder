package com.yash.waterreminder.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.yash.waterreminder.alarm.ReminderScheduler
import com.yash.waterreminder.alarm.ScheduleCalculator
import com.yash.waterreminder.audio.TtsManager
import com.yash.waterreminder.audio.VoiceManager
import com.yash.waterreminder.calling.SimInfo
import com.yash.waterreminder.calling.SimManager
import com.yash.waterreminder.data.ReminderLog
import com.yash.waterreminder.data.ReminderSettings
import com.yash.waterreminder.data.ReminderSchedule
import com.yash.waterreminder.data.QuietHoursSettings
import com.yash.waterreminder.data.WaterReminderRepository
import com.yash.waterreminder.diagnostics.DeviceDiagnostics
import com.yash.waterreminder.diagnostics.DiagnosticReport
import com.yash.waterreminder.permissions.PermissionChecker
import com.yash.waterreminder.permissions.PermissionState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject

data class DetailedSystemStatus(
    val permissionState: PermissionState,
    val nextScheduledTimeMillis: Long?,
    val schedulingStatusText: String
)

data class MainUiState(
    val settings: ReminderSettings = ReminderSettings(),
    val schedules: List<ReminderSchedule> = emptyList(),
    val logs: List<ReminderLog> = emptyList(),
    val phoneError: String? = null,
    val isSavedSuccess: Boolean = false,
    val systemStatus: DetailedSystemStatus = DetailedSystemStatus(
        permissionState = PermissionState(
            hasNotificationPermission = true,
            canScheduleExactAlarm = true,
            hasCallPhonePermission = false,
            hasSendSmsPermission = false,
            hasRecordAudioPermission = false,
            hasReadPhoneStatePermission = false,
            isIgnoringBatteryOptimizations = false
        ),
        nextScheduledTimeMillis = null,
        schedulingStatusText = "Disabled"
    ),
    val availableSims: List<SimInfo> = emptyList(),
    val diagnosticReport: DiagnosticReport? = null,
    val isRecordingVoice: Boolean = false,
    val isPlayingAudio: Boolean = false
)

class MainViewModel(
    application: Application,
    private val repository: WaterReminderRepository
) : AndroidViewModel(application) {

    private val voiceManager = VoiceManager(application)
    private val ttsManager = TtsManager(application)
    val ttsStatus = ttsManager.status

    private val _settingsState = MutableStateFlow(ReminderSettings())
    private val _schedules = MutableStateFlow<List<ReminderSchedule>>(emptyList())
    val schedules = _schedules as StateFlow<List<ReminderSchedule>>
    private val _quietHours = MutableStateFlow(QuietHoursSettings())
    val quietHours: StateFlow<QuietHoursSettings> = _quietHours
    private val _phoneError = MutableStateFlow<String?>(null)
    private val _isSavedSuccess = MutableStateFlow(false)
    private val _systemStatus = MutableStateFlow(computeSystemStatus(application, ReminderSettings()))
    private val _availableSims = MutableStateFlow<List<SimInfo>>(emptyList())
    private val _diagnosticReport = MutableStateFlow<DiagnosticReport?>(null)
    private val _isRecordingVoice = MutableStateFlow(false)
    private val _isPlayingAudio = MutableStateFlow(false)
    private val settingsMutex = Mutex()

    val uiState: StateFlow<MainUiState> = combine(
        combine(
            _settingsState,
            repository.logsFlow,
            _phoneError,
            _isSavedSuccess,
            _schedules
        ) { settings, logs, error, saved, schedules ->
            Tuple5(settings ?: ReminderSettings(), logs, error, saved, schedules)
        },
        combine(
            _systemStatus,
            _availableSims,
            _diagnosticReport,
            _isRecordingVoice,
            _isPlayingAudio
        ) { status, sims, diag, recording, playing ->
            Tuple5Status(status, sims, diag, recording, playing)
        }
    ) { t1, t2 ->
        MainUiState(
            settings = t1.val1,
            schedules = t1.val5,
            logs = t1.val2,
            phoneError = t1.val3,
            isSavedSuccess = t1.val4,
            systemStatus = t2.val1,
            availableSims = t2.val2,
            diagnosticReport = t2.val3,
            isRecordingVoice = t2.val4,
            isPlayingAudio = t2.val5
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = MainUiState()
    )

    private data class Tuple5<A, B, C, D, E>(val val1: A, val val2: B, val val3: C, val val4: D, val val5: E)
    private data class Tuple5Status<A, B, C, D, E>(val val1: A, val val2: B, val val3: C, val val4: D, val val5: E)

    init {
        viewModelScope.launch { repository.schedulesFlow.collect { _schedules.value = it } }
        viewModelScope.launch { _quietHours.value = repository.quietHours() }
        viewModelScope.launch {
            repository.settingsFlow.collect { savedSettings ->
                val current = savedSettings ?: ReminderSettings()
                _settingsState.value = current
                applyTtsSettings(current)
                scheduleFromDatabase(current)
                refreshSystemStatus(current)
            }
        }
    }

    fun saveSchedule(schedule: ReminderSchedule) {
        val modes = setOf(ReminderSchedule.MODE_INTERVAL, ReminderSchedule.MODE_CUSTOM_INTERVAL, ReminderSchedule.MODE_FIXED_INTERVAL, ReminderSchedule.MODE_SPECIFIC)
        if (schedule.name.isBlank() || schedule.intervalMinutes !in 1..1440 || schedule.daysOfWeekMask !in 1..127 || schedule.startHour !in 0..23 || schedule.endHour !in 0..23 || schedule.startMinute !in 0..59 || schedule.endMinute !in 0..59 || schedule.mode !in modes) return
        if (schedule.mode == ReminderSchedule.MODE_SPECIFIC && (schedule.specificTimes.isBlank() || schedule.specificTimes.split(',').any { runCatching { java.time.LocalTime.parse(it.trim()) }.isFailure })) return
        viewModelScope.launch {
            repository.saveSchedule(schedule.copy(name = schedule.name.trim(), updatedAt = System.currentTimeMillis()))
            refreshSystemStatus()
        }
    }

    fun toggleSchedule(schedule: ReminderSchedule, enabled: Boolean) {
        viewModelScope.launch { repository.setScheduleEnabled(schedule.id, enabled); refreshSystemStatus() }
    }

    fun deleteSchedule(id: Long) {
        viewModelScope.launch { repository.deleteSchedule(id); refreshSystemStatus() }
    }

    fun saveQuietHours(settings: QuietHoursSettings) {
        if (!com.yash.waterreminder.alarm.QuietHoursPolicy.isValid(settings)) return
        viewModelScope.launch {
            repository.saveQuietHours(settings)
            _quietHours.value = settings
            refreshSystemStatus()
        }
    }

    suspend fun writeBackup(uri: Uri): Boolean = withContext(Dispatchers.IO) { runCatching {
        val settings = repository.getSettingsOnce()
        val schedules = repository.schedulesOnce()
        val quiet = repository.quietHours()
        val root = JSONObject().put("format", "water-reminder-backup").put("version", 1)
        val settingJson = JSONObject()
        ReminderSettings::class.java.declaredFields.filterNot { it.isSynthetic }.forEach { field ->
            if (field.name == "customVoicePath") return@forEach
            runCatching { field.isAccessible = true; settingJson.put(field.name, field.get(settings) ?: JSONObject.NULL) }
        }
        root.put("settings", settingJson)
        root.put("schedules", JSONArray().apply { schedules.forEach { item ->
            put(JSONObject().put("id", item.id).put("createdAt", item.createdAt).put("updatedAt", item.updatedAt).put("name", item.name).put("enabled", item.enabled).put("mode", item.mode).put("startHour", item.startHour).put("startMinute", item.startMinute).put("endHour", item.endHour).put("endMinute", item.endMinute).put("intervalMinutes", item.intervalMinutes).put("specificTimes", item.specificTimes).put("daysOfWeekMask", item.daysOfWeekMask))
        } })
        root.put("quiet", JSONObject().put("enabled", quiet.enabled).put("startHour", quiet.startHour).put("startMinute", quiet.startMinute).put("endHour", quiet.endHour).put("endMinute", quiet.endMinute).put("weekdayOverrides", quiet.weekdayOverrides).put("holidayEnabled", quiet.holidayEnabled).put("holidayStartDate", quiet.holidayStartDate).put("holidayEndDate", quiet.holidayEndDate).put("holidayName", quiet.holidayName))
        getApplication<Application>().contentResolver.openOutputStream(uri)?.bufferedWriter()?.use { it.write(root.toString(2)) } ?: error("Unable to open backup destination")
    }.isSuccess }

    suspend fun restoreBackup(uri: Uri): Boolean = withContext(Dispatchers.IO) { runCatching {
        val raw = getApplication<Application>().contentResolver.openInputStream(uri)?.bufferedReader()?.use { reader ->
            val result = StringBuilder()
            val buffer = CharArray(8192)
            while (true) {
                val count = reader.read(buffer)
                if (count < 0) break
                require(result.length + count <= 2_000_000) { "Backup exceeds the supported size" }
                result.append(buffer, 0, count)
            }
            result.toString()
        } ?: error("Unable to read backup")
        val root = JSONObject(raw)
        require(root.optString("format") == "water-reminder-backup" && root.optInt("version") == 1)
        val storedSettings = root.getJSONObject("settings")
        val current = repository.getSettingsOnce()
        fun nullableStoredString(key: String, fallback: String?): String? = if (!storedSettings.has(key)) fallback else storedSettings.opt(key).let { if (it == null || it == JSONObject.NULL) null else it as? String }
        val restored = current.copy(
            recipientNumber = storedSettings.optString("recipientNumber", current.recipientNumber),
            startHour = storedSettings.optInt("startHour", current.startHour),
            startMinute = storedSettings.optInt("startMinute", current.startMinute),
            endHour = storedSettings.optInt("endHour", current.endHour),
            endMinute = storedSettings.optInt("endMinute", current.endMinute),
            intervalMinutes = storedSettings.optInt("intervalMinutes", current.intervalMinutes),
            smsEnabled = storedSettings.optBoolean("smsEnabled", current.smsEnabled),
            smsTemplate = storedSettings.optString("smsTemplate", current.smsTemplate),
            simSubscriptionId = storedSettings.optInt("simSubscriptionId", current.simSubscriptionId),
            ttsMessage = storedSettings.optString("ttsMessage", current.ttsMessage),
            ttsLanguageTag = storedSettings.optString("ttsLanguageTag", current.ttsLanguageTag),
            ttsVoiceName = nullableStoredString("ttsVoiceName", current.ttsVoiceName),
            ttsSpeechRate = storedSettings.optDouble("ttsSpeechRate", current.ttsSpeechRate.toDouble()).toFloat(),
            ttsPitch = storedSettings.optDouble("ttsPitch", current.ttsPitch.toDouble()).toFloat(),
            ttsEnginePackage = storedSettings.optString("ttsEnginePackage", current.ttsEnginePackage),
            voiceMode = storedSettings.optString("voiceMode", current.voiceMode).let { if (it in setOf("RECORDED", "CUSTOM")) "TTS" else it },
            customVoicePath = null,
            dndEnabled = storedSettings.optBoolean("dndEnabled", current.dndEnabled),
            dndStartHour = storedSettings.optInt("dndStartHour", current.dndStartHour),
            dndStartMinute = storedSettings.optInt("dndStartMinute", current.dndStartMinute),
            dndEndHour = storedSettings.optInt("dndEndHour", current.dndEndHour),
            dndEndMinute = storedSettings.optInt("dndEndMinute", current.dndEndMinute),
            daysOfWeekMask = storedSettings.optInt("daysOfWeekMask", current.daysOfWeekMask),
            themeMode = storedSettings.optString("themeMode", current.themeMode),
            enabled = storedSettings.optBoolean("enabled", current.enabled),
            updatedAt = System.currentTimeMillis()
        )
        val scheduleArray = root.getJSONArray("schedules")
        val storedMaxId = (0 until scheduleArray.length()).maxOfOrNull { scheduleArray.getJSONObject(it).optLong("id", 0L) } ?: 0L
        val nextAvailableId = maxOf(repository.schedulesOnce().maxOfOrNull { it.id } ?: 0L, storedMaxId) + 1L
        val parsedSchedules = (0 until scheduleArray.length()).map { index ->
            val item = scheduleArray.getJSONObject(index)
            val storedId = item.optLong("id", 0L)
            ReminderSchedule(id = if (storedId > 0L) storedId else nextAvailableId + index, createdAt = item.optLong("createdAt", System.currentTimeMillis()), updatedAt = item.optLong("updatedAt", System.currentTimeMillis()), name = item.getString("name"), enabled = item.getBoolean("enabled"), mode = item.getString("mode"), startHour = item.getInt("startHour"), startMinute = item.getInt("startMinute"), endHour = item.getInt("endHour"), endMinute = item.getInt("endMinute"), intervalMinutes = item.getInt("intervalMinutes"), specificTimes = item.getString("specificTimes"), daysOfWeekMask = item.getInt("daysOfWeekMask"))
        }
        require(parsedSchedules.map { it.id }.distinct().size == parsedSchedules.size)
        parsedSchedules.forEach { require(it.name.isNotBlank() && it.intervalMinutes in 1..1440 && it.daysOfWeekMask in 1..127) }
        parsedSchedules.forEach { schedule ->
            require(schedule.mode in setOf(ReminderSchedule.MODE_INTERVAL, ReminderSchedule.MODE_CUSTOM_INTERVAL, ReminderSchedule.MODE_FIXED_INTERVAL, ReminderSchedule.MODE_SPECIFIC))
            require(schedule.startHour in 0..23 && schedule.endHour in 0..23 && schedule.startMinute in 0..59 && schedule.endMinute in 0..59)
        }
        parsedSchedules.filter { it.mode == ReminderSchedule.MODE_SPECIFIC }.forEach { schedule ->
            require(schedule.specificTimes.split(',').all { runCatching { java.time.LocalTime.parse(it.trim()) }.isSuccess })
        }
        val q = root.getJSONObject("quiet")
        val quiet = QuietHoursSettings(enabled = q.getBoolean("enabled"), startHour = q.getInt("startHour"), startMinute = q.getInt("startMinute"), endHour = q.getInt("endHour"), endMinute = q.getInt("endMinute"), weekdayOverrides = q.getString("weekdayOverrides"), holidayEnabled = q.getBoolean("holidayEnabled"), holidayStartDate = q.getString("holidayStartDate"), holidayEndDate = q.getString("holidayEndDate"), holidayName = q.getString("holidayName"))
        require(restored.recipientNumber.isBlank() || isValidPhoneNumber(restored.recipientNumber.replace(Regex("[\\s\\-\\(\\)]"), "")))
        require(restored.startHour in 0..23 && restored.endHour in 0..23 && restored.startMinute in 0..59 && restored.endMinute in 0..59 && restored.intervalMinutes in 1..1440)
        require(quiet.startHour in 0..23 && quiet.endHour in 0..23 && quiet.startMinute in 0..59 && quiet.endMinute in 0..59)
        require(com.yash.waterreminder.alarm.QuietHoursPolicy.isValid(quiet))
        if (quiet.holidayEnabled) {
            require(runCatching { java.time.LocalDate.parse(quiet.holidayStartDate) }.isSuccess)
            require(runCatching { java.time.LocalDate.parse(quiet.holidayEndDate) }.isSuccess)
            require(quiet.holidayEndDate >= quiet.holidayStartDate)
        }
        require(restored.ttsSpeechRate in 0.1f..3f && restored.ttsPitch in 0.1f..3f)
        settingsMutex.withLock {
            repository.replaceConfiguration(restored, parsedSchedules, quiet)
            _settingsState.value = restored
            _quietHours.value = quiet
        }
        refreshSystemStatus(restored)
    }.isSuccess }

    fun refreshSystemStatus(settings: ReminderSettings = _settingsState.value) {
        val app = getApplication<Application>()
        scheduleFromDatabase(settings)
        _systemStatus.value = computeSystemStatus(app, settings, _schedules.value, _quietHours.value)
        _availableSims.value = SimManager.getAvailableSims(app)
        _diagnosticReport.value = DeviceDiagnostics.generateReport(app)
    }

    private fun scheduleFromDatabase(settings: ReminderSettings) {
        viewModelScope.launch {
            val schedules = repository.schedulesOnce()
            val quietHours = repository.quietHours()
            val dao = (getApplication<Application>() as com.yash.waterreminder.WaterReminderApplication).database.reminderDao()
            ReminderScheduler.cancelInactiveRetries(getApplication(), dao, settings, schedules)
            val enabled = settings.enabled && schedules.any { it.enabled }
            if (settings.recipientNumber.isNotBlank() && enabled) {
                val result = ReminderScheduler.scheduleNextAlarm(getApplication(), settings, schedules, quietHours)
                if (result == com.yash.waterreminder.alarm.SchedulingResult.MissingExactAlarmPermission || result is com.yash.waterreminder.alarm.SchedulingResult.Error)
                    com.yash.waterreminder.alarm.NotificationHelper.showEvent(getApplication(), "Reminder scheduling needs attention", result.toString(), 10_010)
            }
            else ReminderScheduler.cancelAlarms(getApplication())
        }
    }

    fun updateRecipientNumber(number: String) {
        _settingsState.value = _settingsState.value.copy(recipientNumber = number)
        _phoneError.value = null
        _isSavedSuccess.value = false
    }

    fun updateEnabled(enabled: Boolean) {
        if (enabled && _settingsState.value.recipientNumber.isBlank()) {
            _phoneError.value = "Add a recipient phone number before enabling reminders."
            return
        }
        val updated = _settingsState.value.copy(enabled = enabled)
        _settingsState.value = updated
        _isSavedSuccess.value = false
        viewModelScope.launch {
            settingsMutex.withLock {
                repository.saveSettings(updated.copy(updatedAt = System.currentTimeMillis()))
                refreshSystemStatus(updated)
            }
        }
    }

    fun updateTimeWindow(startHour: Int, startMinute: Int, endHour: Int, endMinute: Int) {
        val updated = _settingsState.value.copy(
            startHour = startHour,
            startMinute = startMinute,
            endHour = endHour,
            endMinute = endMinute
        )
        _settingsState.value = updated
        _isSavedSuccess.value = false
        persistScheduleSettings(updated)
    }

    fun updateInterval(intervalMinutes: Int) {
        val updated = _settingsState.value.copy(intervalMinutes = intervalMinutes)
        _settingsState.value = updated
        _isSavedSuccess.value = false
        persistScheduleSettings(updated)
    }

    fun updateDayEnabled(dayOfWeekValue: Int, enabled: Boolean) {
        if (dayOfWeekValue !in 1..7) return
        val bit = 1 shl (dayOfWeekValue - 1)
        val oldMask = _settingsState.value.daysOfWeekMask
        val newMask = if (enabled) oldMask or bit else oldMask and bit.inv()
        val updated = _settingsState.value.copy(daysOfWeekMask = newMask and 0x7f)
        _settingsState.value = updated
        _isSavedSuccess.value = false
        persistScheduleSettings(updated)
    }

    fun updateThemeMode(mode: String) {
        val updated = _settingsState.value.copy(themeMode = mode)
        _settingsState.value = updated
        viewModelScope.launch {
            settingsMutex.withLock { repository.saveSettings(updated.copy(updatedAt = System.currentTimeMillis())) }
        }
    }

    fun updateDndEnabled(enabled: Boolean) {
        persistQuietHours(_settingsState.value.copy(dndEnabled = enabled))
    }

    fun updateDndWindow(startHour: Int, startMinute: Int, endHour: Int, endMinute: Int) {
        persistQuietHours(
            _settingsState.value.copy(
                dndStartHour = startHour,
                dndStartMinute = startMinute,
                dndEndHour = endHour,
                dndEndMinute = endMinute
            )
        )
    }

    private fun persistQuietHours(updated: ReminderSettings) {
        _settingsState.value = updated
        _isSavedSuccess.value = false
        persistScheduleSettings(updated)
    }

    private fun persistScheduleSettings(updated: ReminderSettings) {
        viewModelScope.launch {
            settingsMutex.withLock {
                val toSave = updated.copy(updatedAt = System.currentTimeMillis())
                repository.saveSettings(toSave)
                scheduleFromDatabase(toSave)
                refreshSystemStatus(toSave)
            }
        }
    }

    fun updateVoiceMode(voiceMode: String) {
        _settingsState.value = _settingsState.value.copy(voiceMode = voiceMode)
        _isSavedSuccess.value = false
    }

    fun updateSmsEnabled(smsEnabled: Boolean) {
        _settingsState.value = _settingsState.value.copy(smsEnabled = smsEnabled)
        _isSavedSuccess.value = false
    }

    fun updateSmsTemplate(template: String) {
        _settingsState.value = _settingsState.value.copy(smsTemplate = template)
        _isSavedSuccess.value = false
    }

    fun updateTtsMessage(message: String) {
        _settingsState.value = _settingsState.value.copy(ttsMessage = message)
        _isSavedSuccess.value = false
    }

    fun updateTtsLanguage(languageTag: String) {
        val updated = _settingsState.value.copy(ttsLanguageTag = languageTag, ttsVoiceName = null)
        _settingsState.value = updated
        applyTtsSettings(updated)
        _isSavedSuccess.value = false
    }

    fun updateTtsEngine(packageName: String) {
        val updated = _settingsState.value.copy(ttsEnginePackage = packageName, ttsVoiceName = null, ttsLanguageTag = "")
        _settingsState.value = updated
        applyTtsSettings(updated)
        _isSavedSuccess.value = false
    }

    fun updateTtsVoice(voiceName: String?) {
        val updated = _settingsState.value.copy(ttsVoiceName = voiceName)
        _settingsState.value = updated
        applyTtsSettings(updated)
        _isSavedSuccess.value = false
    }

    fun updateTtsSpeechRate(rate: Float) {
        val updated = _settingsState.value.copy(ttsSpeechRate = rate)
        _settingsState.value = updated
        applyTtsSettings(updated)
        _isSavedSuccess.value = false
    }

    fun updateTtsPitch(pitch: Float) {
        val updated = _settingsState.value.copy(ttsPitch = pitch)
        _settingsState.value = updated
        applyTtsSettings(updated)
        _isSavedSuccess.value = false
    }

    private fun applyTtsSettings(settings: ReminderSettings) {
        ttsManager.configure(settings.ttsLanguageTag, settings.ttsVoiceName, settings.ttsSpeechRate, settings.ttsPitch, settings.ttsEnginePackage)
    }

    fun updateSimSubscriptionId(subId: Int) {
        _settingsState.value = _settingsState.value.copy(simSubscriptionId = subId)
        _isSavedSuccess.value = false
    }

    fun startRecordingVoice() {
        val file = voiceManager.startRecording()
        if (file != null) {
            _isRecordingVoice.value = true
        }
    }

    fun stopRecordingVoice() {
        val recordedFile: File? = voiceManager.stopRecording()
        _isRecordingVoice.value = false
        if (recordedFile != null && recordedFile.exists()) {
            val updated = _settingsState.value.copy(customVoicePath = recordedFile.absolutePath)
            _settingsState.value = updated
            viewModelScope.launch {
                settingsMutex.withLock { repository.saveSettings(updated.copy(updatedAt = System.currentTimeMillis())) }
            }
        }
    }

    fun playVoicePreview() {
        val customPath = _settingsState.value.customVoicePath
        if (customPath != null && File(customPath).exists()) {
            _isPlayingAudio.value = true
            voiceManager.playAudio(customPath) {
                _isPlayingAudio.value = false
            }
        } else {
            testTtsSpeech()
        }
    }

    fun stopAudioPreview() {
        voiceManager.stopPlayback()
        _isPlayingAudio.value = false
    }

    fun testTtsSpeech() {
        _isPlayingAudio.value = true
        ttsManager.speak(_settingsState.value.ttsMessage) {
            _isPlayingAudio.value = false
        }
    }

    fun saveSettings(): Boolean {
        val current = _settingsState.value
        val cleanedPhone = current.recipientNumber.replace(Regex("[\\s\\-\\(\\)]"), "")

        if (current.enabled && cleanedPhone.isBlank()) {
            _phoneError.value = "Recipient phone number is required when reminders are enabled."
            return false
        }

        if (cleanedPhone.isNotBlank() && !isValidPhoneNumber(cleanedPhone)) {
            _phoneError.value = "Please enter a valid phone number (7-15 digits, e.g., +1234567890)."
            return false
        }

        _phoneError.value = null

        viewModelScope.launch {
            settingsMutex.withLock {
                val toSave = current.copy(
                    recipientNumber = current.recipientNumber.trim(),
                    updatedAt = System.currentTimeMillis()
                )
                repository.saveSettings(toSave)

                scheduleFromDatabase(toSave)

                _isSavedSuccess.value = true
                refreshSystemStatus(toSave)
            }
        }
        return true
    }

    fun resetSavedSuccessFlag() {
        _isSavedSuccess.value = false
    }

    fun clearLogs() {
        viewModelScope.launch {
            repository.clearLogs()
        }
    }

    override fun onCleared() {
        super.onCleared()
        ttsManager.shutdown()
        voiceManager.stopPlayback()
    }

    private fun isValidPhoneNumber(phone: String): Boolean {
        val phoneRegex = Regex("^\\+?[0-9]{7,15}$")
        return phoneRegex.matches(phone)
    }

    private companion object {
        fun computeSystemStatus(app: Application, settings: ReminderSettings, schedules: List<ReminderSchedule> = emptyList(), quietHours: QuietHoursSettings = QuietHoursSettings()): DetailedSystemStatus {
            val permissions = PermissionChecker.checkAllPermissions(app)
            val enabled = settings.enabled && schedules.any { it.enabled }

            if (!enabled) {
                return DetailedSystemStatus(
                    permissionState = permissions,
                    nextScheduledTimeMillis = null,
                    schedulingStatusText = "Reminders Disabled"
                )
            }

            if (settings.recipientNumber.isBlank()) {
                return DetailedSystemStatus(
                    permissionState = permissions,
                    nextScheduledTimeMillis = null,
                    schedulingStatusText = "Recipient Phone Number Required"
                )
            }

            if (!permissions.canScheduleExactAlarm) {
                return DetailedSystemStatus(
                    permissionState = permissions,
                    nextScheduledTimeMillis = null,
                    schedulingStatusText = "Waiting for Exact Alarm Permission"
                )
            }

            val nextTime = if (schedules.isNotEmpty()) com.yash.waterreminder.alarm.MultiScheduleCalculator.next(schedules, System.currentTimeMillis(), quietHours = quietHours)?.epochMillis
            else ScheduleCalculator.calculateNextReminderTime(settings, System.currentTimeMillis())

            return DetailedSystemStatus(
                permissionState = permissions,
                nextScheduledTimeMillis = nextTime,
                schedulingStatusText = if (nextTime != null) "Scheduled" else "No eligible times outside quiet hours"
            )
        }
    }
}

class MainViewModelFactory(
    private val application: Application,
    private val repository: WaterReminderRepository
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(MainViewModel::class.java)) {
            return MainViewModel(application, repository) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class")
    }
}
