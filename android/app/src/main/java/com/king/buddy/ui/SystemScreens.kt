package com.king.buddy.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.widget.Toast

/**
 * Opens a system settings screen. Some phones don't have every screen (or hide it), and
 * startActivity would then crash the app, so fall back to the app's own settings page.
 */
fun openSystemScreen(ctx: Context, action: String) {
    try {
        ctx.startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (e: ActivityNotFoundException) {
        try {
            ctx.startActivity(
                Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:${ctx.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        } catch (e2: Exception) {
            Toast.makeText(ctx, "Couldn't open that settings screen on this phone", Toast.LENGTH_LONG).show()
        }
    } catch (e: SecurityException) {
        Toast.makeText(ctx, "Couldn't open that settings screen on this phone", Toast.LENGTH_LONG).show()
    }
}
