package com.garments.magictranslate

import android.accessibilityservice.AccessibilityService
import android.graphics.Rect
import android.os.Bundle
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

data class ScreenTextBlock(val text: String, val bounds: Rect)

class ScreenTextAccessibilityService : AccessibilityService() {
    companion object {
        @Volatile
        var instance: ScreenTextAccessibilityService? = null

        @Volatile
        var visibleBlocks: List<ScreenTextBlock> = emptyList()

        @Volatile
        var activeInputNode: AccessibilityNodeInfo? = null

        @Volatile
        var activeInputBounds: Rect? = null

        fun refreshLive() {
            instance?.scanActiveWindow()
        }

        fun getEditableText(): String {
            refreshLive()
            return activeInputNode?.text?.toString()?.trim() ?: ""
        }

        fun setEditableText(newText: String): Boolean {
            refreshLive()
            val node = activeInputNode ?: return false
            val args = Bundle().apply {
                putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, newText)
            }
            return node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
    }

    override fun onDestroy() {
        super.onDestroy()
        instance = null
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val pkg = event?.packageName?.toString() ?: ""
        if (pkg == "com.garments.magictranslate" || pkg == "com.android.systemui") return
        scanActiveWindow()
    }

    fun scanActiveWindow() {
        val root = rootInActiveWindow ?: return
        val pkg = root.packageName?.toString() ?: ""
        if (pkg == "com.garments.magictranslate" || pkg == "com.android.systemui") return

        val list = mutableListOf<ScreenTextBlock>()
        var foundInput: AccessibilityNodeInfo? = null
        var foundRect: Rect? = null
        collectBlocks(root, list) { inp, r ->
            foundInput = inp
            foundRect = r
        }
        if (list.isNotEmpty()) visibleBlocks = list
        if (foundInput != null) {
            activeInputNode = foundInput
            activeInputBounds = foundRect
        }
    }

    private fun collectBlocks(
        node: AccessibilityNodeInfo,
        list: MutableList<ScreenTextBlock>,
        onInputFound: (AccessibilityNodeInfo, Rect) -> Unit
    ) {
        if (node.isEditable) {
            val r = Rect()
            node.getBoundsInScreen(r)
            onInputFound(node, r)
        } else {
            val txt = node.text?.toString()?.trim()
            if (!txt.isNullOrEmpty() && txt.length >= 2) {
                val rect = Rect()
                node.getBoundsInScreen(rect)
                if (rect.width() > 50 && rect.height() > 24 && rect.top > 150) {
                    list.add(ScreenTextBlock(txt, rect))
                }
            }
        }
        for (i in 0 until node.childCount) {
            node.getChild(i)?.let { collectBlocks(it, list, onInputFound) }
        }
    }

    override fun onInterrupt() {}
}
