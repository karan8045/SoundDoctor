package org.sounddoctor.data

import android.Manifest
import android.app.*
import android.content.*
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.*
import org.sounddoctor.MainActivity
import org.sounddoctor.R

fun alert(context: Context, key: String, text: String) {
    if (Build.VERSION.SDK_INT >= 33 && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
    val manager = context.getSystemService(NotificationManager::class.java)
    manager.createNotificationChannel(NotificationChannel("care", "Machine care", NotificationManager.IMPORTANCE_DEFAULT))
    val open = PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
    manager.notify(key.hashCode(), NotificationCompat.Builder(context, "care")
        .setSmallIcon(R.drawable.ic_sound).setContentTitle("SoundDoctor")
        .setVisibility(NotificationCompat.VISIBILITY_PRIVATE).setContentText(text)
        .setContentIntent(open).setAutoCancel(true).build())
}

class Reminder(context: Context, params: WorkerParameters) : Worker(context, params) {
    override fun doWork(): Result {
        alert(applicationContext, inputData.getString("id") ?: return Result.failure(), "A maintenance check is due. Open your garage.")
        return Result.success()
    }
}
