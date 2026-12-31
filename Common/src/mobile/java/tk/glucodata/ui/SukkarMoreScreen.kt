package tk.glucodata.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import tk.glucodata.alerts.AlertType
import tk.glucodata.alerts.SnoozeManager
import java.text.SimpleDateFormat
import java.util.Date

/** Sukkarphone: always-reachable page with the Medtronic reader (in trial) and the app update link. */
@Composable
fun SukkarMoreScreen() {
    val context = LocalContext.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text("סוכרפון", style = MaterialTheme.typography.headlineSmall)

        var tick by remember { mutableStateOf(0) }
        LaunchedEffect(Unit) { while (true) { delay(20000); tick++ } }
        val snoozeUntil = remember(tick) { SnoozeManager.getAllActiveSnoozes().maxOfOrNull { it.snoozeUntilMillis } ?: 0L }
        val snoozeTypes = AlertType.entries.filter { !AlertType.isLegacyOnlyId(it.id) }
        val doSnooze: (Int) -> Unit = { m ->
            snoozeTypes.forEach { SnoozeManager.snooze(it, m) }
            tick++
        }
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("השתקת התראות", style = MaterialTheme.typography.titleMedium)
                Text(
                    if (snoozeUntil > System.currentTimeMillis())
                        "ההתראות מושתקות עד " + SimpleDateFormat("HH:mm").format(Date(snoozeUntil))
                    else "ההתראות פעילות"
                )
                listOf(
                    listOf("15 דקות" to 15, "30 דקות" to 30, "שעה" to 60),
                    listOf("שעתיים" to 120, "4 שעות" to 240, "8 שעות" to 480)
                ).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        row.forEach { (label, m) ->
                            Button(
                                onClick = { doSnooze(m) },
                                modifier = Modifier.weight(1f),
                                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp)
                            ) { Text(label) }
                        }
                    }
                }
                Button(onClick = { SnoozeManager.clearAll(); tick++ }) { Text("הפעלת התראות עכשיו") }
                Text("משתיק את כל התראות הסוכר, כולל סוכר נמוך מאוד. אפשר להפעיל בכל רגע.", style = MaterialTheme.typography.bodySmall)
            }
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("מצב ואתר", style = MaterialTheme.typography.titleMedium)
                Button(onClick = {
                    runCatching { context.startActivity(Intent(context, tk.glucodata.sukkar.SukkarRemoteActivity::class.java)) }
                }) { Text("עמוד ראשי של סוכרפון") }
                Button(onClick = {
                    var c: android.content.Context = context
                    while (c is android.content.ContextWrapper && c !is android.app.Activity) c = c.baseContext
                    (c as? android.app.Activity)?.let { tk.glucodata.sukkar.SukkarLauncherActivity.chooseAgain(it) }
                }) { Text("החלפת מצב (הורים / חיישן)") }
            }
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Medtronic 780 (בהרצה)", style = MaterialTheme.typography.titleMedium)
                Text("קורא משאבת MiniMed 780G: קריאה בלבד, ניסיוני. החיבור למשאבה עדיין לא הושלם בהצלחה.")
                Button(onClick = {
                    runCatching { context.startActivity(Intent(context, il.pumpreader.MainActivity::class.java)) }
                }) { Text("פתח את קורא המשאבה") }
            }
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("עדכון האפליקציה", style = MaterialTheme.typography.titleMedium)
                Text("מוריד את הגרסה האחרונה. אחרי ההורדה לחץ על הקובץ ואשר התקנה, זה מתעדכן מעל הקיימת בלי למחוק נתונים.")
                Button(onClick = {
                    runCatching {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/meny0583285502/Glucy/releases/download/apk/Sukkarphone.apk")))
                    }
                }) { Text("הורד גרסה אחרונה") }
            }
        }
    }
}
