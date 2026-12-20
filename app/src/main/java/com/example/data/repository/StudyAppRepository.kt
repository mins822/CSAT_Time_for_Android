package com.example.data.repository

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.os.Build
import com.example.data.local.SubjectManagementDao
import com.example.data.model.subject.StudyAppEntity
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

data class LaunchableAppInfo(
    val packageName: String,
    val label: String
)

/**
 * 기기에 설치된 실행 가능 앱(ACTION_MAIN + CATEGORY_LAUNCHER) 조회 및
 * 사용자가 등록한 학습 앱(`study_apps`) 관리 저장소.
 *
 * - Google Play 정책 준수를 위해 `QUERY_ALL_PACKAGES` 대신 매니페스트 `<queries>` 선언과
 *   `PackageManager.queryIntentActivities`를 사용합니다.
 */
class StudyAppRepository(
    context: Context,
    private val dao: SubjectManagementDao,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + ioDispatcher)
    private val iconCache = ConcurrentHashMap<String, Drawable>()

    private val _registeredApps = MutableStateFlow<List<StudyAppEntity>>(emptyList())
    val registeredApps: StateFlow<List<StudyAppEntity>> = _registeredApps.asStateFlow()

    init {
        scope.launch {
            runCatching {
                dao.observeAllStudyApps().collectLatest { apps ->
                    _registeredApps.value = apps
                }
            }
        }
    }

    suspend fun reloadRegisteredApps() {
        val loaded = withContext(ioDispatcher) { dao.getAllStudyAppsOnce() }
        _registeredApps.value = loaded
    }

    /**
     * 기기에서 실행 가능한 런처 앱 전체를 이름순으로 조회합니다 (본 앱 제외).
     */
    suspend fun queryLaunchableApps(): List<LaunchableAppInfo> = withContext(ioDispatcher) {
        val pm = appContext.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val resolved = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0L))
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(intent, 0)
        }
        val selfPkg = appContext.packageName
        val byPackage = LinkedHashMap<String, LaunchableAppInfo>()
        for (ri in resolved) {
            val pkg = ri.activityInfo?.packageName?.trim().orEmpty()
            if (pkg.isEmpty() || pkg == selfPkg || byPackage.containsKey(pkg)) continue
            val label = runCatching { ri.loadLabel(pm).toString().trim() }
                .getOrNull()
                ?.takeIf { it.isNotEmpty() }
                ?: pkg
            byPackage[pkg] = LaunchableAppInfo(packageName = pkg, label = label)
        }
        byPackage.values.sortedBy { it.label.lowercase() }
    }

    fun getAppIcon(packageName: String): Drawable? {
        if (packageName.isBlank()) return null
        iconCache[packageName]?.let { return it }
        return runCatching {
            appContext.packageManager.getApplicationIcon(packageName).also { drawable ->
                iconCache[packageName] = drawable
            }
        }.getOrNull()
    }

    fun isPackageLaunchable(packageName: String): Boolean {
        if (packageName.isBlank()) return false
        return runCatching {
            appContext.packageManager.getLaunchIntentForPackage(packageName) != null
        }.getOrDefault(false)
    }

    fun resolveAppLabel(packageName: String, fallbackSnapshot: String): String {
        if (packageName.isBlank()) return fallbackSnapshot
        return runCatching {
            val pm = appContext.packageManager
            val appInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getApplicationInfo(packageName, PackageManager.ApplicationInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                pm.getApplicationInfo(packageName, 0)
            }
            pm.getApplicationLabel(appInfo).toString().trim().ifBlank { fallbackSnapshot }
        }.getOrDefault(fallbackSnapshot)
    }

    /**
     * 등록된 외부 학습 앱을 실행합니다.
     * 앱이 삭제되었거나 실행할 수 없으면 실패([Result.failure])를 반환합니다.
     */
    fun launchApp(packageName: String): Result<Unit> = runCatching {
        val launchIntent = appContext.packageManager.getLaunchIntentForPackage(packageName)
            ?: throw IllegalStateException("App is not installed or cannot be launched")
        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        appContext.startActivity(launchIntent)
    }

    suspend fun registerApp(packageName: String, label: String) {
        if (packageName.isBlank()) return
        withContext(ioDispatcher) {
            val existing = dao.getStudyAppByPackage(packageName)
            val sortOrder = existing?.sortOrder ?: (dao.getMaxStudyAppSortOrder() + 1)
            val entity = StudyAppEntity(
                packageName = packageName,
                labelSnapshot = label.trim().ifEmpty { packageName },
                sortOrder = sortOrder,
                registeredAt = existing?.registeredAt ?: System.currentTimeMillis()
            )
            dao.upsertStudyApp(entity)
        }
    }

    suspend fun registerApps(apps: List<LaunchableAppInfo>) {
        if (apps.isEmpty()) return
        withContext(ioDispatcher) {
            var nextOrder = dao.getMaxStudyAppSortOrder() + 1
            val now = System.currentTimeMillis()
            val entities = apps.map { app ->
                val existing = dao.getStudyAppByPackage(app.packageName)
                val order = existing?.sortOrder ?: nextOrder++
                StudyAppEntity(
                    packageName = app.packageName,
                    labelSnapshot = app.label.trim().ifEmpty { app.packageName },
                    sortOrder = order,
                    registeredAt = existing?.registeredAt ?: now
                )
            }
            dao.upsertStudyApps(entities)
        }
    }

    suspend fun unregisterApp(packageName: String) {
        if (packageName.isBlank()) return
        withContext(ioDispatcher) {
            dao.deleteStudyAppByPackage(packageName)
        }
    }
}
