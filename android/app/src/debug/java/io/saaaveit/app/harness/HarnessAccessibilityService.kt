package io.saaaveit.app.harness

import android.accessibilityservice.AccessibilityService
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import java.io.File

/**
 * Debug-only accessibility service used by android/qa/harness.py.
 *
 * Two jobs:
 * 1. Keep the accessibility manager active on API 28 OEM ROMs (LG) that
 *    otherwise return `null root node` from `uiautomator dump`.
 * 2. Dump the active window tree on demand. The harness touches
 *    `files/harness_dump_request` via `run-as`; this service serializes
 *    `rootInActiveWindow` (same attribute schema as `uiautomator dump`) to
 *    `files/window_dump.xml`, which the harness then pulls. This bypasses the
 *    UiAutomation bridge entirely, so a wedged bridge no longer requires a
 *    device reboot to recover from.
 *
 * It never responds to events, performs gestures, or draws overlays. It is
 * part of the debug source set only and never ships in a release build.
 */
open class HarnessAccessibilityService : AccessibilityService() {
    private val handler = Handler(Looper.getMainLooper())
    private val pollRunnable =
        object : Runnable {
            override fun run() {
                runCatching { dumpIfRequested() }
                handler.postDelayed(this, POLL_MS)
            }
        }

    override fun onCreate() {
        super.onCreate()
        Log.i(TAG, "HarnessAccessibilityService created")
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        Log.i(TAG, "HarnessAccessibilityService connected")
        handler.removeCallbacks(pollRunnable)
        handler.post(pollRunnable)
    }

    private companion object {
        const val TAG = "SaaaveitHarness"
        const val POLL_MS = 250L
        const val REQUEST_FILE = "harness_dump_request"
        const val OUTPUT_FILE = "window_dump.xml"
    }

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        handler.removeCallbacks(pollRunnable)
        return super.onUnbind(intent)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit

    override fun onInterrupt() = Unit

    private fun dumpIfRequested() {
        val request = File(filesDir, REQUEST_FILE)
        if (!request.exists()) return
        request.delete()
        val root = activeRoot() ?: return
        val out = File(filesDir, OUTPUT_FILE)
        val tmp = File(filesDir, "$OUTPUT_FILE.tmp")
        tmp.writeText(serialize(root))
        runCatching { tmp.renameTo(out) }.onFailure { tmp.copyTo(out, overwrite = true) }
    }

    private fun activeRoot(): AccessibilityNodeInfo? {
        rootInActiveWindow?.let { return it }
        val active = windows.firstOrNull { it.isActive } ?: windows.firstOrNull()
        return runCatching { active?.root }.getOrNull()
    }

    private fun serialize(root: AccessibilityNodeInfo): String {
        val out = StringBuilder()
        out.append("<?xml version='1.0' encoding='UTF-8' standalone='yes' ?>\n")
        out.append("<hierarchy rotation=\"0\">\n")
        appendNode(out, root, 0)
        out.append("</hierarchy>\n")
        return out.toString()
    }

    private fun appendNode(
        out: StringBuilder,
        node: AccessibilityNodeInfo,
        index: Int,
    ) {
        val bounds = Rect()
        runCatching { node.getBoundsInScreen(bounds) }
        out.append("<node")
        attr(out, "index", index.toString())
        attr(out, "text", node.text?.toString().orEmpty())
        attr(out, "resource-id", node.viewIdResourceName.orEmpty())
        attr(out, "class", node.className?.toString().orEmpty())
        attr(out, "package", node.packageName?.toString().orEmpty())
        attr(out, "content-desc", node.contentDescription?.toString().orEmpty())
        attr(out, "checkable", node.isCheckable.toString())
        attr(out, "checked", node.isChecked.toString())
        attr(out, "clickable", node.isClickable.toString())
        attr(out, "enabled", node.isEnabled.toString())
        attr(out, "focusable", node.isFocusable.toString())
        attr(out, "focused", node.isFocused.toString())
        attr(out, "scrollable", node.isScrollable.toString())
        attr(out, "long-clickable", node.isLongClickable.toString())
        attr(out, "password", node.isPassword.toString())
        attr(out, "selected", node.isSelected.toString())
        attr(out, "bounds", "[${bounds.left},${bounds.top}][${bounds.right},${bounds.bottom}]")
        out.append(">")
        for (i in 0 until node.childCount) {
            val child = runCatching { node.getChild(i) }.getOrNull() ?: continue
            appendNode(out, child, i)
            runCatching { child.recycle() }
        }
        out.append("</node>\n")
    }

    private fun attr(
        out: StringBuilder,
        name: String,
        value: String,
    ) {
        out.append(' ').append(name).append("=\"").append(escape(value)).append('"')
    }

    private fun escape(value: String): String =
        value
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
            .replace("'", "&apos;")
}
