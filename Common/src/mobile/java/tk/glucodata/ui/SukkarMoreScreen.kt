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
