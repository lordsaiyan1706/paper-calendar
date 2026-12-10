package com.papercalendar.ui.theme

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.papercalendar.R
import com.papercalendar.model.HeadingFont
import com.papercalendar.model.ScriptFont
import com.papercalendar.render.Noise1D
import com.papercalendar.render.PaperSurface

object Paper {
    val Linen = Color(0xFFE4DDD2)
    val Ivory = Color(0xFFF0E8DB)
    val Core = Color(0xFFFBF8F2)
    val Ink = Color(0xFF2B2724)
    val Accent = Color(0xFF8E6C55)
    val Faint = Color(0xFF2B2724).copy(alpha = 0.55f)
    val Rule = Color(0xFF8E6C55).copy(alpha = 0.35f)

    val Bodoni = FontFamily(Font(R.font.bodoni_moda_medium))
    val Cormorant = FontFamily(Font(R.font.cormorant_garamond_medium))
    val CormorantSemi = FontFamily(Font(R.font.cormorant_garamond_semibold))
    val Playfair = FontFamily(Font(R.font.playfair_display_medium))
    val Lora = FontFamily(Font(R.font.lora_regular))
    val LoraMedium = FontFamily(Font(R.font.lora_medium))
    val DmSans = FontFamily(Font(R.font.dm_sans_medium))
    val Allura = FontFamily(Font(R.font.allura_regular))
    val Parisienne = FontFamily(Font(R.font.parisienne_regular))
    val GreatVibes = FontFamily(Font(R.font.great_vibes_regular))
    val Hand = FontFamily(Font(R.font.caveat_medium))

    fun heading(f: HeadingFont) = when (f) {
        HeadingFont.BODONI_MODA -> Bodoni
        HeadingFont.CORMORANT_GARAMOND -> CormorantSemi
        HeadingFont.PLAYFAIR_DISPLAY -> Playfair
    }

    fun script(f: ScriptFont) = when (f) {
        ScriptFont.ALLURA -> Allura
        ScriptFont.PARISIENNE -> Parisienne
        ScriptFont.GREAT_VIBES -> GreatVibes
    }

    val Label = TextStyle(fontFamily = DmSans, fontSize = 11.sp, letterSpacing = 2.2.sp, color = Accent)
    val Body = TextStyle(fontFamily = Lora, fontSize = 15.sp, color = Ink, lineHeight = 21.sp)
    val Small = TextStyle(fontFamily = DmSans, fontSize = 12.sp, color = Faint, letterSpacing = 0.3.sp)
    val Title = TextStyle(fontFamily = Bodoni, fontSize = 30.sp, color = Ink, letterSpacing = 1.5.sp)
    val Script = TextStyle(fontFamily = Allura, fontSize = 34.sp, color = Accent)
}

@Composable
fun PaperTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = lightColorScheme(
            primary = Paper.Accent, onPrimary = Paper.Core, background = Paper.Linen, surface = Paper.Ivory,
            onSurface = Paper.Ink, onBackground = Paper.Ink, secondary = Paper.Accent,
        ),
        content = content,
    )
}

/** A sheet whose bottom edge is torn, matching the widget. */
class TornEdgeShape(private val seed: Long = 11, private val depthDp: Float = 7f) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val depth = with(density) { depthDp.dp.toPx() }
        val unit = density.density
        val n = Noise1D(seed)
        val r = java.util.Random(seed)
        val p = Path()
        p.moveTo(0f, 0f)
        p.lineTo(size.width, 0f)
        var x = size.width
        while (x > 0f) {
            val y = size.height - depth + depth * (0.5f + 0.4f * n.fbm(x / (50f * unit)) + 0.1f * (r.nextFloat() - 0.5f))
            p.lineTo(x, y)
            x -= (1.5f + r.nextFloat() * 3f) * unit
        }
        p.lineTo(0f, size.height - depth * 0.5f)
        p.close()
        return Outline.Generic(p)
    }
}

/** A piece of ivory paper: grain texture, soft shadow, torn bottom. */
@Composable
fun PaperSheet(modifier: Modifier = Modifier, torn: Boolean = true, content: @Composable BoxScope.() -> Unit) {
    val shape = remember(torn) { if (torn) TornEdgeShape() else androidx.compose.foundation.shape.RoundedCornerShape(2.dp) }
    val grain = remember { ShaderBrush(ImageShader(PaperSurface.grainTile().asImageBitmap(), TileMode.Repeated, TileMode.Repeated)) }
    Box(
        modifier
            .shadow(6.dp, shape, ambientColor = Color(0xFF3A2A1A), spotColor = Color(0xFF3A2A1A))
            .clip(shape)
            .background(Paper.Ivory)
            .drawWithCache { onDrawWithContent { drawRect(grain); drawContent() } },
        content = content,
    )
}

@Composable
fun InkRule(modifier: Modifier = Modifier) {
    Canvas(modifier) {
        drawLine(Paper.Rule, androidx.compose.ui.geometry.Offset(0f, size.height / 2), androidx.compose.ui.geometry.Offset(size.width, size.height / 2), strokeWidth = 1.dp.toPx())
    }
}
