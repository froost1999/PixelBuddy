package com.king.buddy

import android.content.Intent
import android.os.Bundle
import android.view.KeyEvent
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.king.buddy.core.protocol.Cmd
import com.king.buddy.core.settings.Mode
import com.king.buddy.net.Link
import com.king.buddy.service.BuddyService
import com.king.buddy.ui.BuddyRoot

class MainActivity : ComponentActivity() {
    private val graph: Graph get() = (application as BuddyApplication).graph

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if ((application as BuddyApplication).graphOrNull == null || CrashLog.has(this)) {
            startActivity(Intent(this, CrashActivity::class.java))
            finish()
            return
        }
        // Handy as a desk display: keep the screen on while the app is open.
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        handlePairingLink(intent)
        setContent { BuddyRoot(graph, this) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handlePairingLink(intent)
    }

    /** pixelbuddy://pair?... from scanning the PC's QR with the camera app. */
    private fun handlePairingLink(intent: Intent?) {
        val data = intent?.dataString ?: return
        if (!data.startsWith("pixelbuddy://", ignoreCase = true)) return
        val pc = graph.pairFromUri(data)
        Toast.makeText(this, if (pc != null) "Paired with ${pc.name} 🎉" else "That pairing link isn't valid", Toast.LENGTH_LONG).show()
    }

    override fun onStart() {
        super.onStart()
        graph.acquire("ui")
        if (graph.settings.value.keepAlive) BuddyService.start(this)
    }

    override fun onStop() {
        graph.release("ui")
        super.onStop()
    }

    /** In Slides mode the volume keys act as a presentation clicker. */
    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (graph.engine.mode.value == Mode.SLIDES && graph.client.link.value == Link.ONLINE) {
            when (keyCode) {
                KeyEvent.KEYCODE_VOLUME_DOWN -> { graph.engine.send(Cmd.SLIDE_NEXT); return true }
                KeyEvent.KEYCODE_VOLUME_UP -> { graph.engine.send(Cmd.SLIDE_PREV); return true }
            }
        }
        return super.onKeyDown(keyCode, event)
    }
}
