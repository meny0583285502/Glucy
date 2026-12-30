package tk.glucodata.ui

import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import tk.glucodata.Natives

private val SUKKAR_ADDR = Regex("^\\s*(https?)://([^@/\\s]+)@([^/\\s]+)(/\\S*)?\\s*$")

/** Sukkarphone: where this phone sends its readings (Sukkarphone site or Nightscout), always reachable from the bottom bar. */
@Composable
fun SukkarUploadScreen(navController: NavController) {
    val context = LocalContext.current
    var address by rememberSaveable { mutableStateOf("") }
    val current = remember { runCatching { Natives.getnightuploadurl() ?: "" }.getOrDefault("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text("העלאת נתונים", style = MaterialTheme.typography.headlineMedium)
        Text(
            if (current.isNotEmpty()) "כרגע מעלה אל: $current" else "כרגע אין העלאה מוגדרת",
            style = MaterialTheme.typography.bodyMedium
        )

        ElevatedCard(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("דרך סוכרפון (מומלץ)", style = MaterialTheme.typography.titleMedium)
                Text(
                    "הדבק את כתובת ההעלאה מאתר סוכרפון (הרשמה דרך \"xDrip+ קבלת נתונים\"). היא נראית כך: https://...@libre2.meny85502.workers.dev/api/v1/",
                    style = MaterialTheme.typography.bodySmall
                )
                OutlinedTextField(
                    value = address,
                    onValueChange = { address = it },
                    singleLine = true,
                    label = { Text("כתובת ההעלאה") },
                    modifier = Modifier.fillMaxWidth()
                )
                Button(onClick = {
                    val m = SUKKAR_ADDR.matchEntire(address)
                    if (m == null) {
                        Toast.makeText(context, "הכתובת לא תקינה", Toast.LENGTH_LONG).show()
                    } else {
                        runCatching {
                            Natives.setNightUploader(m.groupValues[1] + "://" + m.groupValues[3], m.groupValues[2], true, false)
                            Natives.setpostTreatments(true)
                        }
                        Toast.makeText(context, "ההעלאה הוגדרה", Toast.LENGTH_LONG).show()
                    }
                }) { Text("חבר") }
            }
        }

        ElevatedCard(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("דרך Nightscout", style = MaterialTheme.typography.titleMedium)
                Text("כתובת האתר ומפתח ה-API שלך, במסך ההגדרות של Nightscout.", style = MaterialTheme.typography.bodySmall)
                OutlinedButton(onClick = { navController.navigate("settings/nightscout") }) { Text("פתיחת הגדרות Nightscout") }
            }
        }
    }
}
