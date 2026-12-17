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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.InetSocketAddress
import java.net.Socket

private val DarkGreen = Color(0xFF0B3D2E)
private val Yellow = Color(0xFFFFC107)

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

/** Gaming-style loading page shown briefly on app entry. */
@Composable
private fun GamingLoading() {
    var started by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { started = true }
    val scale by animateFloatAsState(
        targetValue = if (started) 1f else 0.7f,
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
        modifier = Modifier.fillMaxSize().background(DarkGreen),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Row(
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            listOf(18, 30, 42, 54).forEachIndexed { i, h ->
                val bar by animateFloatAsState(
                    targetValue = if (started) 1f else 0.2f,
                    animationSpec = tween(400 + i * 200), label = "bar$i"
                )
                Box(
                    Modifier.size(width = 10.dp, height = (h * bar).dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(if (i == 3) Yellow else Color.White)
                )
            }
        }
        Spacer(Modifier.height(18.dp))
        Text(
            "FF TIMER",
            fontSize = 40.sp,
            fontWeight = FontWeight.Black,
            color = Yellow,
            modifier = Modifier.scale(scale).alpha(alpha)
        )
        Text("খেলার সময়ের টাইমার", color = Color.White, fontSize = 15.sp)
        Spacer(Modifier.height(26.dp))
        Box(
            Modifier.fillMaxWidth(0.65f).height(6.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(Color.White.copy(alpha = 0.25f))
        ) {
            Box(
                Modifier.fillMaxWidth(progress).height(6.dp)
                    .clip(RoundedCornerShape(3.dp)).background(Yellow)
            )
        }
    }
}

@Composable
private fun TimerScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var tick by remember { mutableLongStateOf(0L) }
    var colorIndex by remember { mutableIntStateOf(Prefs.colorIndex(context)) }
    var sizeIndex by remember { mutableIntStateOf(Prefs.sizeIndex(context)) }
    var pingText by remember { mutableStateOf("মাপা হয়নি") }
    var pingBusy by remember { mutableStateOf(false) }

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

    fun measurePing() {
        if (pingBusy) return
        pingBusy = true
        pingText = "মাপছি..."
        scope.launch {
            val result = withContext(Dispatchers.IO) { measurePingMs() }
            pingText = if (result != null) "$result ms" else "পিং পাওয়া যায়নি (নেট দেখুন)"
            pingBusy = false
        }
    }

    LaunchedEffect(Unit) { measurePing() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFFF4F6F5))
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(
            "FF TIMER",
            fontSize = 30.sp,
            fontWeight = FontWeight.Black,
            color = DarkGreen
        )
        Text(
            "ফ্রি ফায়ার খেলার সময়ের টাইমার",
            fontSize = 15.sp,
            color = Color.DarkGray
        )

        Card(
            colors = CardDefaults.cardColors(containerColor = DarkGreen),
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
                    color = Yellow,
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
                        containerColor = if (running) Color(0xFFD32F2F) else Yellow,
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
                                    color = if (index == colorIndex) DarkGreen else Color.LightGray,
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
                        Text(Prefs.colorNames[index], fontSize = 12.sp)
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
                            .background(if (selected) DarkGreen else Color(0xFFE8EDEA))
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
                            color = if (selected) Yellow else DarkGreen
                        )
                    }
                }
            }
            Text(
                "শেষ ১০ মিনিটে টাইমার লাল হয়ে যাবে আর সাউন্ড-ভাইব্রেশনে সিগনাল দেবে।",
                fontSize = 13.sp,
                color = Color.DarkGray
            )
        }

        SectionCard(title = "নেট পিং") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(pingText, fontSize = 22.sp, fontWeight = FontWeight.Bold, color = DarkGreen)
                OutlinedButton(onClick = { measurePing() }, enabled = !pingBusy) {
                    Text("আবার মাপো")
                }
            }
            Text(
                "পিং কম হলে গেম মসৃণ চলার কথা। এটা শুধু নেটের গতি মাপে, FPS বাড়ায় না।",
                fontSize = 13.sp,
                color = Color.DarkGray
            )
        }

        SectionCard(title = "আজকের মোট খেলা") {
            Text(
                Prefs.formatDuration(Prefs.todayTotalSec(context)),
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold,
                color = DarkGreen
            )
        }

        SectionCard(title = "সব দিনের হিসাব") {
            if (history.isEmpty()) {
                Text("এখনো কোনো হিসাব নেই। টাইমার চালু করে খেললেই এখানে জমবে।", fontSize = 14.sp)
            } else {
                history.take(30).forEach { (date, seconds) ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(date, fontSize = 15.sp)
                        Text(
                            Prefs.formatDuration(seconds),
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
                if (history.size > 30) {
                    Text(
                        "সব দিনের হিসাবই রাখা আছে, এখানে শেষ ৩০ দিন দেখানো হচ্ছে।",
                        fontSize = 12.sp,
                        color = Color.DarkGray
                    )
                }
            }
        }

        SectionCard(title = "অনুমতি") {
            val overlayOk = Settings.canDrawOverlays(context)
            val usageOk = hasUsageAccess(context)
            Text(
                "ভাসমান আইকন: " + if (overlayOk) "চালু আছে" else "বন্ধ আছে",
                fontSize = 15.sp
            )
            if (!overlayOk) {
                OutlinedButton(onClick = { openOverlaySettings(context) }) {
                    Text("ভাসমান আইকনের অনুমতি দাও")
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(
                "গেম থেকে বের হলে অটো বন্ধ: " + if (usageOk) "চালু আছে" else "বন্ধ আছে",
                fontSize = 15.sp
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
                    color = Color.DarkGray
                )
            }
        }

        Text(
            "নিয়ম: টানা ২ ঘণ্টা খেললে Garena ২ ঘণ্টার বিরতি দেবে। " +
                "এই অ্যাপ ৯০ মিনিটে আর ১ ঘণ্টা ৫০ মিনিটে সতর্ক করবে।",
            fontSize = 13.sp,
            color = Color.DarkGray
        )
    }
}

@Composable
private fun SectionCard(title: String, content: @Composable () -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = Color.White),
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(title, fontSize = 17.sp, fontWeight = FontWeight.Bold, color = DarkGreen)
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

/** Real ping: TCP connect time to 1.1.1.1:443, best of 3. Null if unreachable. */
private fun measurePingMs(): Long? {
    var best: Long? = null
    repeat(3) {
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
