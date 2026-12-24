package dev.caraalink.shizuku

/**
 * Pure JVM parser for `uiautomator dump` XML hierarchies.
 * Locates Android Auto Settings' overflow menu (`⋮`) and "Start head unit server"
 * item without requiring an Accessibility Service or Android framework classes.
 */
object UiHierarchyMatcher {

    data class TapPoint(val x: Int, val y: Int)

    data class UiNode(
        val text: String,
        val contentDesc: String,
        val className: String,
        val clickable: Boolean,
        val left: Int,
        val top: Int,
        val right: Int,
        val bottom: Int,
    ) {
        val centerX: Int get() = (left + right) / 2
        val centerY: Int get() = (top + bottom) / 2
        val width: Int get() = (right - left).coerceAtLeast(0)
        val height: Int get() = (bottom - top).coerceAtLeast(0)
    }

    private val NODE_TAG = Regex("""<node\b([^>]+?)/?>""")
    private val ATTR_REGEX = Regex("""([a-zA-Z0-9_-]+)="([^"]*)"""")
    private val BOUNDS_REGEX = Regex("""\[(\d+),(\d+)]\[(\d+),(\d+)]""")
    private const val GEARHEAD_PACKAGE = "com.google.android.projection.gearhead"

    fun parseNodes(xml: String): List<UiNode> {
        if (xml.isBlank()) return emptyList()
        val result = ArrayList<UiNode>()
        for (match in NODE_TAG.findAll(xml)) {
            val attrs = HashMap<String, String>()
            for (attr in ATTR_REGEX.findAll(match.groupValues[1])) {
                attrs[attr.groupValues[1]] = decodeXml(attr.groupValues[2])
            }
            val boundsMatch = attrs["bounds"]?.let { BOUNDS_REGEX.find(it) } ?: continue
            val left = boundsMatch.groupValues[1].toIntOrNull() ?: continue
            val top = boundsMatch.groupValues[2].toIntOrNull() ?: continue
            val right = boundsMatch.groupValues[3].toIntOrNull() ?: continue
            val bottom = boundsMatch.groupValues[4].toIntOrNull() ?: continue
            if (right <= left || bottom <= top) continue
            result += UiNode(
                text = attrs["text"].orEmpty(),
                contentDesc = attrs["content-desc"].orEmpty(),
                className = attrs["class"].orEmpty(),
                clickable = attrs["clickable"].equals("true", ignoreCase = true),
                left = left,
                top = top,
                right = right,
                bottom = bottom,
            )
        }
        return result
    }

    fun isAndroidAutoSettingsScreen(xml: String): Boolean {
        if (xml.contains("package=\"$GEARHEAD_PACKAGE\"")) return true
        return parseNodes(xml).any { node ->
            node.text.equals("Android Auto", ignoreCase = true)
        }
    }

    fun findStartServerTap(xml: String): TapPoint? {
        val node = parseNodes(xml).firstOrNull { n ->
            n.text.contains("start head unit server", ignoreCase = true) ||
                n.contentDesc.contains("start head unit server", ignoreCase = true)
        } ?: return null
        return TapPoint(node.centerX, node.centerY)
    }

    fun hasStopServerOption(xml: String): Boolean =
        parseNodes(xml).any { n ->
            n.text.contains("stop head unit server", ignoreCase = true) ||
                n.contentDesc.contains("stop head unit server", ignoreCase = true)
        }

    fun findOverflowMenuTap(xml: String): TapPoint? {
        val nodes = parseNodes(xml)
        if (nodes.isEmpty()) return null

        val descMatches = nodes.filter { n ->
            n.contentDesc.equals("More options", ignoreCase = true) ||
                n.contentDesc.equals("More", ignoreCase = true) ||
                n.contentDesc.contains("more options", ignoreCase = true)
        }
        val preferred = descMatches.firstOrNull { it.clickable } ?: descMatches.firstOrNull()
        if (preferred != null) return TapPoint(preferred.centerX, preferred.centerY)

        // Fallback for localized labels: rightmost clickable icon button in the top toolbar area.
        val screenRight = nodes.maxOf { it.right }
        val screenBottom = nodes.maxOf { it.bottom }
        if (screenRight <= 0 || screenBottom <= 0) return null

        val fallback = nodes
            .filter { n ->
                n.clickable &&
                    (n.className.endsWith("ImageView") || n.className.endsWith("ImageButton")) &&
                    n.top <= (screenBottom * 0.25f) &&
                    n.right >= (screenRight * 0.80f) &&
                    n.width in 32..260 &&
                    n.height in 32..260
            }
            .maxByOrNull { it.right }
            ?: return null
        return TapPoint(fallback.centerX, fallback.centerY)
    }

    private fun decodeXml(raw: String): String = raw
        .replace("&amp;", "&")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&apos;", "'")
        .replace("&#39;", "'")
}
