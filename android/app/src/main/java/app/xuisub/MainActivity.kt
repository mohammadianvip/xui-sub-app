package app.xuisub

import android.content.SharedPreferences
import android.graphics.BitmapFactory
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.zIndex
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.max

const val DAY = 86400000L
const val DEFAULT_BASE = "http://sub1.technokurd.ir:8080"

class MainActivity : ComponentActivity() {
    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                MaterialTheme(colorScheme = darkColorScheme(primary = Sky), typography = AppTypography) {
                    Surface(color = Color.Transparent, contentColor = Color.White) { App(getSharedPreferences("a", 0)) }
                }
            }
        }
    }
}

@Composable
fun App(sp: SharedPreferences) {
    remember { Api.base = sp.getString("base2", DEFAULT_BASE) ?: DEFAULT_BASE; Api.token = sp.getString("token", "") ?: ""; 0 }
    var role by remember { mutableStateOf(sp.getString("role", null)) }
    var logo by remember { mutableStateOf<ImageBitmap?>(null) }
    var logoVer by remember { mutableIntStateOf(0) }
    LaunchedEffect(role, logoVer) {
        logo = try { val b = Api.bytes("/logo"); BitmapFactory.decodeByteArray(b, 0, b.size).asImageBitmap() } catch (e: Exception) { null }
    }
    var splash by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) { delay(1700); splash = false }
    val out = { sp.edit().clear().apply(); Api.token = ""; role = null }
    Box(Modifier.fillMaxSize()) {
        Aurora()
        Box(Modifier.systemBarsPadding().fillMaxSize()) {
            if (splash) Splash() else when (role) {
                null -> AuthScreen(sp, logo) { role = sp.getString("role", null) }
                "admin" -> AdminApp(out) { logoVer++ }
                else -> UserApp(logo, out)
            }
        }
    }
}

@Composable
fun AuthScreen(sp: SharedPreferences, logo: ImageBitmap?, done: () -> Unit) {
    val sc = rememberCoroutineScope()
    var base by remember { mutableStateOf(sp.getString("base2", DEFAULT_BASE) ?: DEFAULT_BASE) }
    var showSrv by remember { mutableStateOf(false) }
    var em by remember { mutableStateOf("") }; var pw by remember { mutableStateOf("") }
    var admin by remember { mutableStateOf(false) }; var err by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    fun submit(path: String) = sc.launch {
        busy = true; err = ""
        if (path == "/auth/register" && !Regex("^0\\d{10}$").matches(enDigits(em.trim()))) { err = PHONE_RULE; busy = false; return@launch }
        try {
            Api.base = base.trim(); Api.token = ""
            val r = JSONObject(Api.json("POST", path, JSONObject().put("email", enDigits(em.trim())).put("password", pw).put("role", "user")))
            Api.token = r.getString("token")
            sp.edit().putString("base2", Api.base).putString("token", Api.token).putString("role", r.getString("role")).apply()
            done()
        } catch (e: Exception) { err = e.message ?: "خطا" }
        busy = false
    }
    Column(Modifier.fillMaxSize().padding(20.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        val lp = Modifier.pointerInput(Unit) { detectTapGestures(onLongPress = { showSrv = !showSrv }) }
        if (logo != null) Image(logo, null, Modifier.width(190.dp).then(lp))
        else { Image(painterResource(R.drawable.logo), null, Modifier.width(190.dp)); Text("technovpn", fontSize = 15.sp, letterSpacing = 3.sp, color = Sky, modifier = lp) }
        Spacer(Modifier.height(16.dp))
        Glass(Modifier.fillMaxWidth()) {
            if (showSrv) { Fld(base, "آدرس سرور (فقط مدیر)") { base = it }; Spacer(Modifier.height(8.dp)) }
            Text("مثال: 09141234567", fontSize = 12.sp, color = Txt2, modifier = Modifier.padding(bottom = 4.dp))
            Fld(em, "شماره تلفن (مدیر: نام کاربری)") { em = it }
            Spacer(Modifier.height(8.dp)); Fld(pw, "رمز عبور", pw = true) { pw = it }
            Spacer(Modifier.height(10.dp))
            Column(Modifier.padding(top = 10.dp)) {
                listOf("شماره باید با ۰ شروع شود (مثال: 09141234567).", "شماره باید دقیقاً ۱۱ رقم باشد.", "فقط عدد وارد کنید.").forEach { n ->
                    Row { Text("* ", color = Red, fontWeight = FontWeight.Bold, fontSize = 13.sp); Text(n, fontSize = 12.sp, color = Txt2) }
                }
            }
            if (err.isNotEmpty()) Text(fa(err), color = Red, modifier = Modifier.padding(top = 6.dp))
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                GBtn("ورود", Modifier.weight(1f), !busy) { submit("/auth/login") }
                GBtn("ثبت‌نام", Modifier.weight(1f), !busy) { submit("/auth/register") }
            }
        }
    }
}

@Composable
fun UserApp(logo: ImageBitmap?, out: () -> Unit) {
    val sc = rememberCoroutineScope(); val ctx = LocalContext.current
    var tab by remember { mutableIntStateOf(0) }; var rl by remember { mutableIntStateOf(0) }
    var subs by remember { mutableStateOf(listOf<JSONObject>()) }
    var target by remember { mutableStateOf<String?>(null) }
    val usage = subs.firstOrNull()
    val hist = remember { mutableMapOf<String, ArrayDeque<Triple<Long, Double, Double>>>() }
    var speeds by remember { mutableStateOf(mapOf<String, Pair<Double, Double>>()) }
    fun track(list: List<JSONObject>) {
        val now = System.currentTimeMillis(); val out = mutableMapOf<String, Pair<Double, Double>>()
        for (s in list) {
            if (s.optBoolean("missing")) continue
            val e = s.getString("email"); val q = hist.getOrPut(e) { ArrayDeque() }
            q.addLast(Triple(now, s.getDouble("up"), s.getDouble("down")))
            while (q.size > 1 && now - q.first().first > 14000) q.removeFirst()
            val a = q.first(); val b = q.last(); val dt = (b.first - a.first) / 1000.0
            out[e] = if (dt >= 3 && s.getBoolean("online")) max(0.0, (b.second - a.second) / dt) to max(0.0, (b.third - a.third) / dt) else 0.0 to 0.0
        }
        speeds = out
    }
    var plans by remember { mutableStateOf(listOf<JSONObject>()) }
    var orders by remember { mutableStateOf(listOf<JSONObject>()) }
    var cards by remember { mutableStateOf(listOf<JSONObject>()) }
    var pay by remember { mutableStateOf<Pair<JSONObject, String>?>(null) }
    val holder = remember { arrayOfNulls<Pair<JSONObject, String>>(1) }
    if (pay != null) holder[0] = pay
    var codes by remember { mutableStateOf<String?>(null) }
    val cHolder = remember { arrayOfNulls<String>(1) }
    if (codes != null) cHolder[0] = codes
    BackHandler(enabled = pay != null || codes != null || tab != 0) { if (pay != null) pay = null else if (codes != null) codes = null else tab = 0 }
    var err by remember { mutableStateOf("") }
    var showAdd by remember { mutableStateOf(false) }; var delTarget by remember { mutableStateOf<String?>(null) }; var toast by remember { mutableStateOf("") }
    LaunchedEffect(toast) { if (toast.isNotEmpty()) { delay(2400); toast = "" } }
    LaunchedEffect(tab, pay) {
        while (tab == 0 && pay == null) {
            delay(4000)
            try { subs = JSONArray(Api.json("GET", "/user/subs")).list(); track(subs) } catch (e: Exception) { }
        }
    }
    LaunchedEffect(rl) {
        try {
            subs = try { JSONArray(Api.json("GET", "/user/subs")).list() } catch (e: Exception) { if (e.message == "unauthorized") out(); emptyList() }
            track(subs)
            plans = JSONArray(Api.json("GET", "/plans")).list()
            orders = JSONArray(Api.json("GET", "/user/orders")).list()
            cards = JSONArray(Api.json("GET", "/cards")).list()
        } catch (e: Exception) { err = e.message ?: "" }
    }
    if (showAdd) AddSheet({ showAdd = false }) { showAdd = false; toast = "اشتراک با موفقیت اضافه شد."; rl++ }
    if (delTarget != null) DeleteDialog({ delTarget = null }) {
        sc.launch {
            try { Api.json("DELETE", "/user/subs/" + java.net.URLEncoder.encode(delTarget!!, "UTF-8").replace("+", "%20")); toast = "اشتراک با موفقیت حذف شد."; rl++ }
            catch (e: Exception) { toast = fa(e.message ?: "") }
            delTarget = null
        }
    }
    Scaffold(containerColor = Color.Transparent, bottomBar = {
        if (pay == null && codes == null) GlassNav(listOf("داشبورد" to Icons.Outlined.Home, "خرید اشتراک" to Icons.Outlined.ShoppingCart, "تنظیمات" to Icons.Outlined.Settings), tab) { tab = it }
    }) { pad ->
        Box(Modifier.padding(pad).padding(16.dp)) {
            if (toast.isNotEmpty()) Box(Modifier.align(Alignment.BottomCenter).zIndex(1f)) {
                Appear(0) {
                    val good = toast.contains("موفقیت") || toast.contains("کپی شد")
                    val sh = RoundedCornerShape(16.dp)
                    Row(Modifier.clip(sh).background(if (good) Green.copy(.18f) else Surf.copy(.95f)).border(1.dp, if (good) Green.copy(.55f) else Color.White.copy(.15f), sh).padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (good) { Text("✓", color = Green, fontWeight = FontWeight.Bold, fontSize = 16.sp); Spacer(Modifier.width(8.dp)) }
                        Text(toast, fontSize = 13.sp)
                    }
                }
            }
            AnimatedContent(if (pay != null) 9 else if (codes != null) 8 else tab, transitionSpec = {
                (fadeIn(tween(380)) + slideInVertically(tween(380)) { it / 10 }) togetherWith fadeOut(tween(160))
            }, label = "tab") { t ->
                when (t) {
                    0 -> Dashboard(subs, speeds, logo, { showAdd = true }, { delTarget = it }, { codes = it }) { target = it; tab = 1 }
                    1 -> Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        val tgt = target ?: subs.firstOrNull()?.optString("email")
                        if (subs.size > 1 && tgt != null) Text("تمدید برای: $tgt", fontSize = 12.sp, color = Txt2)
                        plans.forEachIndexed { i, p -> Appear(i) { PlanCard(p, usage != null, { pay = p to "buy" }, { pay = p to "renew" }) } }
                        if (plans.isEmpty()) Text("هنوز اشتراکی تعریف نشده", color = Color.White.copy(.6f))
                    }
                    8 -> CodesScreen(cHolder[0] ?: "", { codes = null }) { toast = it }
                    9 -> { val pp = holder[0]!!; PayScreen(pp.first, pp.second, target ?: subs.firstOrNull()?.optString("email"), subs.map { it.optString("email") }, cards, { pay = null }) { pay = null; tab = 2; rl++ } }
                    else -> Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Glass(Modifier.fillMaxWidth()) { Text("سفارش‌های من", fontWeight = FontWeight.Bold)
                            orders.forEach { o -> val (l, c) = orderLabel(o.getString("status")); Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) { Text(o.getString("title"), Modifier.weight(1f), color = Color.White.copy(.8f)); StatusBadge(l, c) } }
                            if (orders.isEmpty()) Text("هنوز سفارشی ثبت نکرده‌اید. از بخش خرید اشتراک شروع کنید.", color = Color.White.copy(.6f)) }
                        DangerBtn("خروج از حساب", Modifier.fillMaxWidth()) { out() }
                    }
                }
            }
        }
    }
}

@Composable
fun SubCard(u: JSONObject, speed: Pair<Double, Double>?, remove: () -> Unit, codes: () -> Unit, renew: () -> Unit) {
    val missing = u.optBoolean("missing")
    val online = !missing && u.optBoolean("online")
    val st = u.optString("status")
    val (stText, stCol) = when { missing -> "در پنل پیدا نشد" to Txt2; st == "active" -> "فعال" to Green; st == "expired" -> "منقضی" to Red; else -> "غیرفعال" to Red }
    Glass(Modifier.fillMaxWidth(), 14.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(u.getString("email"), fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    PulseDot(online); Spacer(Modifier.width(6.dp))
                    Text(stText, fontSize = 12.sp, color = stCol, fontWeight = FontWeight.Medium)
                    Spacer(Modifier.width(8.dp))
                    Text(if (online) "آنلاین" else "آفلاین", fontSize = 11.sp, color = if (online) Green else Txt2)
                }
            }
            if (!missing) Text("کدها", Modifier.clickable { codes() }.padding(8.dp), fontSize = 12.sp, color = Violet, fontWeight = FontWeight.Medium)
            if (!missing) Text("تمدید", Modifier.clickable { renew() }.padding(8.dp), fontSize = 12.sp, color = Sky, fontWeight = FontWeight.Medium)
            Text("حذف", Modifier.clickable { remove() }.padding(8.dp), fontSize = 12.sp, color = Red, fontWeight = FontWeight.Medium)
        }
        if (!missing) {
            val total = u.getDouble("total"); val used = u.getDouble("up") + u.getDouble("down")
            val exp = u.getLong("expiry")
            val left = if (exp > 0) max(0L, (exp - System.currentTimeMillis()) / DAY) else -1L
            Spacer(Modifier.height(6.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    AnimNum((used / 1073741824.0).toFloat(), "GB", 24.sp)
                    Text("مصرف شده", fontSize = 11.sp, color = Txt2)
                }
                if (online && speed != null) SpeedChip(speed.first, speed.second)
            }
            Spacer(Modifier.height(8.dp)); UsageBar(if (total > 0) (used / total).toFloat() else null)
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth()) {
                Text(if (total > 0) "باقی‌مانده ${gb(max(0.0, total - used))}" else "باقی‌مانده نامحدود", Modifier.weight(1f), fontSize = 12.sp, color = Txt2)
                Text(if (left >= 0) "اعتبار $left روز" else "اعتبار نامحدود", fontSize = 12.sp, color = Txt2)
            }
        }
    }
}

@Composable
fun Dashboard(subs: List<JSONObject>, speeds: Map<String, Pair<Double, Double>>, logo: ImageBitmap?, add: () -> Unit, remove: (String) -> Unit, codes: (String) -> Unit, renew: (String) -> Unit) {
    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Appear(0) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                if (logo != null) { Image(logo, null, Modifier.size(40.dp).clip(CircleShape)); Spacer(Modifier.width(10.dp)) }
                Column(Modifier.weight(1f)) {
                    Text("سلام", fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                    Text(if (subs.isEmpty()) "اشتراکی متصل نیست" else "${subs.size} اشتراک", fontSize = 12.sp, color = Txt2)
                }
            }
        }
        if (subs.isEmpty()) {
            Appear(1) {
                Glass(Modifier.fillMaxWidth(), 20.dp) {
                    Text("هنوز اشتراکی اضافه نکرده‌اید", fontWeight = FontWeight.SemiBold)
                    Text("کد اشتراک خود را وارد کنید تا مصرف و اعتبار را ببینید.", color = Txt2, fontSize = 13.sp)
                    Spacer(Modifier.height(14.dp)); GBtn("+  افزودن کد اشتراک", Modifier.fillMaxWidth()) { add() }
                }
            }
        } else {
            subs.forEachIndexed { i, s -> Appear(i + 1) { SubCard(s, speeds[s.getString("email")], { remove(s.getString("email")) }, { codes(s.getString("email")) }, { renew(s.getString("email")) }) } }
            Appear(subs.size + 1) { GBtn("+  افزودن کد اشتراک", Modifier.fillMaxWidth()) { add() } }
        }
    }
}

fun linkLabel(l: String): String {
    val tag = l.substringAfter('#', "").let { runCatching { java.net.URLDecoder.decode(it, "UTF-8") }.getOrDefault(it) }
    val ps = if (tag.isEmpty() && l.startsWith("vmess://")) runCatching { JSONObject(String(android.util.Base64.decode(l.removePrefix("vmess://").substringBefore('#'), android.util.Base64.DEFAULT))).optString("ps") }.getOrDefault("") else tag
    return l.substringBefore("://").uppercase() + if (ps.isNotEmpty()) " · $ps" else ""
}

@Composable
fun CodeCard(title: String, value: String, toast: (String) -> Unit) {
    val clip = LocalClipboardManager.current
    var qr by remember { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(value) {
        qr = try { val b = Api.bytes("/user/qr?t=" + java.net.URLEncoder.encode(value, "UTF-8")); BitmapFactory.decodeByteArray(b, 0, b.size).asImageBitmap() } catch (e: Exception) { null }
    }
    Glass(Modifier.fillMaxWidth()) {
        Text(title, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
        Spacer(Modifier.height(6.dp))
        Text(ltr(value), fontSize = 11.sp, color = Txt2, maxLines = 2, overflow = TextOverflow.Ellipsis)
        val q = qr
        if (q != null) { Spacer(Modifier.height(10.dp)); Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { Image(q, null, Modifier.size(190.dp).clip(RoundedCornerShape(14.dp))) } }
        Spacer(Modifier.height(10.dp))
        GhostBtn("کپی", Modifier.fillMaxWidth()) { clip.setText(AnnotatedString(value)); toast("کپی شد.") }
    }
}

@Composable
fun CodesScreen(email: String, back: () -> Unit, toast: (String) -> Unit) {
    var data by remember { mutableStateOf<JSONObject?>(null) }; var err by remember { mutableStateOf("") }
    LaunchedEffect(email) {
        try { data = JSONObject(Api.json("GET", "/user/links?email=" + java.net.URLEncoder.encode(email, "UTF-8"))) } catch (e: Exception) { err = fa(e.message ?: "") }
    }
    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Glass(Modifier.fillMaxWidth()) { Text("کدهای اتصال", fontSize = 18.sp, fontWeight = FontWeight.Bold); Text(email, fontSize = 12.sp, color = Txt2) }
        if (err.isNotEmpty()) Text(err, color = Red)
        val d = data
        if (d != null) {
            val items = mutableListOf<Pair<String, String>>()
            d.optJSONArray("links")?.let { a -> for (i in 0 until a.length()) items.add(linkLabel(a.getString(i)) to a.getString(i)) }
            if (items.isEmpty()) Text("کدی از پنل دریافت نشد.", color = Txt2)
            items.forEach { (t, v) -> CodeCard(t, v, toast) }
        }
        GhostBtn("بازگشت", Modifier.fillMaxWidth()) { back() }
    }
}

@Composable
fun PayScreen(plan: JSONObject, type: String, target: String?, targets: List<String>, cards: List<JSONObject>, back: () -> Unit, done: () -> Unit) {
    val ctx = LocalContext.current; val sc = rememberCoroutineScope()
    var sel by remember { mutableStateOf(target ?: targets.firstOrNull()) }
    var img by remember { mutableStateOf<ByteArray?>(null) }; var err by remember { mutableStateOf("") }; var busy by remember { mutableStateOf(false) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { u -> if (u != null) img = jpeg(ctx, u) }
    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Glass(Modifier.fillMaxWidth()) {
            Text("${if (type == "buy") "خرید" else "تمدید"}: ${plan.getString("title")}", fontWeight = FontWeight.Bold, fontSize = 18.sp)
            Text("مبلغ قابل پرداخت: ${"%,d".format(plan.getLong("price"))} تومان", color = Sky)
        }
        if (type == "renew" && targets.isNotEmpty()) {
            Glass(Modifier.fillMaxWidth()) {
                Text("تمدید برای کدام اشتراک؟", fontSize = 13.sp, color = Txt2)
                Spacer(Modifier.height(8.dp))
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    targets.forEach { e ->
                        FilterChip(sel == e, { sel = e }, { Text(e) },
                            colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Sky.copy(.2f), selectedLabelColor = Sky))
                    }
                }
            }
        }
        cards.forEach { c ->
            Glass(Modifier.fillMaxWidth()) {
                Text(ltr(c.getString("number")), fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Text("به نام: ${c.getString("holder")}"); if (c.optString("note").isNotEmpty()) Text(c.getString("note"), color = Txt2)
            }
        }
        GBtn(if (img == null) "انتخاب عکس رسید" else "رسید انتخاب شد ✓", Modifier.fillMaxWidth()) { pick.launch("image/*") }
        if (err.isNotEmpty()) Text(fa(err), color = Red)
        GBtn(if (busy) "در حال ارسال..." else "ارسال رسید", Modifier.fillMaxWidth(), img != null && !busy && (type == "buy" || sel != null)) {
            sc.launch {
                busy = true
                try { Api.multi("POST", "/user/orders", mapOf("planId" to plan.getInt("id").toString(), "type" to type, "target" to (if (type == "renew") sel ?: "" else "")), img, "receipt"); done() }
                catch (e: Exception) { err = e.message ?: "" }
                busy = false
            }
        }
        GhostBtn("بازگشت", Modifier.fillMaxWidth()) { back() }
    }
}

@Composable
fun AdminApp(out: () -> Unit, onLogo: () -> Unit) {
    var tab by remember { mutableIntStateOf(0) }
    Scaffold(containerColor = Color.Transparent, bottomBar = {
        GlassNav(listOf("کاربران" to Icons.Outlined.Person, "سفارش‌ها" to Icons.Outlined.Check, "تنظیمات" to Icons.Outlined.Settings), tab) { tab = it }
    }) { pad ->
        Box(Modifier.padding(pad).padding(16.dp)) {
            AnimatedContent(tab, transitionSpec = { (fadeIn(tween(380)) + slideInVertically(tween(380)) { it / 10 }) togetherWith fadeOut(tween(160)) }, label = "a") { t ->
                when (t) { 0 -> AdminUsers(); 1 -> AdminOrders(); else -> AdminSettings(out, onLogo) }
            }
        }
    }
}

@Composable
fun AdminUsers() {
    var f by remember { mutableStateOf("all") }; var q by remember { mutableStateOf("") }
    var list by remember { mutableStateOf(listOf<JSONObject>()) }; var err by remember { mutableStateOf("") }
    LaunchedEffect(f, q) {
        delay(300)
        try { list = JSONArray(Api.json("GET", "/admin/clients?filter=$f&q=${java.net.URLEncoder.encode(q, "UTF-8")}")).list(); err = "" }
        catch (e: Exception) { err = e.message ?: "خطا" }
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Fld(q, "جستجوی کاربر") { q = it }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("all" to "همه", "active" to "فعال", "disabled" to "غیرفعال", "expired" to "تمام‌شده", "online" to "آنلاین")
                .forEach { (k, l) -> FilterChip(f == k, { f = k }, { Text(l) }) }
        }
        if (err.isNotEmpty()) Text(err, color = Red) else Text("${list.size} کاربر", color = Color.White.copy(.6f))
        LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(list) { c ->
                val total = c.getDouble("total"); val used = c.getDouble("up") + c.getDouble("down")
                Glass(Modifier.fillMaxWidth()) {
                    Row { Text(c.getString("email"), Modifier.weight(1f), fontWeight = FontWeight.Bold)
                        Text(if (c.getBoolean("online")) "● آنلاین" else c.getString("status"), color = if (c.getBoolean("online")) Green else if (c.getString("status") == "active") Violet else Red) }
                    Spacer(Modifier.height(8.dp))
                    LinearProgressIndicator({ if (total > 0) (used / total).toFloat().coerceIn(0f, 1f) else 0f }, Modifier.fillMaxWidth(), Sky, Color.White.copy(.12f))
                    Text("${gb(used)} / ${if (total > 0) gb(total) else "نامحدود"}  |  ${if (c.getLong("expiry") > 0) day(c.getLong("expiry")) else "بدون انقضا"}", color = Color.White.copy(.7f), fontSize = 13.sp)
                }
            }
        }
    }
}

@Composable
fun AdminOrders() {
    val sc = rememberCoroutineScope()
    var list by remember { mutableStateOf(listOf<JSONObject>()) }; var rl by remember { mutableIntStateOf(0) }
    var err by remember { mutableStateOf("") }; var rec by remember { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(rl) { try { list = JSONArray(Api.json("GET", "/admin/orders")).list() } catch (e: Exception) { err = e.message ?: "" } }
    if (rec != null) AlertDialog({ rec = null }, confirmButton = { TextButton({ rec = null }) { Text("بستن") } }, text = { Image(rec!!, null) })
    LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (err.isNotEmpty()) item { Text(err, color = Red) }
        items(list) { o ->
            Glass(Modifier.fillMaxWidth()) {
                Text("${o.getString("user_email")} - ${o.getString("title")}", fontWeight = FontWeight.Bold)
                Text("${if (o.getString("type") == "buy") "خرید" else "تمدید"} | ${o.getLong("price")} تومان | ${orderLabel(o.getString("status")).first}", color = Color.White.copy(.75f))
                if (o.getString("status") == "pending") {
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        GBtn("تایید", Modifier.weight(1f)) { sc.launch { try { Api.json("POST", "/admin/orders/${o.getInt("id")}/approve"); err = ""; rl++ } catch (e: Exception) { err = e.message ?: "" } } }
                        GBtn("رد", Modifier.weight(1f)) { sc.launch { try { Api.json("POST", "/admin/orders/${o.getInt("id")}/reject"); rl++ } catch (e: Exception) { err = e.message ?: "" } } }
                        GBtn("رسید", Modifier.weight(1f)) { sc.launch { try { val b = Api.bytes("/admin/receipt/${o.getInt("id")}"); rec = BitmapFactory.decodeByteArray(b, 0, b.size).asImageBitmap() } catch (e: Exception) { err = e.message ?: "" } } }
                    }
                }
            }
        }
    }
}

@Composable
fun AdminSettings(out: () -> Unit, onLogo: () -> Unit) {
    val sc = rememberCoroutineScope(); val ctx = LocalContext.current
    var url by remember { mutableStateOf("") }; var tk by remember { mutableStateOf("") }; var ib by remember { mutableStateOf("1") }
    var cn by remember { mutableStateOf("") }; var ch by remember { mutableStateOf("") }; var cd by remember { mutableStateOf("") }
    var pt by remember { mutableStateOf("") }; var pg by remember { mutableStateOf("") }; var pd by remember { mutableStateOf("") }; var pp by remember { mutableStateOf("") }
    var cards by remember { mutableStateOf(listOf<JSONObject>()) }; var plans by remember { mutableStateOf(listOf<JSONObject>()) }
    var rl by remember { mutableIntStateOf(0) }; var msg by remember { mutableStateOf("") }
    LaunchedEffect(rl) { try { cards = JSONArray(Api.json("GET", "/admin/cards")).list(); plans = JSONArray(Api.json("GET", "/plans")).list() } catch (e: Exception) { msg = e.message ?: "" } }
    val logoPick = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { u ->
        if (u != null) sc.launch { try { Api.multi("PUT", "/admin/logo", emptyMap(), jpeg(ctx, u), "logo"); msg = "لوگو ذخیره شد"; onLogo() } catch (e: Exception) { msg = e.message ?: "" } }
    }
    fun run(f: suspend () -> Unit) = sc.launch { try { f(); rl++ } catch (e: Exception) { msg = e.message ?: "" } }
    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (msg.isNotEmpty()) Text(msg, color = Violet)
        Glass(Modifier.fillMaxWidth()) {
            Text("اتصال به پنل", fontWeight = FontWeight.Bold)
            Fld(url, "آدرس پنل (مثلا https://127.0.0.1:2055/مسیر)") { url = it }
            Fld(tk, "توکن ای‌پی‌آی", pw = true) { tk = it }
            Fld(ib, "شماره ورودی برای کاربران جدید") { ib = it }
            Spacer(Modifier.height(8.dp))
            GBtn("ذخیره و اتصال", Modifier.fillMaxWidth()) { run { val r = JSONObject(Api.json("PUT", "/admin/panel", JSONObject().put("url", url.trim()).put("token", tk.trim()).put("inboundId", ib.toIntOrNull() ?: 1))); tk = ""; msg = "متصل شد: ${r.getInt("clients")} کاربر" } }
        }
        Glass(Modifier.fillMaxWidth()) {
            Text("کارت‌های بانکی", fontWeight = FontWeight.Bold)
            cards.forEach { c -> Row(verticalAlignment = Alignment.CenterVertically) { Text("${c.getString("number")} - ${c.getString("holder")}", Modifier.weight(1f)); TextButton({ run { Api.json("DELETE", "/admin/cards/${c.getInt("id")}") } }) { Text("حذف", color = Red) } } }
            Fld(cn, "شماره کارت") { cn = it }; Fld(ch, "نام گیرنده") { ch = it }; Fld(cd, "توضیحات") { cd = it }
            Spacer(Modifier.height(8.dp))
            GBtn("افزودن کارت", Modifier.fillMaxWidth(), cn.isNotBlank() && ch.isNotBlank()) { run { Api.json("POST", "/admin/cards", JSONObject().put("number", cn).put("holder", ch).put("note", cd)); cn = ""; ch = ""; cd = "" } }
        }
        Glass(Modifier.fillMaxWidth()) {
            Text("اشتراک‌ها", fontWeight = FontWeight.Bold)
            plans.forEach { p -> Row(verticalAlignment = Alignment.CenterVertically) { Text("${p.getString("title")} | ${p.getDouble("gb")}GB | ${p.getInt("days")}d | ${p.getLong("price")}", Modifier.weight(1f)); TextButton({ run { Api.json("DELETE", "/admin/plans/${p.getInt("id")}") } }) { Text("حذف", color = Red) } } }
            Fld(pt, "عنوان (مثلا ۳۰ گیگ ماهانه)") { pt = it }; Fld(pg, "حجم به گیگ (۰ = نامحدود)") { pg = it }
            Fld(pd, "مدت به روز (۳۰ ، ۹۰ ، ۳۶۵)") { pd = it }; Fld(pp, "قیمت به تومان") { pp = it }
            Spacer(Modifier.height(8.dp))
            GBtn("افزودن اشتراک", Modifier.fillMaxWidth(), pt.isNotBlank() && pp.toLongOrNull() != null) {
                run { Api.json("POST", "/admin/plans", JSONObject().put("title", pt).put("gb", pg.toDoubleOrNull() ?: 0.0).put("days", pd.toIntOrNull() ?: 0).put("price", pp.toLong())); pt = ""; pg = ""; pd = ""; pp = "" }
            }
        }
        GBtn("آپلود لوگوی برنامه", Modifier.fillMaxWidth()) { logoPick.launch("image/*") }
        GBtn("خروج از حساب", Modifier.fillMaxWidth()) { out() }
    }
}
