package com.theblankstate.preamble.viewmodel

import android.content.Context
import com.theblankstate.preamble.analytics.AnalyticsManager
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.theblankstate.preamble.PreambleApplication
import com.theblankstate.preamble.data.AdminTask
import com.theblankstate.preamble.data.Task
import com.theblankstate.preamble.data.deferredFrom
import com.theblankstate.preamble.billing.PremiumGate
import com.theblankstate.preamble.data.TaskInputValidator
import com.theblankstate.preamble.repository.AdminTaskRepository
import com.theblankstate.preamble.repository.TaskRepository
import com.theblankstate.preamble.repository.Friend
import com.theblankstate.preamble.sync.GoogleCalendarManager
import com.theblankstate.preamble.sync.GoogleSyncCoordinator
import com.theblankstate.preamble.sync.GoogleTasksManager
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.theblankstate.preamble.R

class TaskViewModel(
    private val repository: TaskRepository,
    private val appContext: Context
) : ViewModel() {

    private val database = (appContext.applicationContext as com.theblankstate.preamble.PreambleApplication).database
    private val syncMutationDao = database.syncMutationDao()

    /**
     * Probe used to classify connectivity when stamping the initial collaborative
     * Send_Status (collaborative-tasks, Req 23.2/24.2). Behind an interface so the pure
     * [com.theblankstate.preamble.collab.CollaborativeSend] machine stays testable; tests can
     * substitute a fake.
     */
    internal var connectivityProbe: com.theblankstate.preamble.ai.ConnectivityProbe =
        com.theblankstate.preamble.ai.AndroidConnectivityProbe(appContext)

    private val today = TaskRepository.todayString()

    // ── Admin Tasks (broadcasts) ──
    private val adminTaskRepo = AdminTaskRepository(appContext)
    val adminTasks: StateFlow<List<AdminTask>> = adminTaskRepo.adminTasks

    init {
        refreshAdminTasks()
    }

    fun refreshAdminTasks() {
        viewModelScope.launch {
            adminTaskRepo.refresh()
        }
    }

    fun dismissAdminTask(taskId: String) {
        adminTaskRepo.dismissTask(taskId)
    }

    fun adminTaskActioned(taskId: String) {
        adminTaskRepo.markInteracted(taskId)
    }

    // Tag filter
    private val _selectedTagFilter = MutableStateFlow<String?>(null)
    val selectedTagFilter: StateFlow<String?> = _selectedTagFilter.asStateFlow()

    // Loading guard: suppress empty-state flash while Room hydrates
    private val _isInitialLoad = MutableStateFlow(true)
    val isInitialLoad: StateFlow<Boolean> = _isInitialLoad.asStateFlow()

    private val _allTodayTasks: StateFlow<List<Task>> = repository.getTasksForDate(today)
        .onEach { _isInitialLoad.value = false }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val todayTasks: StateFlow<List<Task>> = combine(
        _allTodayTasks,
        _selectedTagFilter
    ) { tasks, tagFilter ->
        val filtered = if (tagFilter == null) tasks
            else tasks.filter { it.tagList.contains(tagFilter) }
        // Smart ordering: deadline urgency × 5 + priority × 3 + staleness + rollover bonus.
        // Snoozed/completed automatically sink to bottom inside TaskOrderer.
        com.theblankstate.preamble.ai.TaskOrderer.ordered(filtered)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Subtask state
    private val _subtaskCounts = MutableStateFlow<Map<String, Pair<Int, Int>>>(emptyMap())
    val subtaskCounts: StateFlow<Map<String, Pair<Int, Int>>> = _subtaskCounts.asStateFlow()

    val habitStreaks = repository.observeHabitStreaks()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    private val _expandedTasks = MutableStateFlow<Set<String>>(emptySet())
    val expandedTasks: StateFlow<Set<String>> = _expandedTasks.asStateFlow()

    private val past10Dates = (1..10).map { i ->
        val cal = java.util.Calendar.getInstance()
        cal.add(java.util.Calendar.DAY_OF_YEAR, -i)
        java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(cal.time)
    }

    val pastTasks: StateFlow<Map<String, List<Task>>> = repository.getTasksForDates(past10Dates)
        .map { tasks: List<Task> -> tasks.groupBy { it.createdDate } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())

    /**
     * Fetch tasks for any date — exact mirror of what home screen shows for that date.
     * For today, prefer the [todayTasks] StateFlow (already in memory).
     * For other dates, queries the repository with full rollover + recurring resolution.
     */
    suspend fun fetchTasksForDate(date: String): List<Task> {
        val today = TaskRepository.todayString()
        return if (date == today) {
            todayTasks.value
        } else {
            repository.getTasksForDateWithRecurrence(date)
        }
    }

    /**
     * Fetch ALL tasks whose createdDate falls within [startDate, endDate] from local Room DB.
     * Used by the get_tasks_range AI tool — zero Firestore reads.
     */
    suspend fun allTasksForRange(startDate: String, endDate: String): List<Task> {
        return repository.getTasksBetweenDates(startDate, endDate)
    }

    // Search
    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class, kotlinx.coroutines.FlowPreview::class)
    val searchResults: StateFlow<List<Task>> = _searchQuery
        .debounce(300)
        .distinctUntilChanged()
        .flatMapLatest { query ->
            if (query.isBlank()) flowOf(emptyList())
            else repository.searchTasks(query)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun setSearchQuery(query: String) {
        _searchQuery.value = query
    }

    private val _selectedDate = MutableStateFlow<String?>(null)

    // Calendar selected-date tasks: uses virtual expansion to show recurring instances
    private val _selectedDateTasks = MutableStateFlow<List<Task>>(emptyList())
    val selectedDateTasks: StateFlow<List<Task>> = _selectedDateTasks.asStateFlow()

    // ══════════════════════════════════════════════════════════════
    // GOOGLE CALENDAR-STYLE DATA ARCHITECTURE
    // • Plain HashMap cache (non-reactive = zero Compose overhead)
    // • Each pager page loads its own data via suspend function
    // • No shared state between pages = no cascade recomposition
    // ══════════════════════════════════════════════════════════════

    @androidx.compose.runtime.Immutable
    data class MonthData(
        val heatMap: Map<Int, Pair<Int, Int>>,
        val tasksByDay: Map<Int, List<Task>>
    )


    // Limit retained task data even after a long session browsing the calendar.
    private val _monthCache = object : LinkedHashMap<String, MonthData>(4, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, MonthData>?) = size > 4
    }
    private val _dateTaskCache = object : LinkedHashMap<String, List<Task>>(10, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<Task>>?) = size > 10
    }

    // Refresh tick — increments on every cache invalidation.
    // Used as produceState key so pager pages re-load after mutations/sync.
    private val _calendarRefreshTick = MutableStateFlow(0)
    val calendarRefreshTick: StateFlow<Int> = _calendarRefreshTick.asStateFlow()

    /**
     * Synchronous cache lookup. Called during composition for instant initial value.
     * Returns null if not cached (page will then load async).
     */
    fun getCachedMonthData(key: String): MonthData? = _monthCache[key]

    /**
     * Suspend function — called from each page's produceState.
     * Checks cache first (instant), then loads from DB if needed.
     * Each page calls this independently — no shared reactive state.
     */
    suspend fun loadMonthDataSuspend(year: Int, month: Int): MonthData {
        val key = "$year-$month"
        _monthCache[key]?.let {
            android.util.Log.d("CAL_PERF", "loadMonthDataSuspend($key) → CACHE HIT")
            return it
        }
        android.util.Log.d("CAL_PERF", "loadMonthDataSuspend($key) → CACHE MISS → loading...")
        val startTime = System.currentTimeMillis()
        // Fix #3: Combined method — 4 queries instead of 22+
        val (heatMap, tasksByDay) = repository.getMonthDataCombined(year, month)
        val elapsed = System.currentTimeMillis() - startTime
        android.util.Log.d("CAL_PERF", "loadMonthDataSuspend($key) → DB DONE in ${elapsed}ms | ${tasksByDay.values.sumOf { it.size }} tasks")
        val data = MonthData(heatMap, tasksByDay)
        _monthCache[key] = data
        return data
    }

    fun selectDate(date: String?) {
        _selectedDate.value = date
        if (date != null) {
            // L1: per-date cache
            val cached = _dateTaskCache[date]
            if (cached != null) {
                _selectedDateTasks.value = cached
                return
            }
            // L2: extract from month cache (instant — no DB query needed)
            val monthTasks = extractTasksFromMonthCache(date)
            if (monthTasks != null) {
                _dateTaskCache[date] = monthTasks
                _selectedDateTasks.value = monthTasks
                return
            }
            // L3: fall back to DB query
            viewModelScope.launch {
                val tasks = repository.getTasksForDateWithRecurrence(date)
                _dateTaskCache[date] = tasks
                if (_selectedDate.value == date) _selectedDateTasks.value = tasks
            }
        } else {
            _selectedDateTasks.value = emptyList()
        }
    }

    /**
     * Extract tasks for a specific date from the month cache.
     * Returns sorted task list or null if the month isn't cached.
     */
    private fun extractTasksFromMonthCache(date: String): List<Task>? {
        try {
            val sdf = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US)
            val parsed = sdf.parse(date) ?: return null
            val cal = java.util.Calendar.getInstance().apply { time = parsed }
            val year = cal.get(java.util.Calendar.YEAR)
            val month = cal.get(java.util.Calendar.MONTH)
            val day = cal.get(java.util.Calendar.DAY_OF_MONTH)
            val key = "$year-$month"
            val monthData = _monthCache[key] ?: return null
            val tasks = monthData.tasksByDay[day] ?: emptyList()
            return tasks.sortedWith(
                compareBy<Task> { it.isCompleted }
                    .thenByDescending { it.priority }
                    .thenByDescending { it.createdTimestamp }
            )
        } catch (_: Exception) {
            return null
        }
    }

    /** Re-query calendar data after a mutation (toggle, delete, add) */
    fun refreshCalendarDate() {
        val date = _selectedDate.value ?: return
        android.util.Log.d("CAL_PERF", "refreshCalendarDate($date) → invalidating affected caches")
        _dateTaskCache.remove(date)
        // Invalidate only the affected month (not ALL months)
        try {
            val sdf = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US)
            val parsed = sdf.parse(date)
            if (parsed != null) {
                val cal = java.util.Calendar.getInstance().apply { time = parsed }
                val y = cal.get(java.util.Calendar.YEAR)
                val m = cal.get(java.util.Calendar.MONTH)
                _monthCache.remove("$y-$m")
                android.util.Log.d("CAL_PERF", "refreshCalendarDate → invalidated month $y-$m")
            }
        } catch (_: Exception) {
            _monthCache.clear() // fallback: clear all on parse error
        }
        // Increment tick to force produceState re-run in visible pages
        _calendarRefreshTick.value++
        viewModelScope.launch {
            val tasks = repository.getTasksForDateWithRecurrence(date)
            _dateTaskCache[date] = tasks
            _selectedDateTasks.value = tasks
        }
    }

    init {
        viewModelScope.launch {
            com.theblankstate.preamble.auth.AuthManager.currentUser
                .map { it?.uid }.distinctUntilChanged().collect {
                    selectDate(null)
                    invalidateAllCalendarCaches()
                }
        }
        // Auto-escalate priority for old rollover tasks on startup
        viewModelScope.launch {
            repository.escalateRolloverPriorities()
        }

        // Subtask count tracking
        viewModelScope.launch {
            todayTasks.flatMapLatest { tasks ->
                val parentIds = tasks.map { it.id }
                android.util.Log.d("TaskSync", "Subtask tracking: todayTasks emitted ${tasks.size} tasks. Parent IDs: $parentIds")
                if (parentIds.isEmpty()) kotlinx.coroutines.flow.flowOf(emptyMap())
                else repository.observeSubtaskStats(parentIds)
            }.collect { stats ->
                android.util.Log.d("TaskSync", "Subtask tracking: received new stats -> $stats")
                _subtaskCounts.value = stats
            }
        }

        // Reactively update selectedDateTasks when today's tasks change in the DB.
        // This ensures isSyncing flag changes (from WorkManager) propagate to CalendarScreen
        // without requiring a manual refresh or app restart.
        // Also invalidates calendar cache when task count OR content changes
        // (handles notification quick-add AND AI parsing updates).
        viewModelScope.launch {
            var prevCount = -1
            var prevContentFingerprint = ""
            _allTodayTasks.collect { freshTodayTasks ->
                if (_selectedDate.value == today) {
                    _selectedDateTasks.value = freshTodayTasks
                }
                // Build a lightweight fingerprint of task content that AI parsing changes:
                // title, date, deadlineTime, isSyncing. When AI refines a task, at least
                // one of these will change (title gets refined, date/time may be set,
                // isSyncing flips false). This is O(n) string concat — negligible for
                // typical daily task counts (5-30 tasks).
                val contentFingerprint = freshTodayTasks.joinToString("|") {
                    "${it.id}:${it.title}:${it.createdDate}:${it.deadlineTime}:${it.isSyncing}"
                }
                val contentChanged = prevContentFingerprint.isNotEmpty() &&
                    contentFingerprint != prevContentFingerprint
                // When task count changes (e.g. notification quick-add) OR task content
                // changes (e.g. AI parsing refines title/date/time), invalidate calendar
                if (prevCount >= 0 && (freshTodayTasks.size != prevCount || contentChanged)) {
                    invalidateAllCalendarCaches()
                }
                prevCount = freshTodayTasks.size
                prevContentFingerprint = contentFingerprint
            }
        }

        // Invalidate calendar caches when Google sync completes (background or foreground).
        // This handles: first-launch population, background WorkManager sync, notification quick-add.
        viewModelScope.launch {
            var prevCalTime = GoogleCalendarManager.lastSyncTime.value
            var prevTaskTime = GoogleTasksManager.lastSyncTime.value
            GoogleCalendarManager.lastSyncTime.collect { newTime ->
                if (newTime > prevCalTime && prevCalTime > 0L) {
                    android.util.Log.d("CAL_PERF", "Calendar sync detected (${newTime - prevCalTime}ms delta) → invalidating caches")
                    invalidateAllCalendarCaches()
                }
                prevCalTime = newTime
            }
        }
        viewModelScope.launch {
            var prevTaskTime = GoogleTasksManager.lastSyncTime.value
            GoogleTasksManager.lastSyncTime.collect { newTime ->
                if (newTime > prevTaskTime && prevTaskTime > 0L) {
                    android.util.Log.d("CAL_PERF", "Tasks sync detected (${newTime - prevTaskTime}ms delta) → invalidating caches")
                    invalidateAllCalendarCaches()
                }
                prevTaskTime = newTime
            }
        }

    }

    // ── Pull-to-refresh Google sync ──
    private val _isRefreshing = MutableStateFlow(false)
    val isRefreshing: StateFlow<Boolean> = _isRefreshing.asStateFlow()

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val isBackgroundDeleting: StateFlow<Boolean> = androidx.work.WorkManager.getInstance(appContext)
        .getWorkInfosByTagFlow("background_deletion")
        .map { infos -> infos.any { !it.state.isFinished } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    fun syncGoogleData() {
        viewModelScope.launch {
            _isRefreshing.value = true
            // Also refresh admin tasks (broadcasts) on pull-to-refresh
            refreshAdminTasks()
            try {
                val app = appContext.applicationContext as com.theblankstate.preamble.PreambleApplication
                val summary = GoogleSyncCoordinator.syncLinkedData(
                    context = appContext,
                    forceFull = false,
                    isManual = true,
                    isBackground = false,
                    reason = "pull_to_refresh"
                )

                // If neither Google service is linked, sync with Firebase instead
                if (!GoogleTasksManager.isLinked.value && !GoogleCalendarManager.isLinked.value) {
                    app.repository.forceSyncFirebase()
                }

                // Invalidate calendar cache so new synced data shows immediately
                if (summary.performedAnySync) {
                    invalidateAllCalendarCaches()
                }
            } catch (e: Throwable) {
                android.util.Log.e("TaskViewModel", "Pull-to-refresh sync failed", e)
            } finally {
                _isRefreshing.value = false
            }
        }
    }

    fun addTask(
        title: String,
        date: String? = null,
        deadlineTime: String? = null,
        syncToGoogle: Boolean = false,
        syncToCalendar: Boolean = false,
        priority: Int = 0,
        description: String? = null,
        tags: String? = null,
        subtasks: List<String> = emptyList(),
        isHabit: Boolean = false,
        isEvent: Boolean = false,
        eventIcon: String? = null,
        eventColor: String? = null,
        assignedToFriends: List<Friend> = emptyList()
    ) {
        val normalizedTitle = TaskInputValidator.normalizeTitle(title)
        val normalizedDescription = TaskInputValidator.normalizeDescription(description)
        if (!TaskInputValidator.isValidTitle(normalizedTitle) || !TaskInputValidator.isValidDescription(normalizedDescription)) return
        viewModelScope.launch {
            val taskDate = date ?: TaskRepository.todayString()
            val now = System.currentTimeMillis()
            val finalTask: com.theblankstate.preamble.data.Task
            if (assignedToFriends.isNotEmpty()) {
                val adminUid = com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.uid
                val adminProfile = com.theblankstate.preamble.data.UserProfileStore.load(appContext)
                val adminName = adminProfile.name ?: "Anonymous User"
                val adminPhotoUrl = adminProfile.photoUrl
                if (adminUid != null) {
                    val subtaskObjects = subtasks.map { com.theblankstate.preamble.data.Subtask(title = it) }
                    val subtasksJsonStr = if (subtaskObjects.isNotEmpty()) com.google.gson.Gson().toJson(subtaskObjects) else null

                    val collabTask = com.theblankstate.preamble.data.Task(
                        title = normalizedTitle,
                        createdDate = taskDate,
                        deadlineTime = deadlineTime,
                        createdTimestamp = now,
                        updatedTimestamp = now,
                        priority = priority,
                        description = normalizedDescription,
                        tags = tags,
                        isEvent = isEvent,
                        eventIcon = eventIcon,
                        eventColor = eventColor,
                        collabAdminUid = adminUid,
                        collabAdminName = adminName,
                        collabAssigneesJson = com.google.gson.Gson().toJson(assignedToFriends.map {
                            com.theblankstate.preamble.data.CollabAssigneeStatus(
                                uid = it.uid,
                                name = it.name,
                                photoUrl = it.photoUrl,
                                isCompleted = false,
                                completedTimestamp = null,
                                assignedTimestamp = now
                            )
                        }),
                        assignedByUid = adminUid,
                        assignedByName = adminName,
                        assignedToUid = assignedToFriends.firstOrNull()?.uid,
                        assignedToName = assignedToFriends.firstOrNull()?.name,
                        assignmentStatus = "pending",
                        subtasksJson = subtasksJsonStr
                    )

                    repository.insertTask(collabTask)
                    finalTask = collabTask

                    if (subtasks.isNotEmpty()) {
                        repository.addSubtasks(finalTask.id, subtasks)
                    }

                    viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
                        // The admin's own local copy was already saved above (Requirements 6.2, 6.7);
                        // the canonical-document write runs asynchronously here without blocking it.
                        val result = try {
                            com.theblankstate.preamble.repository.WorkspaceRepository().assignTaskToMultiple(
                                assignees = assignedToFriends,
                                task = finalTask,
                                adminName = adminName,
                                adminPhotoUrl = adminPhotoUrl
                            )
                        } catch (e: Exception) {
                            android.util.Log.e("TaskViewModel", "Error pushing collaborative task to Firestore", e)
                            Result.failure(e)
                        }
                        // On canonical-create failure: retain the local copy (do NOT roll back) and
                        // surface a message that the collaborative assignment could not be completed
                        // (Requirement 6.8).
                        if (result.isFailure) {
                            android.util.Log.e(
                                "TaskViewModel",
                                "Collaborative assignment failed; retaining local copy",
                                result.exceptionOrNull()
                            )
                            _snackbarEvent.tryEmit(
                                SnackbarEvent(message = appContext.getString(R.string.social_err_share_task_saved))
                            )
                        }
                    }
                } else {
                    finalTask = repository.addTask(normalizedTitle, date, deadlineTime, priority, normalizedDescription, tags, isEvent = isEvent, eventIcon = eventIcon, eventColor = eventColor)
                        ?: return@launch
                    if (subtasks.isNotEmpty()) {
                        repository.addSubtasks(finalTask.id, subtasks)
                    }
                }
            } else if (syncToCalendar && PremiumGate.googleSyncAllowed && GoogleCalendarManager.isLinked.value) {
                val tempId = java.util.UUID.randomUUID().toString()
                val task = com.theblankstate.preamble.data.Task(
                    id = tempId,
                    title = normalizedTitle,
                    createdDate = taskDate,
                    deadlineTime = deadlineTime,
                    createdTimestamp = now,
                    updatedTimestamp = now,
                    source = "google_calendar",
                    isSyncing = true,
                    priority = priority,
                    description = normalizedDescription,
                    tags = tags,
                    googleCalendarId = "primary",
                    isEvent = isEvent,
                    eventIcon = eventIcon,
                    eventColor = eventColor
                )
                repository.insertTask(task)
                finalTask = task
                if (!tags.isNullOrBlank()) repository.saveTagOverride(task.id, tags)
                
                val mutation = com.theblankstate.preamble.data.SyncMutation(
                    taskId = tempId,
                    provider = "GOOGLE_CALENDAR",
                    actionType = "CREATE",
                    payloadJson = com.google.gson.Gson().toJson(task)
                )
                syncMutationDao.insert(mutation)
                com.theblankstate.preamble.sync.GoogleSyncQueueWorker.enqueue(appContext)
                
            } else if (syncToGoogle && PremiumGate.googleSyncAllowed && GoogleTasksManager.isLinked.value) {
                val tempId = java.util.UUID.randomUUID().toString()
                val task = com.theblankstate.preamble.data.Task(
                    id = tempId,
                    title = normalizedTitle,
                    createdDate = taskDate,
                    deadlineTime = deadlineTime,
                    createdTimestamp = now,
                    updatedTimestamp = now,
                    source = "google_tasks",
                    isSyncing = true,
                    priority = priority,
                    description = normalizedDescription,
                    tags = tags,
                    isEvent = isEvent,
                    eventIcon = eventIcon,
                    eventColor = eventColor
                )
                repository.insertTask(task)
                finalTask = task
                if (!tags.isNullOrBlank()) repository.saveTagOverride(task.id, tags)

                val mutation = com.theblankstate.preamble.data.SyncMutation(
                    taskId = tempId,
                    provider = "GOOGLE_TASKS",
                    actionType = "CREATE",
                    payloadJson = com.google.gson.Gson().toJson(task)
                )
                syncMutationDao.insert(mutation)
                com.theblankstate.preamble.sync.GoogleSyncQueueWorker.enqueue(appContext)

            } else {
                finalTask = repository.addTask(normalizedTitle, date, deadlineTime, priority, normalizedDescription, tags, isEvent = isEvent, eventIcon = eventIcon, eventColor = eventColor)
                    ?: return@launch
                if (subtasks.isNotEmpty()) {
                    repository.addSubtasks(finalTask.id, subtasks)
                }
            }
            if (subtasks.isNotEmpty()) {
                // Optimistic UI insert to bypass the 5-15ms flow observation delay!
                _subtaskCounts.update { current ->
                    current + (finalTask.id to Pair(0, subtasks.size))
                }
            }
            // Auto-set default reminder for new tasks without existing reminders
            val taskWithReminder = if (finalTask.remindersJson == null) {
                val defaultReminder = if (deadlineTime != null) {
                    // Tasks with deadline: 10-min-before reminder
                    com.theblankstate.preamble.data.Reminder.DEFAULT
                } else {
                    // All-day tasks (no deadline): 9 AM morning reminder on task date
                    val taskDate = finalTask.createdDate
                    com.theblankstate.preamble.data.Reminder.defaultAllDay(taskDate)
                }
                if (defaultReminder != null) {
                    val updated = finalTask.copy(remindersJson = com.theblankstate.preamble.data.Reminder.toJson(listOf(defaultReminder)))
                    repository.updateTask(updated)
                    updated
                } else finalTask
            } else finalTask
            scheduleOrCancelAlarm(taskWithReminder)
            if (isHabit) {
                repository.toggleHabit(finalTask.id, true)
            }
            invalidateCalendarForDate(taskDate)

            // PostHog: Task create event track karo
            AnalyticsManager.trackTaskCreated(
                category = tags ?: "uncategorized",
                isPriority = priority > 0,
                hasDeadline = deadlineTime != null,
                isRecurring = false
            )
        }
    }

    /**
     * Save a raw task immediately (isSyncing=true) and schedule AiParsingWorker
     * to refine it in the background. Used when user presses save before AI finishes.
     * @param userOverrides comma-separated field names the user explicitly set (e.g. "priority,date,tags")
     */
    fun addTaskWithPendingAiParse(
        rawText: String,
        date: String? = null,
        deadlineTime: String? = null,
        syncToGoogle: Boolean = false,
        syncToCalendar: Boolean = false,
        priority: Int = 0,
        description: String? = null,
        tags: String? = null,
        subtasks: List<String> = emptyList(),
        isHabit: Boolean = false,
        isEvent: Boolean = false,
        eventIcon: String? = null,
        eventColor: String? = null,
        recurrenceType: String? = null,
        recurrenceInterval: Int = 1,
        recurrenceDays: String? = null,
        recurrenceEndDate: String? = null,
        userOverrides: String = "",
        assignedToFriends: List<Friend> = emptyList()
    ) {
        val normalizedTitle = TaskInputValidator.normalizeTitle(rawText)
        if (!TaskInputValidator.isValidTitle(normalizedTitle)) return
        viewModelScope.launch {
            val taskDate = date ?: TaskRepository.todayString()
            val now = System.currentTimeMillis()
            val validRecurrence = recurrenceType?.takeIf {
                it in listOf("daily", "weekly", "monthly", "yearly", "rollover")
            }
            val adminUid = com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.uid
            val adminName = com.theblankstate.preamble.data.UserProfileStore.load(appContext).name ?: "Anonymous User"

            val isCollaborative = assignedToFriends.isNotEmpty() && adminUid != null
            // Stamp the initial Send_Status from the pure machine: `parsing` when online (the
            // chained CollaborativeSendWorker will send after the AI_Parse_Phase), `queued`
            // when offline/slow (it stays in the durable queue until connectivity returns).
            // (Req 23.2, 24.2)
            val initialSendStatus = if (isCollaborative) {
                com.theblankstate.preamble.collab.CollaborativeSend.initial(
                    connectivity = connectivityProbe.current(),
                    parsePending = true
                ).name.lowercase()
            } else {
                null
            }

            val task = if (isCollaborative) {
                com.theblankstate.preamble.data.Task(
                    title = normalizedTitle,
                    createdDate = taskDate,
                    deadlineTime = deadlineTime,
                    createdTimestamp = now,
                    updatedTimestamp = now,
                    priority = priority,
                    description = description,
                    tags = tags,
                    recurrenceType = validRecurrence,
                    recurrenceInterval = if (validRecurrence != null && validRecurrence != "rollover") recurrenceInterval else null,
                    recurrenceDays = if (validRecurrence != null && validRecurrence != "rollover") recurrenceDays else null,
                    recurrenceEndDate = recurrenceEndDate,
                    isHabit = isHabit,
                    isEvent = isEvent,
                    eventIcon = eventIcon,
                    eventColor = eventColor,
                    isSyncing = true,  // Mark as pending AI refinement
                    collabAdminUid = adminUid,
                    collabAdminName = adminName,
                    collabAssigneesJson = com.google.gson.Gson().toJson(assignedToFriends.map {
                        com.theblankstate.preamble.data.CollabAssigneeStatus(
                            uid = it.uid,
                            name = it.name,
                            photoUrl = it.photoUrl,
                            isCompleted = false,
                            completedTimestamp = null,
                            assignedTimestamp = now
                        )
                    }),
                    assignedByUid = adminUid,
                    assignedByName = adminName,
                    assignedToUid = assignedToFriends.firstOrNull()?.uid,
                    assignedToName = assignedToFriends.firstOrNull()?.name,
                    assignmentStatus = "pending",
                    collabSendStatus = initialSendStatus
                )
            } else {
                com.theblankstate.preamble.data.Task(
                    title = normalizedTitle,
                    createdDate = taskDate,
                    deadlineTime = deadlineTime,
                    createdTimestamp = now,
                    updatedTimestamp = now,
                    priority = priority,
                    description = description,
                    tags = tags,
                    recurrenceType = validRecurrence,
                    recurrenceInterval = if (validRecurrence != null && validRecurrence != "rollover") recurrenceInterval else null,
                    recurrenceDays = if (validRecurrence != null && validRecurrence != "rollover") recurrenceDays else null,
                    recurrenceEndDate = recurrenceEndDate,
                    isHabit = isHabit,
                    isEvent = isEvent,
                    eventIcon = eventIcon,
                    eventColor = eventColor,
                    isSyncing = true  // Mark as pending AI refinement
                )
            }
            repository.insertTask(task)
            if (!tags.isNullOrBlank()) {
                repository.saveTagOverride(task.id, tags)
            }
            if (subtasks.isNotEmpty()) {
                repository.addSubtasks(task.id, subtasks)
                _subtaskCounts.update { current ->
                    current + (task.id to Pair(0, subtasks.size))
                }
            }

            // Schedule AiParsingWorker to refine the task in the background
            val data = androidx.work.Data.Builder()
                .putString("taskId", task.id)
                .putString("rawText", rawText)
                .putString("userOverrides", userOverrides)
                .build()
            val parseConstraints = androidx.work.Constraints.Builder()
                .setRequiredNetworkType(androidx.work.NetworkType.CONNECTED)
                .build()
            val req = androidx.work.OneTimeWorkRequestBuilder<com.theblankstate.preamble.ai.AiParsingWorker>()
                .setInputData(data)
                .setBackoffCriteria(
                    androidx.work.BackoffPolicy.EXPONENTIAL,
                    30_000L,
                    java.util.concurrent.TimeUnit.MILLISECONDS
                )
                .setConstraints(parseConstraints)
                .build()
            if (isCollaborative) {
                // Durable parse→send chain (Req 23.7, 24.3, 24.8): the send is its own
                // retained WorkManager step that runs after the parse step completes,
                // regardless of parse outcome, and waits in the persisted queue until
                // connectivity returns. REPLACE keeps a single send chain per task.
                val sendData = androidx.work.Data.Builder()
                    .putString("taskId", task.id)
                    .build()
                val sendReq = androidx.work.OneTimeWorkRequestBuilder<com.theblankstate.preamble.ai.CollaborativeSendWorker>()
                    .setInputData(sendData)
                    .setBackoffCriteria(
                        androidx.work.BackoffPolicy.EXPONENTIAL,
                        30_000L,
                        java.util.concurrent.TimeUnit.MILLISECONDS
                    )
                    .setConstraints(
                        androidx.work.Constraints.Builder()
                            .setRequiredNetworkType(androidx.work.NetworkType.CONNECTED)
                            .build()
                    )
                    .build()
                androidx.work.WorkManager.getInstance(appContext)
                    .beginUniqueWork(
                        com.theblankstate.preamble.ai.CollaborativeSendWorker.sendWorkName(task.id),
                        androidx.work.ExistingWorkPolicy.REPLACE,
                        req
                    )
                    .then(sendReq)
                    .enqueue()
                android.util.Log.d("TaskViewModel", "Scheduled parse→send chain for collaborative task ${task.id}")
            } else {
                // Non-collaborative path: a single parse work, no send link.
                androidx.work.WorkManager.getInstance(appContext).enqueue(req)
                android.util.Log.d("TaskViewModel", "Scheduled AiParsingWorker for early-saved task ${task.id}")
            }

            if (isHabit) {
                repository.toggleHabit(task.id, true)
            }
            if (validRecurrence != null) {
                triggerRecurrenceGeneration()
            }
            invalidateCalendarForDate(taskDate)

            AnalyticsManager.trackTaskCreated(
                category = tags ?: "uncategorized",
                isPriority = priority > 0,
                hasDeadline = deadlineTime != null,
                isRecurring = validRecurrence != null
            )
        }
    }

    // ── Snackbar / Undo Delete support ──
    private val _snackbarEvent = MutableSharedFlow<SnackbarEvent>(extraBufferCapacity = 1)
    val snackbarEvent = _snackbarEvent.asSharedFlow()

    sealed class CelebrationEvent {
        object Standard : CelebrationEvent()
        data class Milestone(val count: Int) : CelebrationEvent()
        data class PerfectDay(val tasks: Int) : CelebrationEvent()
    }

    private val _celebrationEvent = MutableSharedFlow<CelebrationEvent>(extraBufferCapacity = 2)
    val celebrationEvent = _celebrationEvent.asSharedFlow()

    private var pendingDeleteJob: Job? = null
    private var pendingDeleteTask: Task? = null

    data class SnackbarEvent(val message: String, val actionLabel: String? = null, val onAction: (() -> Unit)? = null)

    private fun emitCelebrationEvent(completedId: String) {
        try {
            val prefs = appContext.getSharedPreferences("preamble_prefs", android.content.Context.MODE_PRIVATE)
            val next = prefs.getInt("celebration_total_count", 0) + 1
            prefs.edit().putInt("celebration_total_count", next).apply()

            // Use the unfiltered tasks. The Room update may arrive before or after this event.
            val tasks = _allTodayTasks.value.filterNot { it.isInfoOnly }
            val finishedToday = tasks.any { it.id == completedId } &&
                tasks.all { it.isCompleted || it.id == completedId }
            val event = when {
                finishedToday -> CelebrationEvent.PerfectDay(tasks.size)
                next % 10 == 0 -> CelebrationEvent.Milestone(next)
                else -> CelebrationEvent.Standard
            }
            _celebrationEvent.tryEmit(event)
        } catch (_: Exception) {
            _celebrationEvent.tryEmit(CelebrationEvent.Standard)
        }
    }

    fun toggleTask(task: Task) {
        viewModelScope.launch {
            // Optimistic: toggle locally FIRST
            repository.toggleTask(task)
            refreshCalendarDate()

            val newCompleted = !task.isCompleted

            // PostHog: Task complete/uncomplete track karo
            if (newCompleted) {
                val daysOld = try {
                    val sdf = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US)
                    val created = sdf.parse(task.createdDate)
                    if (created != null) ((System.currentTimeMillis() - created.time) / 86400000).toInt() else 0
                } catch (_: Exception) { 0 }
                AnalyticsManager.trackTaskCompleted(taskId = task.id, daysOld = daysOld)

                emitCelebrationEvent(task.id)
            }

            // Cancel or reschedule alarms based on new completion state
            if (newCompleted) {
                com.theblankstate.preamble.notification.TaskAlarmManager.cancelAllReminders(appContext, task.id)
            } else {
                // Un-completing: reschedule reminders
                val updatedTask = repository.getTaskById(task.id)
                if (updatedTask != null) scheduleOrCancelAlarm(updatedTask)
            }
            if (PremiumGate.googleSyncAllowed && task.source == "google_tasks" && task.id.startsWith("gtask_")) {
                repository.getTaskById(task.id)?.let {
                    repository.updateTask(it.copy(isSyncing = true))
                }
                val mutation = com.theblankstate.preamble.data.SyncMutation(
                    taskId = task.id,
                    provider = "GOOGLE_TASKS",
                    actionType = "TOGGLE_COMPLETE",
                    payloadJson = ""
                )
                syncMutationDao.insert(mutation)
                com.theblankstate.preamble.sync.GoogleSyncQueueWorker.enqueue(appContext)
            }
            if (PremiumGate.googleSyncAllowed && task.source == "google_calendar" && task.id.startsWith("gcal_")) {
                repository.getTaskById(task.id)?.let {
                    repository.updateTask(it.copy(isSyncing = true))
                }
                val mutation = com.theblankstate.preamble.data.SyncMutation(
                    taskId = task.id,
                    provider = "GOOGLE_CALENDAR",
                    actionType = "TOGGLE_COMPLETE",
                    payloadJson = ""
                )
                syncMutationDao.insert(mutation)
                com.theblankstate.preamble.sync.GoogleSyncQueueWorker.enqueue(appContext)
            }
        }
    }

    fun toggleHabit(task: com.theblankstate.preamble.data.Task) {
        viewModelScope.launch {
            repository.toggleHabit(task.id, !task.isHabit)
        }
    }

    fun deleteTask(task: Task) {
        // Cancel any previous pending delete
        pendingDeleteJob?.cancel()
        pendingDeleteTask?.let { previousTask ->
            // Commit the previous pending delete immediately
            commitDelete(previousTask)
        }

        viewModelScope.launch {
            // Cancel all reminder alarms for this task
            com.theblankstate.preamble.notification.TaskAlarmManager.cancelAllReminders(
                appContext, task.id
            )
            // Mark as deleted BEFORE any sync can re-insert it
            repository.markAsDeleted(task.id)
            
            // Delete locally first for Optimistic UI
            repository.deleteTask(task)
            invalidateCalendarForDate(task.createdDate)

            // PostHog: Task delete event track karo
            AnalyticsManager.trackTaskDeleted(taskId = task.id)

            // Store for undo
            pendingDeleteTask = task

            // Show snackbar with undo
            _snackbarEvent.tryEmit(SnackbarEvent(
                message = appContext.getString(R.string.misc_task_deleted),
                actionLabel = appContext.getString(R.string.misc_undo),
                onAction = { undoDelete() }
            ))

            // Delayed commit: actually fire network deletion after 4 seconds
            pendingDeleteJob = launch {
                delay(4000)
                commitDelete(task)
                pendingDeleteTask = null
            }
        }
    }

    private fun commitDelete(task: Task) {
        viewModelScope.launch {
            if (task.collabAdminUid != null) {
                val workspaceRepository = com.theblankstate.preamble.repository.WorkspaceRepository()
                val myUid = com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.uid
                val result = if (myUid == task.collabAdminUid) {
                    workspaceRepository.deleteCollabTaskForAll(task.id, task.collabAssignees)
                } else {
                    workspaceRepository.leaveCollaborativeTask(task.id)
                }
                result.onFailure { error ->
                    android.util.Log.e("TaskViewModel", "Failed to finalize collaborative task deletion", error)
                }
            }
            val taskJson = com.google.gson.Gson().toJson(task)
            if (task.source == "google_tasks" && task.id.startsWith("gtask_")) {
                val mutation = com.theblankstate.preamble.data.SyncMutation(
                    taskId = task.id,
                    provider = "GOOGLE_TASKS",
                    actionType = "DELETE",
                    payloadJson = taskJson
                )
                syncMutationDao.insert(mutation)
                com.theblankstate.preamble.sync.GoogleSyncQueueWorker.enqueue(appContext)
            }
            if (task.source == "google_calendar" && task.id.startsWith("gcal_")) {
                val mutation = com.theblankstate.preamble.data.SyncMutation(
                    taskId = task.id,
                    provider = "GOOGLE_CALENDAR",
                    actionType = "DELETE",
                    payloadJson = taskJson
                )
                syncMutationDao.insert(mutation)
                com.theblankstate.preamble.sync.GoogleSyncQueueWorker.enqueue(appContext)
            }

            // Clear the deleted marker after a delay (sync window)
            launch {
                kotlinx.coroutines.delay(30_000)
                repository.clearDeletedId(task.id)
            }
        }
    }

    fun deleteAllRecurrences(task: Task) {
        viewModelScope.launch {
            // Find the template: if this task IS the template, use it; otherwise find by recurrenceParentId
            val templateId = if (task.isRecurrenceTemplate) task.id else task.recurrenceParentId
            if (templateId == null) {
                // Not a recurring task, just delete normally
                deleteTask(task)
                return@launch
            }

            // Get all instances of this recurring task
            val instances = repository.getInstancesForTemplate(templateId)
            val template = repository.getTaskById(templateId)

            // Delete all instances
            for (instance in instances) {
                com.theblankstate.preamble.notification.TaskAlarmManager.cancelAllReminders(appContext, instance.id)
                repository.markAsDeleted(instance.id)
                repository.deleteTask(instance)
                commitDelete(instance)
            }

            // Delete the template itself
            if (template != null) {
                com.theblankstate.preamble.notification.TaskAlarmManager.cancelAllReminders(appContext, template.id)
                repository.markAsDeleted(template.id)
                repository.deleteTask(template)
                commitDelete(template)
            }

            // Invalidate calendar for the task's date so calendar updates immediately
            val dateToInvalidate = task.createdDate
            invalidateCalendarForDate(dateToInvalidate)

            _snackbarEvent.tryEmit(SnackbarEvent(
                message = appContext.getString(R.string.misc_recurrences_deleted),
                actionLabel = null,
                onAction = {}
            ))
        }
    }

    private fun undoDelete() {
        pendingDeleteJob?.cancel()
        pendingDeleteJob = null
        val task = pendingDeleteTask ?: return
        pendingDeleteTask = null
        viewModelScope.launch {
            repository.clearDeletedId(task.id)
            repository.insertTask(task)
            // Re-schedule alarm if it had one
            scheduleOrCancelAlarm(task)
        }
    }

    fun updateTask(task: Task, newTitle: String, newDate: String?, newDeadlineTime: String?, newPriority: Int = task.priority, newDescription: String? = task.description, newTags: String? = task.tags, newRecurrenceType: String? = task.recurrenceType, newRecurrenceInterval: Int = task.recurrenceInterval ?: 1, newRecurrenceDays: String? = task.recurrenceDays, newRecurrenceEndDate: String? = task.recurrenceEndDate, newIsEvent: Boolean = task.isEvent, newEventIcon: String? = task.eventIcon, newEventColor: String? = task.eventColor) {
        val normalizedTitle = TaskInputValidator.normalizeTitle(newTitle)
        val normalizedDescription = TaskInputValidator.normalizeDescription(newDescription)
        if (!TaskInputValidator.isValidTitle(normalizedTitle) || !TaskInputValidator.isValidDescription(normalizedDescription)) return
        viewModelScope.launch {
            // Cancel old alarm if task had a deadline
            if (task.deadlineTime != null) {
                com.theblankstate.preamble.notification.TaskAlarmManager.cancelAlarm(
                    appContext, task.id
                )
            }
            val updated = task.copy(
                title = normalizedTitle,
                createdDate = newDate ?: task.createdDate,
                deferredFromDate = task.deferredFrom(newDate, TaskRepository.todayString()),
                deadlineTime = newDeadlineTime,
                updatedTimestamp = System.currentTimeMillis(),
                priority = newPriority,
                description = normalizedDescription,
                tags = newTags,
                recurrenceType = newRecurrenceType,
                recurrenceInterval = if (newRecurrenceType != null) newRecurrenceInterval else null,
                recurrenceDays = if (newRecurrenceType != null) newRecurrenceDays else null,
                recurrenceEndDate = if (newRecurrenceType != null) newRecurrenceEndDate else null,
                isEvent = newIsEvent,
                eventIcon = newEventIcon,
                eventColor = newEventColor
            )
            // Optimistic: update locally FIRST
            repository.updateTask(updated)
            // Save tag override for Google-sourced tasks (persists across syncs + Firebase)
            if (task.source == "google_calendar" || task.source == "google_tasks") {
                repository.saveTagOverride(task.id, newTags)
            }
            scheduleOrCancelAlarm(updated)

            // Then sync to Google in background via WorkManager
            if (PremiumGate.googleSyncAllowed && task.source == "google_tasks" && task.id.startsWith("gtask_")) {
                repository.updateTask(updated.copy(isSyncing = true))
                val mutation = com.theblankstate.preamble.data.SyncMutation(
                    taskId = task.id,
                    provider = "GOOGLE_TASKS",
                    actionType = "UPDATE",
                    payloadJson = ""
                )
                syncMutationDao.insert(mutation)
                com.theblankstate.preamble.sync.GoogleSyncQueueWorker.enqueue(appContext)
            }
            if (PremiumGate.googleSyncAllowed && task.source == "google_calendar" && task.id.startsWith("gcal_")) {
                repository.updateTask(updated.copy(isSyncing = true))
                val mutation = com.theblankstate.preamble.data.SyncMutation(
                    taskId = task.id,
                    provider = "GOOGLE_CALENDAR",
                    actionType = "UPDATE",
                    payloadJson = ""
                )
                syncMutationDao.insert(mutation)
                com.theblankstate.preamble.sync.GoogleSyncQueueWorker.enqueue(appContext)
            }
        }
    }

    fun updateTaskPriority(task: Task, newPriority: Int) {
        viewModelScope.launch {
            val updated = task.copy(
                priority = newPriority,
                updatedTimestamp = System.currentTimeMillis()
            )
            repository.updateTask(updated)
        }
    }

    /**
     * Determines whether reminders should be scheduled. Paused/completed tasks get cancelled.
     * Active reminder alarms are calculated and scheduled via TaskAlarmManager.
     */
    private fun scheduleOrCancelAlarm(task: Task) {
        if (task.isAlarmPaused || task.isCompleted) {
            com.theblankstate.preamble.notification.TaskAlarmManager.cancelAllReminders(appContext, task.id)
            return
        }

        // If task has reminders in remindersJson, use multi-reminder system
        if (task.hasReminders) {
            com.theblankstate.preamble.notification.TaskAlarmManager.scheduleReminders(appContext, task)
            return
        }

        // Legacy fallback: single alarm from customAlarmTimeMs or deadlineTime
        val triggerMs = task.customAlarmTimeMs ?: run {
            if (task.deadlineTime == null) return@run null
            try {
                val sdf = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.getDefault())
                sdf.parse("${task.createdDate} ${task.deadlineTime}")?.time
            } catch (e: Exception) { null }
        }
        
        if (triggerMs != null && triggerMs > System.currentTimeMillis()) {
            com.theblankstate.preamble.notification.TaskAlarmManager.scheduleAlarm(appContext, task.id, task.title, triggerMs)
        } else {
            com.theblankstate.preamble.notification.TaskAlarmManager.cancelAllReminders(appContext, task.id)
        }
    }

    fun updateAlarmStatus(task: Task, newCustomAlarmTimeMs: Long?, isPaused: Boolean) {
        viewModelScope.launch {
            val updated = task.copy(
                customAlarmTimeMs = newCustomAlarmTimeMs,
                isAlarmPaused = isPaused,
                updatedTimestamp = System.currentTimeMillis()
            )
            repository.updateTask(updated)
            scheduleOrCancelAlarm(updated)
        }
    }

    /** Add a reminder to a task (max 5) */
    fun addReminder(task: Task, reminder: com.theblankstate.preamble.data.Reminder) {
        viewModelScope.launch {
            val current = task.localReminders.toMutableList()
            if (current.size >= com.theblankstate.preamble.data.Reminder.MAX_REMINDERS) return@launch
            current.add(reminder)
            val updated = task.copy(
                remindersJson = com.theblankstate.preamble.data.Reminder.toJson(current),
                updatedTimestamp = System.currentTimeMillis()
            )
            repository.updateTask(updated)
            scheduleOrCancelAlarm(updated)
        }
    }

    /** Remove a reminder by index */
    fun removeReminder(task: Task, index: Int) {
        viewModelScope.launch {
            val current = task.localReminders.toMutableList()
            if (index < 0 || index >= current.size) return@launch
            current.removeAt(index)
            val updated = task.copy(
                remindersJson = com.theblankstate.preamble.data.Reminder.toJson(current),
                updatedTimestamp = System.currentTimeMillis()
            )
            repository.updateTask(updated)
            scheduleOrCancelAlarm(updated)
        }
    }

    private fun updateNotification() {
        // Notification auto-updates via TaskNotificationService
    }

    fun addRecurringTask(
        title: String,
        date: String? = null,
        deadlineTime: String? = null,
        priority: Int = 0,
        description: String? = null,
        recurrenceType: String,
        recurrenceInterval: Int = 1,
        recurrenceDays: String? = null,
        recurrenceEndDate: String? = null,
        syncToCalendar: Boolean = false,
        tags: String? = null,
        subtasks: List<String> = emptyList(),
        isHabit: Boolean = false,
        isEvent: Boolean = false,
        eventIcon: String? = null,
        eventColor: String? = null
    ) {
        val normalizedTitle = TaskInputValidator.normalizeTitle(title)
        val normalizedDescription = TaskInputValidator.normalizeDescription(description)
        if (!TaskInputValidator.isValidTitle(normalizedTitle) || !TaskInputValidator.isValidDescription(normalizedDescription)) return
        viewModelScope.launch {
            val taskDate = date ?: TaskRepository.todayString()
            val now = System.currentTimeMillis()
            var createdTaskId: String? = null
            if (syncToCalendar && PremiumGate.googleSyncAllowed && GoogleCalendarManager.isLinked.value) {
                val tempId = java.util.UUID.randomUUID().toString()
                createdTaskId = tempId
                val task = com.theblankstate.preamble.data.Task(
                    id = tempId,
                    title = normalizedTitle,
                    createdDate = taskDate,
                    deadlineTime = deadlineTime,
                    createdTimestamp = now,
                    updatedTimestamp = now,
                    source = "google_calendar",
                    isSyncing = true,
                    priority = priority,
                    description = normalizedDescription,
                    tags = tags,
                    googleCalendarId = "primary",
                    recurrenceType = recurrenceType,
                    recurrenceInterval = recurrenceInterval,
                    recurrenceDays = recurrenceDays,
                    recurrenceEndDate = recurrenceEndDate,
                    isEvent = isEvent,
                    eventIcon = eventIcon,
                    eventColor = eventColor
                )
                repository.insertTask(task)
                if (!tags.isNullOrBlank()) repository.saveTagOverride(task.id, tags)

                val mutation = com.theblankstate.preamble.data.SyncMutation(
                    taskId = tempId,
                    provider = "GOOGLE_CALENDAR",
                    actionType = "CREATE",
                    payloadJson = com.google.gson.Gson().toJson(task)
                )
                syncMutationDao.insert(mutation)
                com.theblankstate.preamble.sync.GoogleSyncQueueWorker.enqueue(appContext)

            } else {
                val finalTask = repository.addRecurringTask(
                    normalizedTitle, date, deadlineTime, priority, normalizedDescription,
                    recurrenceType, recurrenceInterval, recurrenceDays, recurrenceEndDate,
                    tags = tags,
                    isEvent = isEvent,
                    eventIcon = eventIcon,
                    eventColor = eventColor
                )
                if (finalTask == null) return@launch
                createdTaskId = finalTask.id
                if (subtasks.isNotEmpty()) {
                    repository.addSubtasks(finalTask.id, subtasks)
                    // Optimistic update
                    _subtaskCounts.update { current ->
                        current + (finalTask.id to Pair(0, subtasks.size))
                    }
                }
            }
            if (isHabit && createdTaskId != null) {
                repository.toggleHabit(createdTaskId, true)
            }
            triggerRecurrenceGeneration()
            invalidateCalendarForDate(taskDate)

            // PostHog: Task create event track karo
            AnalyticsManager.trackTaskCreated(
                category = tags ?: "uncategorized",
                isPriority = priority > 0,
                hasDeadline = deadlineTime != null,
                isRecurring = true
            )
        }
    }

    private fun triggerRecurrenceGeneration() {
        val workRequest = androidx.work.OneTimeWorkRequestBuilder<com.theblankstate.preamble.recurrence.RecurrenceWorker>().build()
        androidx.work.WorkManager.getInstance(appContext).enqueue(workRequest)
    }

    /** Visible calendar pages reload on demand. No month query while browsing other tabs. */
    fun invalidateAllCalendarCaches() {
        _monthCache.clear()
        _dateTaskCache.clear()
        _calendarRefreshTick.value++
    }

    /** Clears the month cache for [taskDate] and forces calendar pages to reload. */
    private suspend fun invalidateCalendarForDate(taskDate: String) {
        try {
            val sdf = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US)
            val parsed = sdf.parse(taskDate)
            if (parsed != null) {
                val cal = java.util.Calendar.getInstance().apply { time = parsed }
                val y = cal.get(java.util.Calendar.YEAR)
                val m = cal.get(java.util.Calendar.MONTH)
                _monthCache.remove("$y-$m")
                _dateTaskCache.remove(taskDate)
                android.util.Log.d("ROLLOVER", "invalidateCalendarForDate($taskDate) → cleared month $y-$m, tick=${_calendarRefreshTick.value + 1}")
            }
        } catch (_: Exception) {
            _monthCache.clear()
        }
        _calendarRefreshTick.value++
    }

    // ── Subtask methods ──

    fun toggleTaskExpanded(taskId: String) {
        _expandedTasks.update { current ->
            if (taskId in current) current - taskId else current + taskId
        }
    }

    fun getSubtasksForTask(taskId: String): Flow<List<Task>> {
        return repository.getSubtasksForParent(taskId)
    }

    fun addSubtask(parentId: String, title: String) {
        val normalizedTitle = TaskInputValidator.normalizeTitle(title)
        if (!TaskInputValidator.isValidTitle(normalizedTitle)) return
        viewModelScope.launch {
            if (repository.addSubtask(parentId, normalizedTitle) == null) return@launch
        }
    }

    fun toggleSubtaskCompletion(subtaskId: String, isCompleted: Boolean) {
        viewModelScope.launch {
            repository.updateSubtaskCompletion(subtaskId, isCompleted)
        }
    }

    fun completeAllSubtasks(parentId: String) {
        viewModelScope.launch {
            repository.completeAllSubtasks(parentId)
        }
    }

    fun deleteSubtask(subtaskId: String) {
        viewModelScope.launch {
            repository.deleteSubtask(subtaskId)
        }
    }

    // ── Snooze methods ──

    fun snoozeTask(taskId: String, durationMs: Long) {
        viewModelScope.launch {
            repository.snoozeTask(taskId, durationMs)
        }
    }

    fun unsnoozeTask(taskId: String) {
        viewModelScope.launch {
            repository.unsnoozeTask(taskId)
        }
    }

    // ── Copy to Today ──

    fun copyTaskToToday(task: Task) {
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            val todayStr = TaskRepository.todayString()
            val newId = java.util.UUID.randomUUID().toString()

            // Determine source based on original task's source for Google sync
            val syncToCalendar = PremiumGate.googleSyncAllowed && task.source == "google_calendar" && com.theblankstate.preamble.sync.GoogleCalendarManager.isLinked.value
            val syncToGoogleTasks = PremiumGate.googleSyncAllowed && task.source == "google_tasks" && com.theblankstate.preamble.sync.GoogleTasksManager.isLinked.value

            val newTask = Task(
                id = newId,
                title = task.title,
                isCompleted = false,
                createdDate = todayStr,
                createdTimestamp = now,
                updatedTimestamp = now,
                deadlineTime = task.deadlineTime,
                source = when {
                    syncToCalendar -> "google_calendar"
                    syncToGoogleTasks -> "google_tasks"
                    else -> "local"
                },
                isSyncing = syncToCalendar || syncToGoogleTasks,
                priority = task.priority,
                description = task.description,
                tags = task.tags,
                // No recurrence — this is a one-off copy
                recurrenceType = null,
                recurrenceInterval = null,
                recurrenceDays = null,
                recurrenceEndDate = null,
                googleCalendarId = if (syncToCalendar) task.googleCalendarId ?: "primary" else null
            )

            repository.insertTask(newTask)
            if (!task.tags.isNullOrBlank()) repository.saveTagOverride(newTask.id, task.tags!!)

            // Copy subtasks
            val childSubtasks = repository.getSubtasksForParentSync(task.id)
            if (childSubtasks.isNotEmpty()) {
                val subtaskTitles = childSubtasks.map { it.title }
                repository.addSubtasks(newId, subtaskTitles)
                _subtaskCounts.update { current ->
                    current + (newId to Pair(0, subtaskTitles.size))
                }
            }

            // Sync to Google Calendar if needed
            if (syncToCalendar) {
                val mutation = com.theblankstate.preamble.data.SyncMutation(
                    taskId = newId,
                    provider = "GOOGLE_CALENDAR",
                    actionType = "CREATE",
                    payloadJson = com.google.gson.Gson().toJson(newTask)
                )
                syncMutationDao.insert(mutation)
                com.theblankstate.preamble.sync.GoogleSyncQueueWorker.enqueue(appContext)
            }

            // Sync to Google Tasks if needed
            if (syncToGoogleTasks) {
                val mutation = com.theblankstate.preamble.data.SyncMutation(
                    taskId = newId,
                    provider = "GOOGLE_TASKS",
                    actionType = "CREATE",
                    payloadJson = com.google.gson.Gson().toJson(newTask)
                )
                syncMutationDao.insert(mutation)
                com.theblankstate.preamble.sync.GoogleSyncQueueWorker.enqueue(appContext)
            }

            scheduleOrCancelAlarm(newTask)
        }
    }

    // ── Tag methods ──

    fun setTagFilter(tag: String?) {
        _selectedTagFilter.value = tag
    }

    // ── Retry failed sync ──

    fun retrySync(task: Task) {
        if (!task.syncFailed || !PremiumGate.googleSyncAllowed) return
        viewModelScope.launch {
            repository.updateTask(task.copy(syncFailed = false, isSyncing = true))
            if (PremiumGate.googleSyncAllowed && task.source == "google_tasks" && task.id.startsWith("gtask_")) {
                val mutation = com.theblankstate.preamble.data.SyncMutation(
                    taskId = task.id,
                    provider = "GOOGLE_TASKS",
                    actionType = "TOGGLE_COMPLETE",
                    payloadJson = ""
                )
                syncMutationDao.insert(mutation)
                com.theblankstate.preamble.sync.GoogleSyncQueueWorker.enqueue(appContext)
            }
            if (PremiumGate.googleSyncAllowed && task.source == "google_calendar" && task.id.startsWith("gcal_")) {
                val mutation = com.theblankstate.preamble.data.SyncMutation(
                    taskId = task.id,
                    provider = "GOOGLE_CALENDAR",
                    actionType = "TOGGLE_COMPLETE",
                    payloadJson = ""
                )
                syncMutationDao.insert(mutation)
                com.theblankstate.preamble.sync.GoogleSyncQueueWorker.enqueue(appContext)
            }
        }
    }

    class Factory(
        private val repository: TaskRepository,
        private val appContext: Context
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return TaskViewModel(repository, appContext) as T
        }
    }
}
