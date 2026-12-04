package app.iduanju.download

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import app.iduanju.IdjApp

/**
 * 下载前台服务：锁屏/切后台继续下载。通知权限被拒或厂商限制时只降级通知，不允许抛异常。
 */
class DownloadService : Service() {
    override fun onCreate() {
        super.onCreate()
        running = true
        ensureChannel(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        notifyForeground()
        return START_STICKY
    }

    override fun onDestroy() {
        running = false
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun notifyForeground() {
        val n = buildNotification(this)
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                startForeground(ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
            } else {
                startForeground(ID, n)
            }
        } catch (e: Exception) {
            // 没给通知权限 / 类型不被系统接受：退回普通通知，状态栏不显示也不影响下载。
            runCatching { startForeground(ID, n) }
        }
    }

    companion object {
        private const val ID = 0x1D0A
        private const val CHANNEL = "idj_download"
        @Volatile private var running = false

        fun ensure(ctx: Context) {
            if (Build.VERSION.SDK_INT >= 26) {
                runCatching { ctx.startForegroundService(Intent(ctx, DownloadService::class.java)) }
            } else {
                runCatching { ctx.startService(Intent(ctx, DownloadService::class.java)) }
            }
        }

        fun stop(ctx: Context) {
            runCatching { ctx.stopService(Intent(ctx, DownloadService::class.java)) }
        }

        fun isRunning(): Boolean = running

        private fun ensureChannel(ctx: Context) {
            if (Build.VERSION.SDK_INT < 26) return
            val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
            if (nm.getNotificationChannel(CHANNEL) != null) return
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL, "离线下载", NotificationManager.IMPORTANCE_LOW).apply {
                    description = "短剧缓存进度"
                    setShowBadge(false)
                }
            )
        }

        private fun buildNotification(ctx: Context): Notification {
            ensureChannel(ctx)
            val active = DownloadStore.all().filter { it.status == DlStatus.RUNNING || it.status == DlStatus.QUEUED }
            val done = DownloadStore.all().count { it.completed }
            val speed = active.sumOf { it.speed }
            val progress = if (active.isEmpty()) 100 else {
                (active.sumOf { it.progress.toDouble() } / active.size * 100).toInt().coerceIn(0, 100)
            }
            val title = if (active.isEmpty()) "离线下载已完成" else "正在缓存 ${active.size} 集"
            val text = buildString {
                append("已完成 $done 集")
                if (speed > 0) append(" · ${DownloadRoots.formatBytes(speed)}/s")
                val failed = DownloadStore.all().count { it.status == DlStatus.FAILED }
                if (failed > 0) append(" · 失败 $failed 集")
            }
            val launch = ctx.packageManager.getLaunchIntentForPackage(ctx.packageName)
            val pi = launch?.let {
                PendingIntent.getActivity(
                    ctx, 0, it,
                    if (Build.VERSION.SDK_INT >= 23) PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                    else PendingIntent.FLAG_UPDATE_CURRENT,
                )
            }
            return NotificationCompat.Builder(ctx, CHANNEL)
                .setSmallIcon(android.R.drawable.stat_sys_download)
                .setContentTitle(title)
                .setContentText(text)
                .setOngoing(active.isNotEmpty())
                .setOnlyAlertOnce(true)
                .setProgress(100, progress, active.isNotEmpty() && progress == 0)
                .apply { if (pi != null) setContentIntent(pi) }
                .build()
        }
    }
}

/** 下载状态变化时统一刷新通知/服务的入口，避免 Scheduler 里散落 Service 调用。 */
object NotificationCenter {
    fun refresh() {
        val ctx = runCatching { IdjApp.instance.applicationContext }.getOrNull() ?: return
        if (DownloadScheduler.runningCount() > 0) DownloadService.ensure(ctx) else DownloadService.stop(ctx)
    }
}
