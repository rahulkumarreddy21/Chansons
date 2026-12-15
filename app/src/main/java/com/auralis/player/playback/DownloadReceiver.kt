package com.auralis.player.playback

import android.app.DownloadManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.auralis.player.AuralisApp
import kotlinx.coroutines.runBlocking

class DownloadReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != DownloadManager.ACTION_DOWNLOAD_COMPLETE) return
        val id = intent.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1L)
        if (id < 0) return
        val pending = goAsync()
        Thread {
            try {
                val dao = (context.applicationContext as AuralisApp).database.dao()
                val item = runBlocking { dao.downloadById(id) } ?: return@Thread
                val manager = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
                val cursor = manager.query(DownloadManager.Query().setFilterById(id))
                var status = "failed"
                cursor?.use { if (it.moveToFirst() && it.getInt(it.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS)) == DownloadManager.STATUS_SUCCESSFUL) status = "complete" }
                val uri = manager.getUriForDownloadedFile(id)?.toString().orEmpty()
                runBlocking { dao.saveDownload(item.copy(uri = uri, status = status)) }
            } finally { pending.finish() }
        }.start()
    }
}
