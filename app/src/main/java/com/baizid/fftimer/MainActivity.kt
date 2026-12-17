package com.baizid.fftimer

import android.Manifest
import android.app.AppOpsManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Process
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.net.InetSocketAddress
import java.net.Socket

private val BgBlack = Color(0xFF0A0A0A)
private val CardBlack = Color(0xFF161616)
private val Gold = Color(0xFFC9A227)
private val GoldLight = Color(0xFFE8C766)
private val Muted = Color(0xFFB8B8B8)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            ActivityCompat.requestPermissions(
                this, arrayOf(Manifest.permission.POST_NOTIFICATIONS), 10
            )
        }
        setContent {
            MaterialTheme {
                var loaded by remember { mutableStateOf(false) }
                LaunchedEffect(Unit) {
                    delay(1500L)
                    loaded = true
                }
                if (loaded) TimerScreen() else GamingLoading()
            }
        }
    }
}

/** Professional black+gold gaming loading page shown briefly on app entry. */
@Composable
private fun GamingLoading() {
    var started by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { started = true }
    val scale by animateFloatAsState(
        targetValue = if (started) 1f else 0.75f,
        animationSpec = tween(700), label = "logoScale"
    )
    val alpha by animateFloatAsState(
        targetValue = if (started) 1f else 0f,
        animationSpec = tween(700), label = "logoAlpha"
    )
    val progress by animateFloatAsState(
        targetValue = if (started) 1f else 0f,
        animationSpec = tween(1400), label = "loadProgress"
    )
    Column(
        modifier = Modifier.fillMaxSize().background(BgBlack),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier.size(118.dp).scale(scale).alpha(alpha)
                .clip(CircleShape)
                .border(4.dp, Gold, CircleShape)
                .background(CardBlack),
            contentAlignment = Alignment.Center
        ) {
            Text("FF", fontSize = 42.sp, fontWeight = FontWeight.Black, color = GoldLight)
        }
        Spacer(Modifier.height(22.dp))
        Text(
            "FF TIMER",
            fontSize = 42.sp,
            fontWeight = FontWeight.Black,
            color = Gold,
            letterSpacing = 4.sp,
            modifier = Modifier.scale(scale).alpha(alpha)
        )
        Text("GAMING PLAYTIME TIMER", color = Muted, fontSize = 13.sp, letterSpacing = 3.sp)
        Spacer(Modifier.height(30.dp))
        Box(
            Modifier.fillMaxWidth(0.68f).height(7.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(Color.White.copy(alpha = 0.15f))
        ) {
            Box(
                Modifier.fillMaxWidth(progress).height(7.dp)
                    .clip(RoundedCornerShape(4.dp)).background(Gold)
            )
        }
        Spacer(Modifier.height(12.dp))
        Text("LOADING...", color = GoldLight, fontSize = 12.sp, letterSpacing = 2.sp)
    }
}

@Composable
private fun TimerScreen() {
    val context = LocalContext.current

    var tick by remember { mutableLongStateOf(0L) }
    var colorIndex by remember { mutableIntStateOf(Prefs.colorIndex(context)) }
    var sizeIndex by remember { mutableIntStateOf(Prefs.sizeIndex(context)) }
    var pingMs by remember { mutableStateOf<Long?>(null) }
    var warn1 by remember { mutableIntStateOf(Prefs.warn1Min(context)) }
    var warn2 by remember { mutableIntStateOf(Prefs.warn2Min(context)) }

    LaunchedEffect(Unit) {
        while (true) {
            tick = System.currentTimeMillis()
            delay(1000L)
        }
    }
    // tick is read so the screen refreshes every second.
    tick

    val running = Prefs.isRunning(context)
    val elapsed = Prefs.elapsedSec(context)
    val remaining = (Prefs.LIMIT_SEC - elapsed).coerceAtLeast(0L)
    val history = Prefs.history(context)

    // Live ping: re-measured every 2 seconds while the app is open.
    LaunchedEffect(Unit) {
        while (true) {
            pingMs = withContext(Dispatchers.IO) { measurePingMs() }
            delay(2000L)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(BgBlack)
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(
            "FF TIMER",
            fontSize = 30.sp,
            fontWeight = FontWeight.Black,
            color = Gold
        )
        Text(
            "ফ্রি ফায়ার খেলার সময়ের টাইমার",
            fontSize = 15.sp,
            color = Muted
        )

        Card(
            colors = CardDefaults.cardColors(containerColor = CardBlack),
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    if (running) "টানা খেলছেন" else "টাইমার বন্ধ আছে",
                    color = Color.White,
                    fontSize = 15.sp
                )
                Text(
                    Prefs.formatClock(elapsed),
                    color = if (elapsed >= Prefs.WARN_110_SEC) Color(0xFFFF5252) else GoldLight,
                    fontSize = 52.sp,
                    fontWeight = FontWeight.Black
                )
                if (running) {
                    Text(
                        "২ ঘণ্টা হতে বাকি: ${Prefs.formatClock(remaining)}",
                        color = Color.White,
                        fontSize = 15.sp
                    )
                }
                Spacer(Modifier.height(14.dp))
                Button(
                    onClick = {
                        if (running) {
                            TimerService.stop(context)
                        } else if (!Settings.canDrawOverlays(context)) {
                            Toast.makeText(
                                context,
                                "আগে ভাসমান আইকনের অনুমতি দিন",
                                Toast.LENGTH_LONG
                            ).show()
                            openOverlaySettings(context)
                        } else {
                            TimerService.start(context)
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (running) Color(0xFFD32F2F) else Gold,
                        contentColor = if (running) Color.White else Color.Black
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        if (running) "টাইমার বন্ধ করো" else "টাইমার চালু করো",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        SectionCard(title = "Free Fire") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                FreeFireIcon(context)
                Column {
                    Text("Free Fire", fontSize = 19.sp, fontWeight = FontWeight.Bold, color = Color.White)
                    Text(
                        "গেম খুললেই টাইমার অটো চালু হবে",
                        fontSize = 13.sp, color = Muted
                    )
                }
            }
            Button(
                onClick = { openFreeFire(context) },
                colors = ButtonDefaults.buttonColors(
                    containerColor = Gold, contentColor = Color.Black
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Free Fire খেলো", fontSize = 18.sp, fontWeight = FontWeight.Black)
            }
        }

        SectionCard(title = "সিগনালের সময়") {
            Text("প্রথম সিগনাল (মিনিট)", fontSize = 14.sp, color = Muted)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(60, 75, 90, 100).forEach { min ->
                    ChoiceChip("$min", min == warn1) {
                        warn1 = min
                        Prefs.setWarn1Min(context, min)
                        if (warn2 <= min) {
                            warn2 = (min + 10).coerceAtMost(115)
                            Prefs.setWarn2Min(context, warn2)
                        }
                    }
                }
            }
            Text("শেষ সিগনাল (মিনিট)", fontSize = 14.sp, color = Muted)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(100, 105, 110, 115).forEach { min ->
                    ChoiceChip("$min", min == warn2) {
                        warn2 = min
                        Prefs.setWarn2Min(context, min)
                        if (warn1 >= min) {
                            warn1 = (min - 10).coerceAtLeast(60)
                            Prefs.setWarn1Min(context, warn1)
                        }
                    }
                }
            }
            Text(
                "এখন সিগনাল আসবে $warn1 মিনিটে আর $warn2 মিনিটে, সাউন্ড-ভাইব্রেশনসহ।",
                fontSize = 13.sp, color = Muted
            )
        }

        SectionCard(title = "টাইমারের রং") {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Prefs.colorValues.forEachIndexed { index, value ->
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .background(Color(value))
                                .border(
                                    width = if (index == colorIndex) 3.dp else 1.dp,
                                    color = if (index == colorIndex) Gold else Color(0xFF444444),
                                    shape = CircleShape
                                )
                                .clickable {
                                    colorIndex = index
                                    Prefs.setColorIndex(context, index)
                                    if (running) {
                                        Toast.makeText(
                                            context,
                                            "পরের বার চালু করলে নতুন রং দেখাবে",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    }
                                }
                        )
                        Text(Prefs.colorNames[index], fontSize = 12.sp, color = Muted)
                    }
                }
            }
        }

        SectionCard(title = "ভাসমান আইকনের আকার") {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Prefs.sizeNames.forEachIndexed { index, name ->
                    val selected = index == sizeIndex
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(20.dp))
                            .background(if (selected) Gold else Color(0xFF262626))
                            .clickable {
                                sizeIndex = index
                                Prefs.setSizeIndex(context, index)
                            }
                            .padding(horizontal = 20.dp, vertical = 10.dp)
                    ) {
                        Text(
                            name,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (selected) Color.Black else GoldLight
                        )
                    }
                }
            }
            Text(
                "শেষ ১০ মিনিটে টাইমার লাল হয়ে যাবে আর সাউন্ড-ভাইব্রেশনে সিগনাল দেবে।",
                fontSize = 13.sp,
                color = Muted
            )
        }

        SectionCard(title = "লাইভ নেট পিং") {
            val ms = pingMs
            Text(
                if (ms != null) "$ms ms" else "মাপছি...",
                fontSize = 30.sp, fontWeight = FontWeight.Black,
                color = when {
                    ms == null -> Muted
                    ms < 80 -> Color(0xFF69F0AE)
                    ms < 150 -> GoldLight
                    else -> Color(0xFFFF5252)
                }
            )
            Text(
                "লাইভ আপডেট হচ্ছে। পিং কম হলে গেম মসৃণ চলার কথা। " +
                    "এটা নেটের পিং, Free Fire সার্ভারের পিংয়ের সাথে হুবহু মিলবে না, কাছাকাছি হবে।",
                fontSize = 13.sp, color = Muted
            )
        }

        SectionCard(title = "আজকের মোট খেলা") {
            Text(
                Prefs.formatDuration(Prefs.todayTotalSec(context)),
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold,
                color = Gold
            )
        }

        SectionCard(title = "সব দিনের হিসাব") {
            if (history.isEmpty()) {
                Text("এখনো কোনো হিসাব নেই। টাইমার চালু করে খেললেই এখানে জমবে।", fontSize = 14.sp, color = Muted)
            } else {
                history.take(30).forEach { (date, seconds) ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(date, fontSize = 15.sp, color = Color.White)
                        Text(
                            Prefs.formatDuration(seconds),
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = GoldLight
                        )
                    }
                }
                if (history.size > 30) {
                    Text(
                        "সব দিনের হিসাবই রাখা আছে, এখানে শেষ ৩০ দিন দেখানো হচ্ছে।",
                        fontSize = 12.sp,
                        color = Muted
                    )
                }
            }
        }

        SectionCard(title = "অনুমতি") {
            val overlayOk = Settings.canDrawOverlays(context)
            val usageOk = hasUsageAccess(context)
            Text(
                "ভাসমান আইকন: " + if (overlayOk) "চালু আছে" else "বন্ধ আছে",
                fontSize = 15.sp, color = Color.White
            )
            if (!overlayOk) {
                OutlinedButton(onClick = { openOverlaySettings(context) }) {
                    Text("ভাসমান আইকনের অনুমতি দাও")
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(
                "গেম থেকে বের হলে অটো বন্ধ: " + if (usageOk) "চালু আছে" else "বন্ধ আছে",
                fontSize = 15.sp, color = Color.White
            )
            if (!usageOk) {
                OutlinedButton(onClick = {
                    context.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
                }) {
                    Text("Usage Access অনুমতি দাও")
                }
                Text(
                    "এই অনুমতি না দিলে টাইমার নিজে বন্ধ করতে হবে।",
                    fontSize = 12.sp,
                    color = Muted
                )
            }
        }

        Text(
            "নিয়ম: টানা ২ ঘণ্টা খেললে Garena ২ ঘণ্টার বিরতি দেবে। " +
                "এই অ্যাপ $warn1 মিনিটে আর $warn2 মিনিটে সতর্ক করবে।",
            fontSize = 13.sp,
            color = Muted
        )
    }
}

@Composable
private fun ChoiceChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(20.dp))
            .background(if (selected) Gold else Color(0xFF262626))
            .clickable { onClick() }
            .padding(horizontal = 18.dp, vertical = 10.dp)
    ) {
        Text(
            label, fontSize = 15.sp, fontWeight = FontWeight.Bold,
            color = if (selected) Color.Black else GoldLight
        )
    }
}

/** Real Free Fire app icon if installed, otherwise a gold FF badge. */
@Composable
private fun FreeFireIcon(context: Context) {
    val bitmap = remember {
        try {
            val pkg = listOf("com.dts.freefireth", "com.dts.freefiremax")
                .firstOrNull { p ->
                    try { context.packageManager.getPackageInfo(p, 0); true }
                    catch (e: Exception) { false }
                }
            if (pkg == null) null else {
                val drawable = context.packageManager.getApplicationIcon(pkg)
                val bmp = android.graphics.Bitmap.createBitmap(
                    144, 144, android.graphics.Bitmap.Config.ARGB_8888
                )
                val canvas = android.graphics.Canvas(bmp)
                drawable.setBounds(0, 0, canvas.width, canvas.height)
                drawable.draw(canvas)
                bmp
            }
        } catch (e: Exception) { null }
    }
    if (bitmap != null) {
        Image(
            bitmap = bitmap.asImageBitmap(),
            contentDescription = "Free Fire",
            modifier = Modifier.size(56.dp).clip(RoundedCornerShape(14.dp))
        )
    } else {
        Box(
            modifier = Modifier.size(56.dp).clip(RoundedCornerShape(14.dp))
                .background(Color(0xFF262626))
                .border(2.dp, Gold, RoundedCornerShape(14.dp)),
            contentAlignment = Alignment.Center
        ) {
            Text("FF", fontSize = 22.sp, fontWeight = FontWeight.Black, color = GoldLight)
        }
    }
}

/** Opens Free Fire and auto-starts the timer. Falls back to Play Store. */
private fun openFreeFire(context: Context) {
    if (!Settings.canDrawOverlays(context)) {
        Toast.makeText(
            context, "আগে ভাসমান আইকনের অনুমতি দিন", Toast.LENGTH_LONG
        ).show()
        openOverlaySettings(context)
        return
    }
    TimerService.start(context)
    val launch = listOf("com.dts.freefireth", "com.dts.freefiremax")
        .firstNotNullOfOrNull { context.packageManager.getLaunchIntentForPackage(it) }
    if (launch != null) {
        context.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        return
    }
    try {
        context.startActivity(
            Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=com.dts.freefireth"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    } catch (e: Exception) {
        context.startActivity(
            Intent(
                Intent.ACTION_VIEW,
                Uri.parse("https://play.google.com/store/apps/details?id=com.dts.freefireth")
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }
}

@Composable
private fun SectionCard(title: String, content: @Composable () -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = CardBlack),
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier.fillMaxWidth()
            .border(1.dp, Gold.copy(alpha = 0.45f), RoundedCornerShape(18.dp))
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(title, fontSize = 17.sp, fontWeight = FontWeight.Bold, color = Gold)
            content()
        }
    }
}

private fun openOverlaySettings(context: Context) {
    val intent = Intent(
        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
        Uri.parse("package:${context.packageName}")
    )
    context.startActivity(intent)
}

private fun hasUsageAccess(context: Context): Boolean {
    return try {
        val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            appOps.unsafeCheckOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.packageName
            )
        } else {
            @Suppress("DEPRECATION")
            appOps.checkOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.packageName
            )
        }
        mode == AppOpsManager.MODE_ALLOWED
    } catch (e: Exception) {
        false
    }
}

/** Real ping: TCP connect time to 1.1.1.1:443, single connect, called live. Null if unreachable. */
private fun measurePingMs(): Long? {
    var best: Long? = null
    repeat(1) {
        try {
            val started = System.currentTimeMillis()
            Socket().use { socket ->
                socket.connect(InetSocketAddress("1.1.1.1", 443), 3000)
            }
            val took = System.currentTimeMillis() - started
            if (best == null || took < best!!) best = took
        } catch (e: Exception) {
            // try again
        }
    }
    return best
}
