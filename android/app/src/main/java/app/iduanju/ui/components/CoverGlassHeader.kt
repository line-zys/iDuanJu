package app.iduanju.ui.components

import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.heading
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBackIos
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.iduanju.ui.theme.IdjThemeColors

/** 封面页顶栏的白色标题阴影，保证压在模糊封面上仍然清晰。 */
private val CoverTitleShadow = Shadow(Color.Black.copy(alpha = 0.42f), Offset(0f, 1f), blurRadius = 8f)

/** 参考图那种「圆形玻璃片」按钮：半透明底色 + 细白亮边 + 阴影，可叠在模糊封面上。 */
@Composable
fun CoverCircleButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    backdrop: GlassBackdropState? = null,
    size: Dp = 44.dp,
    iconSize: Dp = 20.dp,
    enabled: Boolean = true,
    tint: Color = Color.White,
) {
    val shape = CircleShape
    val surface = if (backdrop != null && GlassRenderSafety.canUseBackdropBlur &&
        currentGlassMaterial() == GlassMaterial.LIQUID && GlassStylePref.blurMode != GlassBlurMode.OFF
    ) {
        Modifier.liquidGlass(
            backdrop = backdrop,
            shape = shape,
            dark = true,
            tint = Color.White.copy(alpha = 0.06f),
            shadow = true,
            shadowRadius = 10.dp,
            fallbackAlpha = 0.46f,
        )
    } else {
        Modifier
            .shadow(10.dp, shape, ambientColor = Color.Black.copy(alpha = 0.28f), spotColor = Color.Black.copy(alpha = 0.28f))
            .clip(shape)
            .background(Color.Black.copy(alpha = 0.24f))
            .background(Color.White.copy(alpha = 0.10f))
            .border(0.8.dp, Color.White.copy(alpha = 0.22f), shape)
    }
    Box(
        modifier
            .size(size)
            // 禁用态透明度必须包在玻璃/阴影外层，否则只淡化图标、圆底照样完整显示。
            .graphicsAlpha(if (enabled) 1f else 0.4f)
            .then(surface)
            .pressClick(0.92f, enabled = enabled, label = label, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(iconSize))
    }
}

private fun Modifier.graphicsAlpha(a: Float) = this.then(
    Modifier.graphicsLayer { alpha = a }
)

/**
 * 有封面页面的悬浮顶栏：不画整条底色，只放「圆形玻璃返回按钮 + 白色标题 (+ trailing)」。
 * 标题居中，滚动吸顶后可选在标题后垫一枚玻璃胶囊保证可读性（而不是铺一条黑底）。
 */
@Composable
fun CoverGlassNavBar(
    title: String,
    onBack: (() -> Unit)?,
    modifier: Modifier = Modifier,
    backdrop: GlassBackdropState? = null,
    titleAlpha: Float = 1f,
    pinned: Boolean = false,
    titleColor: Color = Color.White,
    heroTitleColor: Color = Color.White,
    trailing: @Composable RowScope.() -> Unit = {},
) {
    val c = IdjThemeColors
    val pillAlpha by animateFloatAsState(if (pinned) 1f else 0f, label = "coverNavPill")
    val animatedTitleColor by animateColorAsState(if (pinned) titleColor else heroTitleColor, label = "coverNavTitle")
    Box(modifier.fillMaxWidth().statusBarsPadding()) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (onBack != null) {
                CoverCircleButton(
                    IconsAutoBack, "返回", onBack,
                    backdrop = backdrop,
                )
            } else Spacer(Modifier.size(44.dp))
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                if (title.isNotBlank() && titleAlpha > 0.01f) {
                    val pill = if (pinned || pillAlpha > 0.01f) {
                        Modifier.clearGlassSurface(CircleShape, backdrop = backdrop, shadowElevation = 10.dp)
                            .graphicsAlpha(pillAlpha)
                    } else Modifier
                    Text(
                        title,
                        modifier = pill
                            .then(if (pinned || pillAlpha > 0.01f) Modifier.padding(horizontal = 16.dp, vertical = 7.dp) else Modifier)
                            .graphicsAlpha(titleAlpha)
                            .semantics { heading() },
                        color = animatedTitleColor,
                        fontSize = 18.sp,
                        lineHeight = 22.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = TextStyle(shadow = CoverTitleShadow),
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), content = trailing)
        }
    }
}

private val IconsAutoBack = Icons.AutoMirrored.Rounded.ArrowBackIos

/** 有封面页的头部模糊封面背景（含上下渐隐，底部融进页面背景）。 */
@Composable
fun CoverHeaderBackdrop(
    coverUrl: String?,
    modifier: Modifier = Modifier,
    alpha: Float = 1f,
    bottomColor: Color = IdjThemeColors.bg,
) {
    if (coverUrl.isNullOrBlank() || alpha <= 0.01f) return
    Box(modifier) {
        BlurredCover(coverUrl, Modifier.matchParentSize(), alpha = alpha)
        Box(
            Modifier.matchParentSize().background(
                Brush.verticalGradient(
                    0f to Color.Black.copy(alpha = 0.30f),
                    0.42f to Color.Black.copy(alpha = 0.08f),
                    0.78f to bottomColor.copy(alpha = 0.74f),
                    1f to bottomColor,
                ),
            ),
        )
    }
}
