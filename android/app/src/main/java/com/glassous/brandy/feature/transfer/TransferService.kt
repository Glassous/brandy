package com.glassous.brandy.feature.transfer

import android.app.*
import android.content.Intent
import android.content.pm.ServiceInfo
import com.glassous.brandy.BrandyApplication
import com.glassous.brandy.MainActivity

class TransferService : Service() {
    companion object {
        fun showStatus(context: android.content.Context, paused: Boolean, pending: Int) {
            val manager = context.getSystemService(NotificationManager::class.java)
            if (!paused && pending == 0) {
                manager.cancel(41680)
                return
            }
            if (context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) return
            val channel = "brandy-invitations"
            manager.createNotificationChannel(NotificationChannel(channel,"传输邀请", NotificationManager.IMPORTANCE_DEFAULT))
            val open = Intent(context,MainActivity::class.java).setAction("com.glassous.brandy.OPEN_TRANSFER")
            val notification = Notification.Builder(context,channel)
                .setContentTitle(if (pending>0) "收到 $pending 个文件传输邀请" else "文件传输已暂停")
                .setContentText("点击打开文件传输")
                .setSmallIcon(android.R.drawable.stat_sys_download)
                .setContentIntent(PendingIntent.getActivity(context,1,open,PendingIntent.FLAG_IMMUTABLE))
                .setAutoCancel(true).setOnlyAlertOnce(true)
            manager.notify(41680,notification.build())
        }
    }
    private val host get() = (application as BrandyApplication).container.transfer
    override fun onBind(intent: Intent?) = null
    override fun onStartCommand(intent: Intent, flags: Int, startId: Int): Int {
        intent.action?.let { host.command(it); return START_NOT_STICKY }
        val manager = getSystemService(NotificationManager::class.java)
        val channel = "brandy-transfer"
        manager.createNotificationChannel(NotificationChannel(channel,"文件传输",NotificationManager.IMPORTANCE_LOW))
        val standby = intent.getBooleanExtra("standby",false)
        val paused = intent.getBooleanExtra("paused",false)
        val moving = intent.getIntExtra("moving",0)
        val progress = intent.getIntExtra("progress",0).coerceIn(0,100)
        val open = Intent(this,MainActivity::class.java).setAction("com.glassous.brandy.OPEN_TRANSFER")
        val notification = Notification.Builder(this,channel)
            .setContentTitle(if (moving > 0) "传输中 · $progress%" else if (paused) "传输已暂停" else "Brandy · 常驻接收")
            .setContentText(if (moving > 0) "$moving 个传输任务" else "点击查看文件传输")
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setOngoing(true).setOnlyAlertOnce(true)
            .setContentIntent(PendingIntent.getActivity(this,0,open,PendingIntent.FLAG_IMMUTABLE))
        fun button(name: String, command: String) {
            val action = Intent(this,TransferService::class.java).setAction(command)
            val pending = PendingIntent.getService(this,0,action,PendingIntent.FLAG_IMMUTABLE)
            notification.addAction(Notification.Action.Builder(null,name,pending).build())
        }
        if (moving>0) notification.setProgress(100,progress,false)
        if (moving>0 || paused) {
            if (paused) button("继续全部","resume") else button("暂停全部","pause")
            button("取消全部","cancel")
        }
        if (standby) button("关闭常驻","disable")
        val kind = if (standby) ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE else ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        startForeground(41679,notification.build(),kind)
        return START_NOT_STICKY
    }
    override fun onTimeout(startId: Int, fgsType: Int) {
        host.command("pause")
        stopSelf()
    }
}
