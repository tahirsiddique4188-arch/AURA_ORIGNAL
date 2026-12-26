package com.auraos.tahir.swarm

import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo
import com.auraos.tahir.system.AuraAccessibilityService
import kotlinx.coroutines.delay
import java.util.Locale

data class AuraScreenSignature(
    val packageName: String,
    val className: String,
    val elementCount: Int,
    val contentHash: Long,
    val primaryTexts: List<String>
)

data class AuraVerificationResult(
    val verified: Boolean,
    val screenChanged: Boolean,
    val reason: String
)

data class GroundedUiElement(
    val text: String,
    val contentDescription: String,
    val viewId: String,
    val className: String,
    val bounds: Rect,
    val isClickable: Boolean,
    val isEditable: Boolean,
    val isCheckable: Boolean,
    val isChecked: Boolean,
    val isScrollable: Boolean
) {
    val primaryLabel: String
        get() = when {
            text.isNotBlank() -> text
            contentDescription.isNotBlank() -> contentDescription
            viewId.isNotBlank() -> viewId.substringAfterLast("/")
            else -> className.substringAfterLast(".")
        }

    val centerX: Float get() = bounds.exactCenterX()
    val centerY: Float get() = bounds.exactCenterY()
}

/**
 * AURA OS v18.12.0 — Dual-Anchor UI Grounding & Closed-Loop Action Verification Engine.
 *
 * 1. Computes lightweight structural screen signatures (package, class, node count, content hash)
 *    before and after every UI action so Swarm never blindly assumes a tap/swipe worked.
 * 2. Reads back editable input nodes after typing to confirm text was truly inserted.
 * 3. Maps spoken or LLM targets directly to exact hardware pixel bounding boxes (Rect)
 *    across any Android device resolution or OEM skin.
 */
object AuraActionVerifier {

    private val GENERIC_CONTAINERS = setOf(
        "framelayout", "linearlayout", "relativelayout", "viewgroup",
        "view", "viewpager", "recyclerview", "scrollview", "nestedscrollview",
        "cardview", "coordinatorlayout", "constraintlayout"
    )

    fun computeSignature(root: AccessibilityNodeInfo?): AuraScreenSignature {
        if (root == null) {
            return AuraScreenSignature(
                packageName = "",
                className = "",
                elementCount = 0,
                contentHash = 0L,
                primaryTexts = emptyList()
            )
        }
        val pkg = root.packageName?.toString().orEmpty()
        val cls = root.className?.toString().orEmpty()
        val texts = mutableListOf<String>()
        var count = 0
        var hash = 1125899906842597L
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        val rect = Rect()

        while (queue.isNotEmpty() && count < 300) {
            val node = queue.removeFirst()
            count++
            val t = node.text?.toString()?.trim().orEmpty()
            val d = node.contentDescription?.toString()?.trim().orEmpty()
            val vid = node.viewIdResourceName?.toString().orEmpty()
            node.getBoundsInScreen(rect)

            if (t.isNotEmpty() && texts.size < 18) texts.add(t)
            else if (d.isNotEmpty() && texts.size < 18) texts.add(d)

            hash = 31L * hash + t.hashCode()
            hash = 31L * hash + d.hashCode()
            hash = 31L * hash + vid.hashCode()
            hash = 31L * hash + (if (node.isClickable) 1L else 0L)
            hash = 31L * hash + (if (node.isEditable) 2L else 0L)
            hash = 31L * hash + (if (node.isChecked) 4L else 0L)
            hash = 31L * hash + rect.centerX()
            hash = 31L * hash + rect.centerY()

            for (i in 0 until node.childCount) {
                val child = runCatching { node.getChild(i) }.getOrNull()
                if (child != null) queue.add(child)
            }
        }

        return AuraScreenSignature(
            packageName = pkg,
            className = cls,
            elementCount = count,
            contentHash = hash,
            primaryTexts = texts
        )
    }

    suspend fun verifyScreenTransition(
        before: AuraScreenSignature,
        svc: AuraAccessibilityService,
        waitMs: Long = 260L
    ): AuraVerificationResult {
        if (waitMs > 0L) delay(waitMs)
        val after = computeSignature(runCatching { svc.rootInActiveWindow }.getOrNull())
        if (after.elementCount == 0) {
            return AuraVerificationResult(
                verified = false,
                screenChanged = false,
                reason = "Active screen root unavailable after action"
            )
        }
        if (after.packageName != before.packageName) {
            return AuraVerificationResult(
                verified = true,
                screenChanged = true,
                reason = "App switched (${before.packageName.substringAfterLast('.')} -> ${after.packageName.substringAfterLast('.')})"
            )
        }
        if (after.className != before.className) {
            return AuraVerificationResult(
                verified = true,
                screenChanged = true,
                reason = "Screen window transitioned"
            )
        }
        if (after.contentHash != before.contentHash || after.elementCount != before.elementCount) {
            return AuraVerificationResult(
                verified = true,
                screenChanged = true,
                reason = "UI state mutated (nodes ${before.elementCount} -> ${after.elementCount})"
            )
        }
        if (after.primaryTexts != before.primaryTexts) {
            return AuraVerificationResult(
                verified = true,
                screenChanged = true,
                reason = "Visible screen text updated"
            )
        }
        return AuraVerificationResult(
            verified = false,
            screenChanged = false,
            reason = "No measurable UI change detected after action"
        )
    }

    suspend fun verifyTypedText(
        svc: AuraAccessibilityService,
        expectedText: String,
        retries: Int = 2
    ): AuraVerificationResult {
        val cleanExpected = expectedText.replace("\r\n", "\n").replace(Regex("\\s+"), " ").trim()
        if (cleanExpected.isEmpty()) {
            return AuraVerificationResult(true, true, "Empty text")
        }
        for (attempt in 0..retries) {
            delay(100L)
            val root = runCatching { svc.rootInActiveWindow }.getOrNull() ?: continue
            val focused = runCatching { root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) }.getOrNull()
            val candidates = mutableListOf<AccessibilityNodeInfo>()
            if (focused != null) candidates.add(focused)
            collectEditableNodes(root, candidates, maxNodes = 12)

            for (node in candidates) {
                val actual = node.text?.toString().orEmpty()
                    .replace("\r\n", "\n")
                    .replace(Regex("\\s+"), " ")
                    .trim()
                if (actual.equals(cleanExpected, ignoreCase = true) || actual.contains(cleanExpected, ignoreCase = true)) {
                    return AuraVerificationResult(
                        verified = true,
                        screenChanged = true,
                        reason = "Typed text verified inside editable field"
                    )
                }
            }
        }
        return AuraVerificationResult(
            verified = false,
            screenChanged = false,
            reason = "Editable field did not reflect expected typed text"
        )
    }

    private fun collectEditableNodes(
        root: AccessibilityNodeInfo,
        out: MutableList<AccessibilityNodeInfo>,
        maxNodes: Int
    ) {
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        var visited = 0
        while (queue.isNotEmpty() && visited < 220 && out.size < maxNodes) {
            val n = queue.removeFirst()
            visited++
            if (n.isVisibleToUser && n.isEditable) out.add(n)
            for (i in 0 until n.childCount) {
                val c = runCatching { n.getChild(i) }.getOrNull()
                if (c != null) queue.add(c)
            }
        }
    }

    fun extractGroundedElements(
        root: AccessibilityNodeInfo?,
        maxElements: Int = 140
    ): List<GroundedUiElement> {
        if (root == null) return emptyList()
        val out = mutableListOf<GroundedUiElement>()
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        var visited = 0

        while (queue.isNotEmpty() && visited < 350 && out.size < maxElements) {
            val node = queue.removeFirst()
            visited++
            if (!node.isVisibleToUser) continue

            val rect = Rect()
            node.getBoundsInScreen(rect)
            val text = node.text?.toString()?.trim().orEmpty()
            val desc = node.contentDescription?.toString()?.trim().orEmpty()
            val vid = node.viewIdResourceName?.toString().orEmpty()
            val cls = node.className?.toString().orEmpty()
            val simpleCls = cls.substringAfterLast(".").lowercase(Locale.ROOT)
            val hasLabel = text.isNotBlank() || desc.isNotBlank()
            val isGeneric = !hasLabel && simpleCls in GENERIC_CONTAINERS

            if (rect.width() >= 16 && rect.height() >= 16 && (!isGeneric || node.isClickable || node.isEditable)) {
                out.add(
                    GroundedUiElement(
                        text = text,
                        contentDescription = desc,
                        viewId = vid,
                        className = cls,
                        bounds = rect,
                        isClickable = node.isClickable,
                        isEditable = node.isEditable,
                        isCheckable = node.isCheckable,
                        isChecked = node.isChecked,
                        isScrollable = node.isScrollable
                    )
                )
            }

            for (i in 0 until node.childCount) {
                val c = runCatching { node.getChild(i) }.getOrNull()
                if (c != null) queue.add(c)
            }
        }
        return out
    }

    /**
     * Dual-Anchor scoring: resolves a target query to the highest-confidence visible UI element
     * with exact hardware pixel bounds so taps hit accurately on any screen size.
     */
    fun findBestGroundedMatch(root: AccessibilityNodeInfo?, query: String): GroundedUiElement? {
        val q = query.trim().lowercase(Locale.ROOT)
        if (q.isBlank() || root == null) return null
        val tokens = q.split(Regex("\\s+")).filter { it.length >= 2 }
        val elements = extractGroundedElements(root)
        var best: GroundedUiElement? = null
        var bestScore = 0

        for (el in elements) {
            val t = el.text.lowercase(Locale.ROOT)
            val d = el.contentDescription.lowercase(Locale.ROOT)
            val v = el.viewId.substringAfterLast("/").lowercase(Locale.ROOT)
            var score = 0

            when {
                t == q || d == q -> score += 100
                t.startsWith(q) || d.startsWith(q) -> score += 75
                t.contains(q) || d.contains(q) -> score += 60
                v.isNotBlank() && v.contains(q.replace(" ", "_")) -> score += 45
                tokens.isNotEmpty() -> {
                    val combined = "$t $d $v"
                    val matched = tokens.count { combined.contains(it) }
                    if (matched > 0) score += (matched * 40) / tokens.size
                }
            }

            if (score > 0) {
                if (el.isClickable) score += 18
                if (el.isEditable) score += 10
                if (el.isCheckable) score += 8
                if (score > bestScore) {
                    bestScore = score
                    best = el
                }
            }
        }
        return if (bestScore >= 40) best else null
    }
}
