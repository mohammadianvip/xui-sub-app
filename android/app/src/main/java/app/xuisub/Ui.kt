package app.xuisub

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import kotlin.math.sin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream

// ---- palette ----
val Sky = Color(0xFF6EC8FF)
val Violet = Color(0xFF9B8CFF)
val Ink = Color(0xFF080B16)
val Surf = Color(0xFF11182A)
val Txt2 = Color(0xFFAAB3C5)
val Red = Color(0xFFFF6B7A)
val Green = Color(0xFF55D6A6)

// ---- typography: Estedad (variable font, weight axis) ----
@OptIn(ExperimentalTextApi::class)
val Estedad = FontFamily(listOf(400, 500, 600, 700, 800).map { w ->
    Font(R.font.estedad, FontWeight(w), variationSettings = FontVariation.Settings(FontVariation.weight(w)))
})
val AppTypography = Typography().let { t ->
    Typography(
        bodyLarge = t.bodyLarge.copy(fontFamily = Estedad), bodyMedium = t.bodyMedium.copy(fontFamily = Estedad),
        bodySmall = t.bodySmall.copy(fontFamily = Estedad), titleMedium = t.titleMedium.copy(fontFamily = Estedad),
        titleLarge = t.titleLarge.copy(fontFamily = Estedad), labelLarge = t.labelLarge.copy(fontFamily = Estedad),
        labelMedium = t.labelMedium.copy(fontFamily = Estedad), labelSmall = t.labelSmall.copy(fontFamily = Estedad)
    )
}

fun JSONArray.list(): List<JSONObject> = (0 until length()).map { getJSONObject(it) }
fun ltr(s: String) = "\u202A$s\u202C"
fun gb(b: Double) = ltr(if (b >= 1099511627776.0) "%.2f TB".format(b / 1099511627776.0) else "%.2f GB".format(b / 1073741824.0))
fun day(ms: Long) = java.text.SimpleDateFormat("yyyy-MM-dd").format(java.util.Date(ms))

fun jpeg(ctx: Context, u: Uri): ByteArray {
    val b = BitmapFactory.decodeStream(ctx.contentResolver.openInputStream(u))
    val s = minOf(1f, 1600f / maxOf(b.width, b.height))
    val r = Bitmap.createScaledBitmap(b, (b.width * s).toInt(), (b.height * s).toInt(), true)
    return ByteArrayOutputStream().also { r.compress(Bitmap.CompressFormat.JPEG, 80, it) }.toByteArray()
}

fun orderLabel(s: String) = when (s) { "pending" -> "در انتظار بررسی" to Violet; "approved" -> "تکمیل شد" to Green; else -> "لغو شده" to Red }
const val PHONE_RULE = "شماره تلفن باید با ۰ شروع شود و دقیقاً ۱۱ رقم باشد؛ مثال: 09141234567"
fun enDigits(s: String) = s.map { c -> when (c) { in '۰'..'۹' -> '0' + (c - '۰'); in '٠'..'٩' -> '0' + (c - '٠'); else -> c } }.joinToString("")
fun fa(m: String) = when {
    m.contains("invalid phone") -> PHONE_RULE
    m.contains("short password") -> "رمز عبور حداقل ۶ کاراکتر باشد."
    m.contains("email exists") -> "این شماره قبلا ثبت شده است."
    m.contains("not found") -> "کد وارد شده معتبر نیست."
    m.contains("resolve") || m.contains("timeout") || m.contains("connect") -> "ارتباط با سرور برقرار نشد."
    m.contains("wrong credentials") -> "شماره یا رمز اشتباه است."
    else -> m
}

// ---- background: slow living aurora ----
@Composable
fun Aurora() {
    val tr = rememberInfiniteTransition(label = "aur")
    val t by tr.animateFloat(0f, 1f, infiniteRepeatable(tween(12000, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "t")
    Canvas(Modifier.fillMaxSize()) {
        drawRect(Ink)
        fun blob(c: Color, x: Float, y: Float, r: Float) {
            val o = Offset(size.width * x, size.height * y)
            drawCircle(Brush.radialGradient(listOf(c.copy(.24f), Color.Transparent), o, r), r, o)
        }
        blob(Sky, .1f + .6f * t, .1f + .05f * t, size.width * .85f)
        blob(Violet, .95f - .7f * t, .5f + .08f * t, size.width * .95f)
        blob(Color(0xFF3A5BD9), .3f + .3f * t, .97f - .08f * t, size.width * .8f)
        // slow liquid ridges (water-like light lines)
        for (k in 0 until 7) {
            val p = Path(); val y0 = size.height * (.08f + .14f * k); val amp = size.height * (.03f + .008f * k); val ph = t * 5f + k * 1.3f
            p.moveTo(0f, y0 + amp * sin(ph))
            var x = 0f
            while (x <= size.width) { x += 14f; p.lineTo(x, y0 + amp * sin(ph + x / size.width * 6.5f + k) + amp * .45f * sin(ph * 1.7f + x / size.width * 14f)) }
            drawPath(p, Brush.horizontalGradient(listOf(Color.Transparent, Sky.copy(.18f), Violet.copy(.16f), Color.Transparent)), style = Stroke(width = 2f + k * .8f))
        }
    }
}

val Rim = Brush.linearGradient(listOf(Color(0x99FFFFFF), Color(0x286EC8FF), Color(0x33FF9AD5), Color(0x339B8CFF), Color(0x80FFFFFF)))

// liquid-glass surface: translucent body, top specular light and a rainbow rim
fun Modifier.glass(sh: Shape, tint: Color = Color.White, a: Float = .08f): Modifier = this.clip(sh)
    .background(Brush.linearGradient(listOf(tint.copy(a + .06f), tint.copy(a * .45f), tint.copy(a * .8f))))
    .drawBehind { drawRect(Brush.verticalGradient(listOf(Color.White.copy(.17f), Color.Transparent), endY = size.height * .38f)) }
    .border(1.dp, Rim, sh)

@Composable
fun Glass(m: Modifier = Modifier, pad: Dp = 16.dp, content: @Composable ColumnScope.() -> Unit) {
    Column(m.glass(RoundedCornerShape(24.dp)).padding(pad), content = content)
}

@Composable
private fun PressBox(m: Modifier, on: Boolean, f: () -> Unit, bg: Modifier, vp: Dp = 12.dp, content: @Composable BoxScope.() -> Unit) {
    val src = remember { MutableInteractionSource() }
    val down by src.collectIsPressedAsState()
    val sc by animateFloatAsState(if (down) .97f else 1f, tween(100), label = "p")
    Box(m.scale(sc).then(bg).clickable(interactionSource = src, indication = null, enabled = on, onClick = f).padding(horizontal = 18.dp, vertical = vp),
        contentAlignment = Alignment.Center, content = content)
}

@Composable
fun GBtn(t: String, m: Modifier = Modifier, on: Boolean = true, vp: Dp = 12.dp, f: () -> Unit) =
    PressBox(m, on, f, Modifier.glass(RoundedCornerShape(18.dp), if (on) Sky else Color.White, if (on) .26f else .05f), vp) {
        Text(t, color = if (on) Color.White else Txt2, fontWeight = FontWeight.SemiBold)
    }

@Composable
fun GhostBtn(t: String, m: Modifier = Modifier, on: Boolean = true, vp: Dp = 12.dp, f: () -> Unit) =
    PressBox(m, on, f, Modifier.glass(RoundedCornerShape(18.dp), Color.White, .07f), vp) {
        Text(t, color = if (on) Color.White else Txt2.copy(.5f), fontWeight = FontWeight.Medium)
    }

@Composable
fun DangerBtn(t: String, m: Modifier = Modifier, f: () -> Unit) =
    PressBox(m, true, f, Modifier.glass(RoundedCornerShape(18.dp), Red, .16f)) {
        Text(t, color = Color(0xFFFFC7CD), fontWeight = FontWeight.Medium)
    }

@Composable
fun Fld(v: String, l: String, m: Modifier = Modifier.fillMaxWidth(), pw: Boolean = false, ch: (String) -> Unit) =
    OutlinedTextField(
        v, ch, m, label = { Text(l) }, singleLine = true, shape = RoundedCornerShape(18.dp),
        visualTransformation = if (pw) PasswordVisualTransformation() else VisualTransformation.None,
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = Sky, unfocusedBorderColor = Color.White.copy(.24f),
            focusedLabelColor = Sky, unfocusedLabelColor = Txt2,
            focusedTextColor = Color.White, unfocusedTextColor = Color.White, cursorColor = Sky,
            focusedContainerColor = Color.White.copy(.08f), unfocusedContainerColor = Color.White.copy(.05f)
        )
    )

@Composable
fun UsageBar(frac: Float?) {
    var go by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { delay(200); go = true }
    val a by animateFloatAsState(if (go) (frac ?: 1f).coerceIn(0f, 1f) else 0f, tween(1200), label = "u")
    val sh = RoundedCornerShape(50)
    Box(Modifier.fillMaxWidth().height(8.dp).clip(sh).background(Color.White.copy(.08f))) {
        Box(Modifier.fillMaxWidth(a).fillMaxHeight().clip(sh)
            .background(Brush.horizontalGradient(listOf(Sky, Violet).map { it.copy(alpha = if (frac == null) .45f else 1f) })))
    }
}

@Composable
fun AnimNum(target: Float, unit: String, size: androidx.compose.ui.unit.TextUnit = 34.sp) {
    var go by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { delay(150); go = true }
    val n by animateFloatAsState(if (go) target else 0f, tween(1300), label = "n")
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text("%.2f".format(n), fontSize = size, fontWeight = FontWeight.Bold)
            Spacer(Modifier.width(5.dp)); Text(unit, fontSize = 14.sp, color = Txt2, modifier = Modifier.padding(bottom = 6.dp))
        }
    }
}

@Composable
fun Appear(i: Int = 0, content: @Composable () -> Unit) {
    var on by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { delay(i * 80L); on = true }
    AnimatedVisibility(on, enter = fadeIn(tween(380)) + slideInVertically(tween(380)) { it / 8 }) { content() }
}

@Composable
fun StatusBadge(t: String, c: Color) = Row(verticalAlignment = Alignment.CenterVertically) {
    Box(Modifier.size(7.dp).clip(RoundedCornerShape(50)).background(c)); Spacer(Modifier.width(6.dp))
    Text(t, color = c, fontSize = 12.sp, fontWeight = FontWeight.Medium)
}

@Composable
fun StatCard(t: String, v: String, m: Modifier = Modifier) = Glass(m, 12.dp) {
    Text(t, fontSize = 11.sp, color = Txt2); Spacer(Modifier.height(2.dp))
    Text(v, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
}

@Composable
fun GlassNav(items: List<Pair<String, ImageVector>>, sel: Int, on: (Int) -> Unit) {
    Row(Modifier.padding(horizontal = 36.dp, vertical = 10.dp).fillMaxWidth().glass(RoundedCornerShape(28.dp), Color.White, .07f).padding(4.dp)) {
        items.forEachIndexed { i, (t, ic) ->
            val a = i == sel
            val shape = RoundedCornerShape(24.dp)
            Row(Modifier.weight(1f).let { if (a) it.glass(shape, Sky, .22f) else it.clip(shape) }.clickable { on(i) }.padding(vertical = 9.dp),
                horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                Icon(ic, t, Modifier.size(20.dp), tint = if (a) Color.White else Txt2)
                if (a) { Spacer(Modifier.width(6.dp)); Text(t, fontSize = 12.sp, color = Color.White, fontWeight = FontWeight.Medium) }
            }
        }
    }
}

@Composable
fun PlanCard(p: JSONObject, canRenew: Boolean, buy: () -> Unit, renew: () -> Unit) {
    val g = p.getDouble("gb"); val d = p.getInt("days")
    Glass(Modifier.fillMaxWidth(), 12.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(if (g > 0) ltr("${if (g % 1.0 == 0.0) g.toInt().toString() else g.toString()} GB") else "نامحدود", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Sky)
                Text(if (d > 0) "$d روز" else "بدون انقضا", fontSize = 11.sp, color = Txt2)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text("%,d".format(p.getLong("price")), fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                Text("تومان", fontSize = 10.sp, color = Txt2)
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GBtn("خرید", Modifier.weight(1f), true, 8.dp, buy)
            GhostBtn("تمدید", Modifier.weight(1f), canRenew, 8.dp, renew)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddSheet(close: () -> Unit, done: () -> Unit) {
    val sc = rememberCoroutineScope()
    var code by remember { mutableStateOf("") }; var err by remember { mutableStateOf("") }; var busy by remember { mutableStateOf(false) }
    ModalBottomSheet(close, containerColor = Surf, contentColor = Color.White) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 28.dp)) {
            Text("افزودن اشتراک جدید", fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Text("کد اشتراک خود را وارد کنید.", color = Txt2, fontSize = 13.sp)
            Spacer(Modifier.height(14.dp)); Fld(code, "کد اشتراک") { code = it }
            if (err.isNotEmpty()) Text(err, color = Red, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
            Spacer(Modifier.height(14.dp))
            GBtn(if (busy) "در حال بررسی..." else "افزودن اشتراک", Modifier.fillMaxWidth(), !busy && code.isNotBlank()) {
                sc.launch {
                    busy = true; err = ""
                    try { Api.json("POST", "/user/link", JSONObject().put("code", code.trim())); done() } catch (e: Exception) { err = fa(e.message ?: "") }
                    busy = false
                }
            }
        }
    }
}

@Composable
fun DeleteDialog(close: () -> Unit, ok: () -> Unit) = AlertDialog(
    close, containerColor = Surf, titleContentColor = Color.White, textContentColor = Txt2,
    title = { Text("حذف اشتراک؟") }, text = { Text("آیا مطمئن هستید که می‌خواهید این اشتراک را حذف کنید؟") },
    confirmButton = { TextButton(ok) { Text("حذف اشتراک", color = Red) } },
    dismissButton = { TextButton(close) { Text("انصراف", color = Txt2) } }
)

@Composable
fun Splash() {
    var go by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { go = true }
    val a by animateFloatAsState(if (go) 1f else 0f, tween(900), label = "a")
    val s by animateFloatAsState(if (go) 1f else .92f, tween(900), label = "s")
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(300.dp).alpha(a)) {
            drawCircle(Brush.radialGradient(listOf(Violet.copy(.28f), Sky.copy(.12f), Color.Transparent), center, size.width / 2), size.width / 2, center)
        }
        Column(Modifier.alpha(a).scale(s), horizontalAlignment = Alignment.CenterHorizontally) {
            Image(painterResource(R.drawable.logo), null, Modifier.width(210.dp))
            Spacer(Modifier.height(10.dp))
            Text("technovpn", color = Txt2, fontSize = 14.sp, letterSpacing = 3.sp)
        }
    }
}

fun rate(b: Double) = if (b >= 1048576) "%.2f MB/s".format(b / 1048576) else "%.2f KB/s".format(b / 1024)

// pulsing dot while online, still dot while offline (like the panel)
@Composable
fun PulseDot(on: Boolean) {
    val c = if (on) Green else Txt2.copy(.6f)
    val tr = rememberInfiniteTransition(label = "pd")
    val k by tr.animateFloat(0f, 1f, infiniteRepeatable(tween(1400, easing = LinearOutSlowInEasing), RepeatMode.Restart), label = "k")
    Box(Modifier.size(15.dp), contentAlignment = Alignment.Center) {
        if (on) Box(Modifier.size((7 + 8 * k).dp).clip(CircleShape).background(c.copy(alpha = .55f * (1f - k))))
        Box(Modifier.size(7.dp).clip(CircleShape).background(c))
    }
}

@Composable
fun SpeedChip(up: Double, down: Double) {
    val a by animateFloatAsState(up.toFloat(), tween(700), label = "su")
    val d by animateFloatAsState(down.toFloat(), tween(700), label = "sd")
    val sh = RoundedCornerShape(14.dp)
    Column(Modifier.clip(sh).background(Sky.copy(.09f)).border(1.dp, Sky.copy(.2f), sh).padding(horizontal = 10.dp, vertical = 4.dp)) {
        Text(ltr("↑ ${rate(a.toDouble())}"), fontSize = 11.sp, color = Violet, fontWeight = FontWeight.Medium)
        Text(ltr("↓ ${rate(d.toDouble())}"), fontSize = 11.sp, color = Sky, fontWeight = FontWeight.Medium)
    }
}
