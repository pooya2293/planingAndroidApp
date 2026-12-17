package com.example.icons

/**
 * Pure Kotlin lightweight parser for Iconify SVG body strings
 * (`<path>`, `<circle>`, `<rect>`, `<line>`, `<polyline>`, `<polygon>`, and nested `<g>` attributes).
 */
object SvgBodyParser {

    private val tagRegex = Regex("<(/?)([a-zA-Z0-9]+)([^>]*?)(/?)>")
    private val attrRegex = Regex("([a-zA-Z0-9:-]+)\\s*=\\s*\"([^\"]*)\"|([a-zA-Z0-9:-]+)\\s*=\\s*'([^']*)'")
    private val numberPairRegex = Regex("[-+]?(?:\\d*\\.\\d+|\\d+)(?:[eE][-+]?\\d+)?")

    private data class StyleState(
        val isFill: Boolean,
        val strokeWidth: Float
    )

    fun parse(iconId: String, width: Float, height: Float, body: String): IconVectorData {
        val elements = mutableListOf<SvgElement>()
        val styleStack = ArrayDeque<StyleState>()
        styleStack.addLast(StyleState(isFill = false, strokeWidth = 2f))

        for (match in tagRegex.findAll(body)) {
            val isClosing = match.groupValues[1] == "/"
            val tagName = match.groupValues[2].lowercase()
            val attrsRaw = match.groupValues[3]
            val isSelfClosing = match.groupValues[4] == "/"

            if (isClosing) {
                if (tagName == "g" && styleStack.size > 1) {
                    styleStack.removeLast()
                }
                continue
            }

            val attrs = parseAttrs(attrsRaw)
            val parentStyle = styleStack.last()
            val resolvedStyle = resolveStyle(attrs, parentStyle)

            if (tagName == "g") {
                if (!isSelfClosing) styleStack.addLast(resolvedStyle)
                continue
            }

            when (tagName) {
                "path" -> {
                    val d = attrs["d"]?.trim()
                    if (!d.isNullOrEmpty()) {
                        elements += SvgElement.PathEl(
                            d = d,
                            isFill = resolvedStyle.isFill,
                            strokeWidth = resolvedStyle.strokeWidth
                        )
                    }
                }
                "circle" -> {
                    val cx = attrs["cx"]?.toFloatOrNull() ?: 0f
                    val cy = attrs["cy"]?.toFloatOrNull() ?: 0f
                    val r = attrs["r"]?.toFloatOrNull() ?: 0f
                    if (r > 0f) {
                        elements += SvgElement.CircleEl(
                            cx = cx,
                            cy = cy,
                            r = r,
                            isFill = resolvedStyle.isFill,
                            strokeWidth = resolvedStyle.strokeWidth
                        )
                    }
                }
                "rect" -> {
                    val x = attrs["x"]?.toFloatOrNull() ?: 0f
                    val y = attrs["y"]?.toFloatOrNull() ?: 0f
                    val w = attrs["width"]?.toFloatOrNull() ?: 0f
                    val h = attrs["height"]?.toFloatOrNull() ?: 0f
                    val rx = attrs["rx"]?.toFloatOrNull() ?: (attrs["ry"]?.toFloatOrNull() ?: 0f)
                    val ry = attrs["ry"]?.toFloatOrNull() ?: rx
                    if (w > 0f && h > 0f) {
                        elements += SvgElement.RectEl(
                            x = x,
                            y = y,
                            w = w,
                            h = h,
                            rx = rx,
                            ry = ry,
                            isFill = resolvedStyle.isFill,
                            strokeWidth = resolvedStyle.strokeWidth
                        )
                    }
                }
                "line" -> {
                    val x1 = attrs["x1"]?.toFloatOrNull() ?: 0f
                    val y1 = attrs["y1"]?.toFloatOrNull() ?: 0f
                    val x2 = attrs["x2"]?.toFloatOrNull() ?: 0f
                    val y2 = attrs["y2"]?.toFloatOrNull() ?: 0f
                    elements += SvgElement.LineEl(
                        x1 = x1,
                        y1 = y1,
                        x2 = x2,
                        y2 = y2,
                        strokeWidth = resolvedStyle.strokeWidth
                    )
                }
                "polyline", "polygon" -> {
                    val pts = parsePoints(attrs["points"].orEmpty())
                    if (pts.size >= 2) {
                        elements += SvgElement.PolyEl(
                            points = pts,
                            closed = tagName == "polygon",
                            isFill = resolvedStyle.isFill,
                            strokeWidth = resolvedStyle.strokeWidth
                        )
                    }
                }
                "ellipse" -> {
                    val cx = attrs["cx"]?.toFloatOrNull() ?: 0f
                    val cy = attrs["cy"]?.toFloatOrNull() ?: 0f
                    val rx = attrs["rx"]?.toFloatOrNull() ?: 0f
                    val ry = attrs["ry"]?.toFloatOrNull() ?: 0f
                    if (rx > 0f && ry > 0f) {
                        elements += SvgElement.EllipseEl(
                            cx = cx,
                            cy = cy,
                            rx = rx,
                            ry = ry,
                            isFill = resolvedStyle.isFill,
                            strokeWidth = resolvedStyle.strokeWidth
                        )
                    }
                }
            }
        }

        return IconVectorData(
            iconId = iconId,
            width = if (width > 0f) width else 24f,
            height = if (height > 0f) height else 24f,
            elements = elements
        )
    }

    private fun parseAttrs(raw: String): Map<String, String> {
        val map = mutableMapOf<String, String>()
        for (m in attrRegex.findAll(raw)) {
            val k = (m.groupValues[1].ifEmpty { m.groupValues[3] }).lowercase()
            val v = m.groupValues[2].ifEmpty { m.groupValues[4] }
            map[k] = v
        }
        return map
    }

    private fun resolveStyle(attrs: Map<String, String>, parent: StyleState): StyleState {
        val fillAttr = attrs["fill"]?.lowercase()
        val strokeAttr = attrs["stroke"]?.lowercase()
        val sw = attrs["stroke-width"]?.toFloatOrNull() ?: parent.strokeWidth

        val isFill = when {
            fillAttr != null && fillAttr != "none" && strokeAttr == null -> true
            fillAttr == "none" -> false
            strokeAttr != null && strokeAttr != "none" -> false
            else -> parent.isFill
        }
        return StyleState(isFill = isFill, strokeWidth = sw.coerceIn(1f, 3f))
    }

    private fun parsePoints(pointsRaw: String): List<Pair<Float, Float>> {
        val nums = numberPairRegex.findAll(pointsRaw).mapNotNull { it.value.toFloatOrNull() }.toList()
        val out = mutableListOf<Pair<Float, Float>>()
        var i = 0
        while (i + 1 < nums.size) {
            out += nums[i] to nums[i + 1]
            i += 2
        }
        return out
    }
}
