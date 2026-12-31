package app.iduanju.ui.components

import android.annotation.SuppressLint
import android.os.Build
import android.view.View
import android.widget.Magnifier
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import app.iduanju.ui.theme.IdjThemeColors
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

// P1 component/interaction parity with liquid_glass_widgets (Compose-native, no Flutter dependency).

// ─────────────────────────────────────────────────────────────────────────────
// GlassStepper
// ─────────────────────────────────────────────────────────────────────────────

@Composable
fun GlassStepper(
    value: Int,
    onValueChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
    range: IntRange = 0..Int.MAX_VALUE,
    step: Int = 1,
    enabled: Boolean = true,
    label: String? = null,
    suffix: String = "",
) {
    val c = IdjThemeColors
    val shape = RoundedCornerShape(16.dp)
    val lo = range.first
    val hi = range.last
    val stepEff = step.coerceAtLeast(1).toLong()
    val validRange = enabled && lo <= hi
    val canDec = validRange && value.toLong() - stepEff >= lo.toLong()
    val canInc = validRange && value.toLong() + stepEff <= hi.toLong()
    fun next(delta: Long): Int =
        (value.toLong() + delta).coerceIn(lo.toLong(), hi.toLong()).toInt()
    Row(
        modifier
            .heightIn(min = 44.dp)
            .graphicsLayer { alpha = if (enabled) 1f else 0.45f }
            .glassPill(shape, dark = c.dark, accent = c.accent)
            .semantics(mergeDescendants = true) { if (label != null) contentDescription = "$label $value$suffix" },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(44.dp).clickable(enabled = canDec, role = Role.Button, onClick = { if (canDec) onValueChange(next(-stepEff)) })
                .semantics { contentDescription = "减少" },
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Rounded.Remove, null, Modifier.size(18.dp), tint = if (canDec) c.text else c.tertiary) }
        Text(
            text = "$value$suffix",
            color = c.text,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.widthIn(min = 36.dp).padding(horizontal = 4.dp),
            textAlign = TextAlign.Center,
            maxLines = 1,
        )
        Box(
            Modifier.size(44.dp).clickable(enabled = canInc, role = Role.Button, onClick = { if (canInc) onValueChange(next(stepEff)) })
                .semantics { contentDescription = "增加" },
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Rounded.Add, null, Modifier.size(18.dp), tint = if (canInc) c.text else c.tertiary) }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// GlassPalettePicker / GlassColorWell
// ─────────────────────────────────────────────────────────────────────────────

@Composable
fun <T> GlassPalettePicker(
    options: List<T>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    title: String? = null,
    label: (T) -> String = { it.toString() },
    color: ((T) -> Color)? = null,
    icon: ((T) -> ImageVector)? = null,
) {
    val c = IdjThemeColors
    Column(modifier) {
        if (title != null) {
            Text(title, color = c.secondary, fontSize = 12.sp, fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(start = 4.dp, bottom = 6.dp))
        }
        Row(
            Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            options.forEach { option ->
                val on = option == selected
                val swatch = color?.invoke(option)
                Box(
                    Modifier.size(44.dp).clip(CircleShape)
                        .clickable(role = Role.RadioButton) { onSelect(option) }
                        .semantics {
                            contentDescription = label(option)
                            this.selected = on
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        Modifier.size(30.dp).clip(CircleShape)
                            .background(swatch ?: if (c.dark) Color.White.copy(0.14f) else Color.Black.copy(0.06f))
                            .border(
                                if (on) 2.2.dp else 0.8.dp,
                                if (on) c.accent else c.hairline,
                                CircleShape,
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (icon != null) {
                            Icon(icon(option), null, Modifier.size(16.dp), tint = if (swatch != null) Color.White else c.text)
                        } else if (on) {
                            Icon(Icons.Rounded.Check, null, Modifier.size(15.dp), tint = if (swatch != null) Color.White else c.accent)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun GlassColorWell(
    color: Color,
    label: String = "选择颜色",
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val c = IdjThemeColors
    Box(
        modifier.size(44.dp).clip(CircleShape).clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.size(26.dp).clip(CircleShape).background(color)
                .border(2.dp, c.text.copy(alpha = 0.35f), CircleShape),
        )
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// GlassGroupedSection / GlassListTile / GlassDisclosureGroup
// ─────────────────────────────────────────────────────────────────────────────

enum class GlassSurfaceStyle { Glass, Solid }

@Composable
fun Modifier.glassGroupedSurface(
    style: GlassSurfaceStyle = GlassSurfaceStyle.Glass,
    shape: Shape = RoundedCornerShape(20.dp),
): Modifier {
    val c = IdjThemeColors
    return when (style) {
        GlassSurfaceStyle.Solid ->
            this.clip(shape).background(if (c.dark) c.surface else Color.White)
                .border(0.6.dp, c.hairline, shape)
        GlassSurfaceStyle.Glass ->
            if (currentGlassMaterial() == GlassMaterial.FROSTED) this.frostedSurface(shape)
            else this.glassPill(shape, dark = c.dark, accent = c.accent)
    }
}

@Composable
fun GlassGroupedSection(
    modifier: Modifier = Modifier,
    title: String? = null,
    note: String? = null,
    surfaceStyle: GlassSurfaceStyle = GlassSurfaceStyle.Glass,
    shape: Shape = RoundedCornerShape(20.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    val c = IdjThemeColors
    Column(modifier) {
        if (title != null) {
            Text(title, color = c.secondary, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(start = 6.dp, bottom = 6.dp))
        }
        Column(
            Modifier.fillMaxWidth().glassGroupedSurface(surfaceStyle, shape).padding(vertical = 4.dp),
            content = content,
        )
        if (note != null) {
            Text(note, color = c.tertiary, fontSize = 12.sp, lineHeight = 16.sp,
                modifier = Modifier.padding(start = 6.dp, top = 6.dp))
        }
    }
}

@Composable
fun GlassListTile(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    enabled: Boolean = true,
    onClick: (() -> Unit)? = null,
) {
    val c = IdjThemeColors
    val rowMod = if (onClick != null) {
        Modifier.clickable(enabled = enabled, role = Role.Button, onClick = onClick)
    } else Modifier
    Row(
        modifier.fillMaxWidth().heightIn(min = 48.dp).then(rowMod)
            .graphicsLayer { alpha = if (enabled) 1f else 0.45f }
            .padding(horizontal = 14.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (leading != null) Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) { leading() }
        Column(Modifier.weight(1f)) {
            Text(title, color = c.text, fontSize = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (subtitle != null) {
                Text(subtitle, color = c.secondary, fontSize = 12.sp, lineHeight = 16.sp,
                    modifier = Modifier.padding(top = 2.dp), maxLines = 3, overflow = TextOverflow.Ellipsis)
            }
        }
        if (trailing != null) trailing()
    }
}

@Composable
fun GlassGroupedDivider(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp).height(1.dp).background(IdjThemeColors.hairline))
}

@Composable
fun GlassDisclosureGroup(
    title: String,
    modifier: Modifier = Modifier,
    leading: (@Composable () -> Unit)? = null,
    initiallyExpanded: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val c = IdjThemeColors
    var expanded by remember { mutableStateOf(initiallyExpanded) }
    Column(modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp)
                .clickable(role = Role.Button) { expanded = !expanded }
                .padding(horizontal = 14.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (leading != null) Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) { leading() }
            Text(title, color = c.text, fontSize = 15.sp, modifier = Modifier.weight(1f))
            Icon(if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null, Modifier.size(20.dp), tint = c.secondary)
        }
        AnimatedVisibility(expanded, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
            Column(Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, bottom = 10.dp), content = content)
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// GlassSwipeActions
// ─────────────────────────────────────────────────────────────────────────────

data class GlassSwipeAction(
    val label: String,
    val background: Color,
    val onClick: () -> Unit,
    val icon: ImageVector? = null,
    val tint: Color = Color.White,
)

/**
 * Swipe a row left to reveal trailing glass action buttons. The foreground content slides over the action strip;
 * releasing past 40 % settles open, tapping an action animates closed before invoking it.
 */
@Composable
fun GlassSwipeActions(
    actions: List<GlassSwipeAction>,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(18.dp),
    content: @Composable () -> Unit,
) {
    if (actions.isEmpty()) { content(); return }
    val c = IdjThemeColors
    val density = LocalDensity.current
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val actionWidth = 76.dp
    val actionsWidthPx = with(density) { actionWidth.toPx() } * actions.size
    val openOffset = if (rtl) actionsWidthPx else -actionsWidthPx
    val minOffset = min(0f, openOffset)
    val maxOffset = max(0f, openOffset)
    var offsetX by remember { mutableFloatStateOf(0f) }
    var animationJob by remember { mutableStateOf<Job?>(null) }
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }

    LaunchedEffect(actions.size, actionsWidthPx) {
        offsetX = offsetX.coerceIn(minOffset, maxOffset)
    }
    DisposableEffect(Unit) { onDispose { animationJob?.cancel() } }

    fun settleTo(target: Float, spec: androidx.compose.animation.core.AnimationSpec<Float>) {
        animationJob?.cancel()
        animationJob = scope.launch {
            animate(initialValue = offsetX, targetValue = target, animationSpec = spec) { value, _ ->
                offsetX = value
            }
        }
    }

    val dragState = rememberDraggableState { delta ->
        animationJob?.cancel()
        offsetX = (offsetX + delta).coerceIn(minOffset, maxOffset)
    }

    Box(modifier.fillMaxWidth().clip(shape)) {
        Row(
            Modifier.matchParentSize(),
            horizontalArrangement = if (rtl) Arrangement.Start else Arrangement.End,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            actions.forEach { action ->
                Column(
                    Modifier.width(actionWidth).fillMaxHeight().background(action.background)
                        .clickable(enabled = !busy, role = Role.Button) {
                            if (busy) return@clickable
                            busy = true
                            animationJob?.cancel()
                            animationJob = scope.launch {
                                try {
                                    animate(initialValue = offsetX, targetValue = 0f, animationSpec = tween(Motion.SHORT)) { value, _ ->
                                        offsetX = value
                                    }
                                    action.onClick()
                                } finally {
                                    busy = false
                                }
                            }
                        }
                        .semantics { contentDescription = action.label }
                        .padding(vertical = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    if (action.icon != null) Icon(action.icon, null, Modifier.size(20.dp), tint = action.tint)
                    Spacer(Modifier.height(2.dp))
                    Text(action.label, color = action.tint, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                }
            }
        }
        Box(
            Modifier.fillMaxWidth()
                .offset { IntOffset(offsetX.roundToInt(), 0) }
                .background(c.sheet)
                .draggable(
                    state = dragState,
                    orientation = Orientation.Horizontal,
                    onDragStopped = { _ ->
                        val open = if (rtl) offsetX > actionsWidthPx * 0.40f else offsetX < -actionsWidthPx * 0.40f
                        settleTo(if (open) openOffset else 0f, spring(dampingRatio = 0.82f, stiffness = 520f))
                    },
                ),
        ) { content() }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// GlassPopover (arrowed) + GlassTip (non-blocking)
// ─────────────────────────────────────────────────────────────────────────────

enum class GlassPopoverArrowEdge { Top, Bottom, Left, Right }

private class ArrowPopoverPositionProvider(
    private val anchor: IntRect,
    private val edge: GlassPopoverArrowEdge,
    private val gapPx: Int,
    private val marginPx: Int,
) : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize,
    ): IntOffset {
        val a = if (anchor.width > 0 && anchor.height > 0) anchor else anchorBounds
        val cx = a.left + a.width / 2
        val cy = a.top + a.height / 2
        var x = cx - popupContentSize.width / 2
        var y = cy - popupContentSize.height / 2
        when (edge) {
            GlassPopoverArrowEdge.Top -> { y = a.bottom + gapPx; x = cx - popupContentSize.width / 2 }
            GlassPopoverArrowEdge.Bottom -> { y = a.top - popupContentSize.height - gapPx; x = cx - popupContentSize.width / 2 }
            GlassPopoverArrowEdge.Left -> { x = a.right + gapPx; y = cy - popupContentSize.height / 2 }
            GlassPopoverArrowEdge.Right -> { x = a.left - popupContentSize.width - gapPx; y = cy - popupContentSize.height / 2 }
        }
        x = x.coerceIn(marginPx, (windowSize.width - popupContentSize.width - marginPx).coerceAtLeast(marginPx))
        y = y.coerceIn(marginPx, (windowSize.height - popupContentSize.height - marginPx).coerceAtLeast(marginPx))
        return IntOffset(x, y)
    }
}

@Composable
private fun PopoverArrow(edge: GlassPopoverArrowEdge, color: Color, modifier: Modifier = Modifier) {
    val c = IdjThemeColors
    val horizontal = edge == GlassPopoverArrowEdge.Top || edge == GlassPopoverArrowEdge.Bottom
    val w = if (horizontal) 16.dp else 8.dp
    val h = if (horizontal) 8.dp else 16.dp
    Canvas(modifier.size(w, h)) {
        val path = Path()
        val stroke = androidx.compose.ui.graphics.drawscope.Stroke(width = 0.6.dp.toPx())
        when (edge) {
            GlassPopoverArrowEdge.Top -> {
                path.moveTo(size.width / 2f, 0f); path.lineTo(size.width, size.height); path.lineTo(0f, size.height); path.close()
            }
            GlassPopoverArrowEdge.Bottom -> {
                path.moveTo(0f, 0f); path.lineTo(size.width, 0f); path.lineTo(size.width / 2f, size.height); path.close()
            }
            GlassPopoverArrowEdge.Left -> {
                path.moveTo(0f, size.height / 2f); path.lineTo(size.width, 0f); path.lineTo(size.width, size.height); path.close()
            }
            GlassPopoverArrowEdge.Right -> {
                path.moveTo(size.width, size.height / 2f); path.lineTo(0f, 0f); path.lineTo(0f, size.height); path.close()
            }
        }
        drawPath(path, color)
        // Stroke only the two outer slanted sides so the arrow base does not draw a seam across the panel.
        when (edge) {
            GlassPopoverArrowEdge.Top -> {
                drawLine(c.hairline, Offset(size.width / 2f, 0f), Offset(size.width, size.height), stroke.width)
                drawLine(c.hairline, Offset(size.width / 2f, 0f), Offset(0f, size.height), stroke.width)
            }
            GlassPopoverArrowEdge.Bottom -> {
                drawLine(c.hairline, Offset(size.width / 2f, size.height), Offset(0f, 0f), stroke.width)
                drawLine(c.hairline, Offset(size.width / 2f, size.height), Offset(size.width, 0f), stroke.width)
            }
            GlassPopoverArrowEdge.Left -> {
                drawLine(c.hairline, Offset(0f, size.height / 2f), Offset(size.width, 0f), stroke.width)
                drawLine(c.hairline, Offset(0f, size.height / 2f), Offset(size.width, size.height), stroke.width)
            }
            GlassPopoverArrowEdge.Right -> {
                drawLine(c.hairline, Offset(size.width, size.height / 2f), Offset(0f, 0f), stroke.width)
                drawLine(c.hairline, Offset(size.width, size.height / 2f), Offset(0f, size.height), stroke.width)
            }
        }
    }
}

/**
 * Arrowed glass popover anchored to [anchor]. [arrowEdge] names the edge of the popover that carries the pointer:
 * Top = popover below the anchor, Bottom = above, Left = to the right, Right = to the left.
 */
@Composable
fun GlassPopover(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    arrowEdge: GlassPopoverArrowEdge = GlassPopoverArrowEdge.Top,
    anchor: @Composable () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val density = LocalDensity.current
    var anchorBounds by remember { mutableStateOf(IntRect.Zero) }
    Box(modifier.onGloballyPositioned { if (it.isAttached) anchorBounds = it.boundsInWindow().toIntRect() }) { anchor() }
    if (!expanded) return
    // Popup windows have no FLAG_BLUR_BEHIND, so use the opaque (non-blurred) panel fill.
    val fill = overlayPanelFill(windowBlurred = false)
    val shape = RoundedCornerShape(18.dp)
    val gapPx = with(density) { 4.dp.roundToPx() }
    val marginPx = with(density) { 12.dp.roundToPx() }
    val provider = remember(anchorBounds, arrowEdge, gapPx, marginPx) {
        ArrowPopoverPositionProvider(anchorBounds, arrowEdge, gapPx, marginPx)
    }
    Popup(
        popupPositionProvider = provider,
        onDismissRequest = onDismissRequest,
        properties = PopupProperties(
            focusable = true,
            dismissOnBackPress = true,
            dismissOnClickOutside = true,
            clippingEnabled = false,
        ),
    ) {
        val body: @Composable () -> Unit = {
            Column(
                Modifier.widthIn(min = 168.dp, max = 320.dp)
                    .overlaySurface(shape, windowBlurred = false)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                content = content,
            )
        }
        when (arrowEdge) {
            GlassPopoverArrowEdge.Top -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                PopoverArrow(arrowEdge, fill); body()
            }
            GlassPopoverArrowEdge.Bottom -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                body(); PopoverArrow(arrowEdge, fill)
            }
            GlassPopoverArrowEdge.Left -> Row(verticalAlignment = Alignment.CenterVertically) {
                PopoverArrow(arrowEdge, fill); body()
            }
            GlassPopoverArrowEdge.Right -> Row(verticalAlignment = Alignment.CenterVertically) {
                body(); PopoverArrow(arrowEdge, fill)
            }
        }
    }
}

/**
 * TipKit-style non-blocking tip: shows a glass bubble near [content] while [visible], without blocking touches
 * outside the bubble. The user can dismiss it via [onDismiss].
 */
@Composable
fun GlassTip(
    visible: Boolean,
    title: String,
    modifier: Modifier = Modifier,
    message: String? = null,
    icon: ImageVector? = null,
    arrowEdge: GlassPopoverArrowEdge = GlassPopoverArrowEdge.Top,
    onDismiss: (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val c = IdjThemeColors
    val density = LocalDensity.current
    var anchorBounds by remember { mutableStateOf(IntRect.Zero) }
    Box(modifier.onGloballyPositioned { if (it.isAttached) anchorBounds = it.boundsInWindow().toIntRect() }) { content() }
    if (!visible) return
    val fill = overlayPanelFill(windowBlurred = false)
    val shape = RoundedCornerShape(16.dp)
    val gapPx = with(density) { 6.dp.roundToPx() }
    val marginPx = with(density) { 12.dp.roundToPx() }
    val provider = remember(anchorBounds, arrowEdge, gapPx, marginPx) {
        ArrowPopoverPositionProvider(anchorBounds, arrowEdge, gapPx, marginPx)
    }
    Popup(
        popupPositionProvider = provider,
        properties = PopupProperties(
            focusable = false,
            dismissOnBackPress = false,
            dismissOnClickOutside = false,
            clippingEnabled = false,
        ),
    ) {
        val bubble: @Composable () -> Unit = {
            Row(
                Modifier.widthIn(max = 280.dp).overlaySurface(shape, windowBlurred = false)
                    .padding(start = 14.dp, end = if (onDismiss != null) 4.dp else 14.dp, top = 11.dp, bottom = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (icon != null) Icon(icon, null, Modifier.size(19.dp), tint = c.accent)
                Column(Modifier.weight(1f, fill = false)) {
                    Text(title, color = c.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    if (message != null) Text(message, color = c.secondary, fontSize = 12.5.sp, lineHeight = 17.sp, modifier = Modifier.padding(top = 2.dp))
                }
                if (onDismiss != null) {
                    Box(Modifier.size(36.dp).clip(CircleShape).clickable(role = Role.Button, onClick = onDismiss)
                        .semantics { contentDescription = "关闭提示" }, contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.Close, null, Modifier.size(16.dp), tint = c.secondary)
                    }
                }
            }
        }
        when (arrowEdge) {
            GlassPopoverArrowEdge.Top -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                PopoverArrow(arrowEdge, fill); bubble()
            }
            GlassPopoverArrowEdge.Bottom -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                bubble(); PopoverArrow(arrowEdge, fill)
            }
            GlassPopoverArrowEdge.Left -> Row(verticalAlignment = Alignment.CenterVertically) {
                PopoverArrow(arrowEdge, fill); bubble()
            }
            GlassPopoverArrowEdge.Right -> Row(verticalAlignment = Alignment.CenterVertically) {
                bubble(); PopoverArrow(arrowEdge, fill)
            }
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// GlassDatePicker (Compact / Graphical / Wheel)
// ─────────────────────────────────────────────────────────────────────────────

enum class GlassDatePickerMode { Compact, Graphical, Wheel }

private val UTC: TimeZone = TimeZone.getTimeZone("UTC")

/** Converts a local-time instant to UTC midnight of its local calendar date (Material3 DatePicker convention). */
private fun localDateToUtcMillis(millis: Long): Long {
    // Already a UTC-midnight value (multiple of one day) -> keep it so normalization is idempotent.
    if (millis % 86_400_000L == 0L) return millis
    val local = Calendar.getInstance().apply { timeInMillis = millis }
    return Calendar.getInstance(UTC).apply {
        clear()
        set(local.get(Calendar.YEAR), local.get(Calendar.MONTH), local.get(Calendar.DAY_OF_MONTH), 0, 0, 0)
    }.timeInMillis
}

private fun utcDateMillis(year: Int, month: Int, day: Int): Long =
    Calendar.getInstance(UTC).apply { clear(); set(year, month - 1, day, 0, 0, 0) }.timeInMillis

private fun formatDate(millis: Long): String =
    SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).apply { timeZone = UTC }.format(Date(millis))

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GlassDatePicker(
    initialDateMillis: Long = System.currentTimeMillis(),
    onDateChanged: (Long) -> Unit,
    modifier: Modifier = Modifier,
    mode: GlassDatePickerMode = GlassDatePickerMode.Compact,
    title: String = "选择日期",
    minDateMillis: Long? = null,
    maxDateMillis: Long? = null,
) {
    val c = IdjThemeColors
    val normInitial = remember(initialDateMillis) { localDateToUtcMillis(initialDateMillis) }
    val normMin = remember(minDateMillis) { minDateMillis?.let(::localDateToUtcMillis) }
    val normMax = remember(maxDateMillis) { maxDateMillis?.let(::localDateToUtcMillis) }
    var dateMillis by remember { mutableStateOf(normInitial) }
    LaunchedEffect(normInitial) { if (normInitial != dateMillis) dateMillis = normInitial }
    val pickerColors = DatePickerDefaults.colors(
        containerColor = Color.Transparent,
        titleContentColor = c.text,
        headlineContentColor = c.text,
        weekdayContentColor = c.secondary,
        subheadContentColor = c.secondary,
        navigationContentColor = c.text,
        yearContentColor = c.text,
        currentYearContentColor = c.accent,
        selectedYearContentColor = c.onAccent,
        selectedYearContainerColor = c.accent,
        dayContentColor = c.text,
        selectedDayContentColor = c.onAccent,
        selectedDayContainerColor = c.accent,
        todayContentColor = c.accent,
        todayDateBorderColor = c.accent,
        dividerColor = c.hairline,
    )
    when (mode) {
        GlassDatePickerMode.Compact -> {
            var show by remember { mutableStateOf(false) }
            Row(
                modifier.fillMaxWidth().heightIn(min = 46.dp)
                    .glassPill(RoundedCornerShape(14.dp), dark = c.dark, accent = c.accent)
                    .clickable(role = Role.Button) { show = true }
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(Icons.Rounded.CalendarMonth, null, Modifier.size(19.dp), tint = c.accent)
                Text(formatDate(dateMillis), color = c.text, fontSize = 15.sp, modifier = Modifier.weight(1f))
                Text("更改", color = c.accent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            }
            if (show) {
                GlassDialog(onDismissRequest = { show = false }, title = title, contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp)) {
                    val state = rememberDatePickerState(
                        initialSelectedDateMillis = dateMillis,
                        selectableDates = object : androidx.compose.material3.SelectableDates {
                            override fun isSelectableDate(utcTimeMillis: Long): Boolean {
                                if (normMin != null && utcTimeMillis < normMin) return false
                                if (normMax != null && utcTimeMillis > normMax) return false
                                return true
                            }
                        },
                    )
                    DatePicker(state = state, colors = pickerColors, title = null, headline = null, showModeToggle = false)
                    Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End)) {
                        GlassButton("取消", tone = ButtonTone.Plain, onClick = { show = false })
                        GlassButton("确定", onClick = {
                            state.selectedDateMillis?.let { dateMillis = it; onDateChanged(it) }
                            show = false
                        })
                    }
                }
            }
        }
        GlassDatePickerMode.Graphical -> {
            key(normInitial) {
                val state = rememberDatePickerState(
                    initialSelectedDateMillis = normInitial,
                    selectableDates = object : androidx.compose.material3.SelectableDates {
                        override fun isSelectableDate(utcTimeMillis: Long): Boolean {
                            if (normMin != null && utcTimeMillis < normMin) return false
                            if (normMax != null && utcTimeMillis > normMax) return false
                            return true
                        }
                    },
                )
                LaunchedEffect(state.selectedDateMillis) {
                    val sel = state.selectedDateMillis
                    if (sel != null && sel != dateMillis) { dateMillis = sel; onDateChanged(sel) }
                }
                Box(modifier.fillMaxWidth().glassPill(RoundedCornerShape(22.dp), dark = c.dark, accent = c.accent)) {
                    DatePicker(state = state, colors = pickerColors, title = null, headline = null, showModeToggle = false)
                }
            }
        }
        GlassDatePickerMode.Wheel -> {
            WheelDatePicker(
                initialDateMillis = dateMillis,
                onDateChanged = { dateMillis = it; onDateChanged(it) },
                minDateMillis = normMin,
                maxDateMillis = normMax,
                modifier = modifier,
            )
        }
    }
}

@Composable
private fun WheelDatePicker(
    initialDateMillis: Long,
    onDateChanged: (Long) -> Unit,
    minDateMillis: Long? = null,
    maxDateMillis: Long? = null,
    modifier: Modifier = Modifier,
) {
    val c = IdjThemeColors
    val minCal = remember(minDateMillis) { minDateMillis?.let { Calendar.getInstance(UTC).apply { timeInMillis = it } } }
    val maxCal = remember(maxDateMillis) { maxDateMillis?.let { Calendar.getInstance(UTC).apply { timeInMillis = it } } }
    val rawMinYear = minCal?.get(Calendar.YEAR) ?: 1900
    val rawMaxYear = maxCal?.get(Calendar.YEAR) ?: 2100
    val minYear = min(rawMinYear, rawMaxYear)
    val maxYear = max(rawMinYear, rawMaxYear)
    val loMillis = minDateMillis
    val hiMillis = maxDateMillis
    val invalidBounds = loMillis != null && hiMillis != null && loMillis > hiMillis
    val startMillis = if (invalidBounds) initialDateMillis
        else initialDateMillis.coerceIn(loMillis ?: Long.MIN_VALUE, hiMillis ?: Long.MAX_VALUE)
    val cal = remember(startMillis) { Calendar.getInstance(UTC).apply { timeInMillis = startMillis } }
    val years = remember(minYear, maxYear) { (minYear..maxYear).toList() }
    var year by remember { mutableIntStateOf(cal.get(Calendar.YEAR)) }
    var month by remember { mutableIntStateOf(cal.get(Calendar.MONTH) + 1) }
    var day by remember { mutableIntStateOf(cal.get(Calendar.DAY_OF_MONTH)) }
    LaunchedEffect(startMillis) {
        val c = Calendar.getInstance(UTC).apply { timeInMillis = startMillis }
        val y = c.get(Calendar.YEAR); val m = c.get(Calendar.MONTH) + 1; val d = c.get(Calendar.DAY_OF_MONTH)
        if (y != year) year = y
        if (m != month) month = m
        if (d != day) day = d
    }
    val maxDay = remember(year, month) {
        Calendar.getInstance(UTC).run { clear(); set(year, month - 1, 1, 0, 0, 0); getActualMaximum(Calendar.DAY_OF_MONTH) }
    }
    LaunchedEffect(maxDay) { if (day > maxDay) day = maxDay }
    val days = remember(maxDay) { (1..maxDay).toList() }
    var first by remember { mutableStateOf(true) }
    LaunchedEffect(year, month, day) {
        if (first) { first = false; return@LaunchedEffect }
        val raw = utcDateMillis(year, month, day.coerceAtMost(maxDay))
        val clamped = if (invalidBounds) raw
            else raw.coerceIn(loMillis ?: Long.MIN_VALUE, hiMillis ?: Long.MAX_VALUE)
        onDateChanged(clamped)
    }
    Row(
        modifier.fillMaxWidth().glassPill(RoundedCornerShape(22.dp), dark = c.dark, accent = c.accent).padding(horizontal = 8.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        key(minYear, maxYear) {
            WheelColumn(years.map { "$it 年" }, years.indexOf(year).coerceAtLeast(0), Modifier.weight(1.3f)) { year = years.getOrElse(it) { year } }
        }
        WheelColumn((1..12).map { "${it} 月" }, month - 1, Modifier.weight(1f)) { month = it + 1 }
        key(maxDay) {
            WheelColumn(days.map { "$it 日" }, (day - 1).coerceIn(0, days.lastIndex), Modifier.weight(1f)) { day = (it + 1).coerceAtMost(maxDay) }
        }
    }
}

@Composable
private fun WheelColumn(
    items: List<String>,
    initialIndex: Int,
    modifier: Modifier = Modifier,
    onSelected: (Int) -> Unit,
) {
    val c = IdjThemeColors
    val state = rememberLazyListState(initialFirstVisibleItemIndex = initialIndex.coerceIn(0, (items.size - 1).coerceAtLeast(0)))
    val fling = rememberSnapFlingBehavior(state)
    val itemHeight = 40.dp
    val selected by remember(items.size) {
        derivedStateOf {
            val info = state.layoutInfo
            val center = (info.viewportStartOffset + info.viewportEndOffset) / 2
            info.visibleItemsInfo.minByOrNull { abs((it.offset + it.size / 2) - center) }?.index ?: initialIndex
        }
    }
    LaunchedEffect(selected) { if (selected != initialIndex && selected in items.indices) onSelected(selected) }
    LazyColumn(
        state = state,
        flingBehavior = fling,
        modifier = modifier.height(itemHeight * 5),
        contentPadding = PaddingValues(vertical = itemHeight * 2),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        itemsIndexed(items) { index, text ->
            val on = index == selected
            Box(Modifier.height(itemHeight).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text(
                    text,
                    color = if (on) c.text else c.secondary.copy(alpha = 0.55f),
                    fontSize = if (on) 16.sp else 14.sp,
                    fontWeight = if (on) FontWeight.Bold else FontWeight.Normal,
                    maxLines = 1,
                )
            }
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// GlassTextMagnifier (1.25x selection loupe)
// ─────────────────────────────────────────────────────────────────────────────

/**
 * Long-press + drag anywhere on the modified node to show a 1.25× magnifier loupe (API 28+).
 */
@SuppressLint("NewApi")
@Composable
fun Modifier.glassTextMagnifier(enabled: Boolean = true, zoom: Float = 1.25f): Modifier = composed {
    if (!enabled || Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return@composed this
    val view = LocalView.current
    val density = LocalDensity.current
    val safeZoom = if (zoom.isFinite() && zoom > 0f) zoom.coerceIn(1f, 3f) else 1.25f
    val magnifier = remember(view, safeZoom, density) {
        runCatching {
            val sizePx = with(density) { 112.dp.roundToPx() }
            val builder = Magnifier.Builder(view).setInitialZoom(safeZoom).setSize(sizePx, sizePx)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                builder.setCornerRadius(with(density) { 22.dp.toPx() })
                builder.setElevation(with(density) { 8.dp.toPx() })
            }
            builder.build()
        }.onFailure { android.util.Log.w("IDJ-GlassAdvanced", "magnifier unavailable", it) }.getOrNull()
    }
    var coords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    DisposableEffect(magnifier) { onDispose { runCatching { magnifier?.dismiss() } } }
    this
        .onGloballyPositioned { coords = it }
        .pointerInput(magnifier, enabled) {
            if (magnifier == null) return@pointerInput
            fun showAt(local: Offset) {
                val c = coords ?: return
                val win = c.localToWindow(local)
                val loc = IntArray(2)
                view.getLocationInWindow(loc)
                runCatching { magnifier.show(win.x - loc[0], win.y - loc[1]) }
            }
            detectDragGesturesAfterLongPress(
                onDragStart = { showAt(it) },
                onDrag = { change, _ -> change.consume(); showAt(change.position) },
                onDragEnd = { runCatching { magnifier.dismiss() } },
                onDragCancel = { runCatching { magnifier.dismiss() } },
            )
        }
}

// ─────────────────────────────────────────────────────────────────────────────
// GlassMorphSheet / GlassMorphTrigger (droplet morph from trigger anchor)
// ─────────────────────────────────────────────────────────────────────────────

data class GlassMorphAnchor(val bounds: IntRect)

enum class GlassSheetDetent(val fraction: Float) {
    Peek(0.34f),
    Half(0.56f),
    Full(0.92f),
    Fitted(0.62f),
}

/** Wraps a trigger and hands its window bounds to [content] so a [GlassMorphSheet] can morph out of it. */
@Composable
fun GlassMorphTrigger(
    modifier: Modifier = Modifier,
    content: @Composable (GlassMorphAnchor) -> Unit,
) {
    var anchor by remember { mutableStateOf(GlassMorphAnchor(IntRect.Zero)) }
    Box(
        modifier.onGloballyPositioned {
            if (it.isAttached) anchor = GlassMorphAnchor(it.boundsInWindow().toIntRect())
        },
    ) { content(anchor) }
}

/**
 * Modal glass sheet that morphs out of [anchor] (droplet-style bounds interpolation) to a multi-detent bottom sheet.
 * Drag the handle up/down to move between [detents] or past the threshold to dismiss.
 */
@Composable
fun GlassMorphSheet(
    visible: Boolean,
    onDismissRequest: () -> Unit,
    anchor: GlassMorphAnchor? = null,
    detents: List<GlassSheetDetent> = listOf(GlassSheetDetent.Half, GlassSheetDetent.Full),
    initialDetent: GlassSheetDetent = detents.firstOrNull() ?: GlassSheetDetent.Half,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val detentList = detents.ifEmpty { listOf(GlassSheetDetent.Half) }
    val c = IdjThemeColors
    val reduceMotion = LocalReduceMotion.current
    val progress = remember { Animatable(0f) }
    var keep by remember { mutableStateOf(visible) }
    var detentIndex by remember { mutableIntStateOf(detentList.indexOf(initialDetent).coerceAtLeast(0)) }
    var dragY by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(visible) {
        if (visible) {
            keep = true
            detentIndex = detentList.indexOf(initialDetent).coerceAtLeast(0)
            dragY = 0f
            progress.animateTo(
                targetValue = 1f,
                animationSpec = if (reduceMotion) tween(Motion.REDUCED_FADE) else spring(dampingRatio = 0.84f, stiffness = 420f),
            )
        } else if (keep) {
            progress.animateTo(targetValue = 0f, animationSpec = tween(if (reduceMotion) Motion.REDUCED_FADE else 200))
            keep = false
        }
    }
    if (!keep) return
    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        WindowGlass(14.dp, if (c.dark) 0.42f else 0.26f)
        val density = LocalDensity.current
        var rootOrigin by remember { mutableStateOf(Offset.Zero) }
        var rootSize by remember { mutableStateOf(IntSize.Zero) }
        Box(
            modifier.fillMaxSize().onGloballyPositioned {
                if (it.isAttached) {
                    rootOrigin = it.positionInWindow()
                    rootSize = it.size
                }
            },
        ) {
            if (rootSize.width <= 0 || rootSize.height <= 0) return@Box
            val detent = detentList.getOrElse(detentIndex) { detentList.last() }
            val targetTop = rootSize.height * (1f - detent.fraction)
            val a = anchor?.bounds
            val startLeft = if (a != null && a.width > 0) a.left - rootOrigin.x.roundToInt() else rootSize.width / 2 - 40
            val startTop = if (a != null && a.height > 0) a.top - rootOrigin.y.roundToInt() else rootSize.height - 160
            val startW = if (a != null && a.width > 0) a.width else 80
            val startH = if (a != null && a.height > 0) a.height else 80
            val startLeftF = startLeft.toFloat()
            val startTopF = startTop.toFloat()
            val startWF = startW.toFloat()
            val startHF = startH.toFloat()
            val targetTopF = targetTop
            val targetWF = rootSize.width.toFloat()
            val targetHF = (rootSize.height - targetTop).toFloat()
            val shape = RoundedCornerShape(28.dp)
            Column(
                Modifier
                    // Animate in layout/layer phase only: progress.value and dragY are NOT read in composition.
                    .layout { measurable, _ ->
                        val p = progress.value.coerceIn(0f, 1f)
                        val left = lerpFloat(startLeftF, 0f, p).roundToInt()
                        val top = lerpFloat(startTopF, targetTopF, p).roundToInt() + dragY.roundToInt()
                        val w = lerpFloat(startWF, targetWF, p).roundToInt().coerceAtLeast(1)
                        val h = lerpFloat(startHF, targetHF, p).roundToInt().coerceAtLeast(1)
                        val placeable = measurable.measure(Constraints.fixed(w, h))
                        layout(w, h) { placeable.place(left, top) }
                    }
                    .graphicsLayer { alpha = progress.value.coerceIn(0f, 1f) }
                    .overlaySurface(shape)
                    .navigationBarsPadding(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    Modifier.fillMaxWidth().height(28.dp)
                        .pointerInput(detentIndex) {
                            detectVerticalDragGestures(
                                onVerticalDrag = { change, amount -> change.consume(); dragY += amount },
                                onDragEnd = {
                                    val dismissPx = with(density) { 120.dp.toPx() }
                                    val stepPx = with(density) { 40.dp.toPx() }
                                    when {
                                        dragY > dismissPx -> { dragY = 0f; onDismissRequest() }
                                        dragY < -stepPx && detentIndex < detentList.lastIndex -> { detentIndex++; dragY = 0f }
                                        dragY > stepPx && detentIndex > 0 -> { detentIndex--; dragY = 0f }
                                        else -> dragY = 0f
                                    }
                                },
                                onDragCancel = { dragY = 0f },
                            )
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Box(Modifier.size(38.dp, 5.dp).clip(CircleShape).background(c.text.copy(alpha = 0.22f)))
                }
                Column(
                    Modifier.fillMaxWidth().weight(1f).padding(horizontal = 20.dp),
                    content = content,
                )
            }
        }
    }
}

private fun lerpFloat(a: Float, b: Float, t: Float): Float = a + (b - a) * t

private fun Rect.toIntRect(): IntRect =
    IntRect(left.roundToInt(), top.roundToInt(), right.roundToInt(), bottom.roundToInt())
