package com.example

import android.accounts.Account
import android.app.Activity
import android.content.Context
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.PermissionsCardBg
import com.google.android.gms.auth.UserRecoverableAuthException
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.Scope
import kotlinx.coroutines.*

@Composable
fun DriveBackupSection() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val client = remember {
        GoogleSignIn.getClient(
            context,
            GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
                .requestEmail().requestScopes(Scope(DriveBackup.SCOPE)).build()
        )
    }
    var account by remember { mutableStateOf<Account?>(GoogleSignIn.getLastSignedInAccount(context)?.account) }
    var busy by remember { mutableStateOf(false) }
    var confirmRestore by remember { mutableStateOf(false) }

    fun toast(text: String) = Toast.makeText(context, text, Toast.LENGTH_LONG).show()

    val consent = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (it.resultCode == Activity.RESULT_OK) toast("অনুমতি দেওয়া হয়েছে, বাটনে আবার চাপুন")
    }
    val signIn = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        try {
            account = GoogleSignIn.getSignedInAccountFromIntent(it.data).getResult(ApiException::class.java).account
        } catch (e: ApiException) {
            toast("কানেক্ট হয়নি (code ${e.statusCode})। code 10 হলে package name ও SHA-1 মিলিয়ে দেখুন")
        }
    }

    fun run(done: String, task: (Context, Account) -> String) {
        val selected = account ?: return toast("আগে Connect Google Drive করুন")
        scope.launch {
            busy = true
            try {
                val name = withContext(Dispatchers.IO) { task(context.applicationContext, selected) }
                toast("$done: $name")
            } catch (e: UserRecoverableAuthException) {
                e.intent?.let { consent.launch(it) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                toast(e.message ?: "ব্যর্থ হয়েছে")
            } finally {
                busy = false
            }
        }
    }

    @Composable
    fun DriveButton(text: String, icon: ImageVector, container: Color, onClick: () -> Unit) {
        Button(
            onClick = onClick,
            enabled = !busy,
            colors = ButtonDefaults.buttonColors(containerColor = container, contentColor = Color.White),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth().height(50.dp)
        ) {
            Icon(icon, contentDescription = null)
            Spacer(Modifier.width(10.dp))
            Text(text, fontWeight = FontWeight.Bold)
        }
    }

    Spacer(Modifier.height(18.dp))
    Text("Google Drive ব্যাকআপ", color = Color(0xFF60A5FA), fontSize = 15.sp, fontWeight = FontWeight.Bold)
    Spacer(Modifier.height(8.dp))
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = PermissionsCardBg,
        border = BorderStroke(1.dp, Color(0xFF1F2937)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Cloud, null, tint = Color(0xFF3B82F6), modifier = Modifier.size(32.dp))
                Spacer(Modifier.width(12.dp))
                Column {
                    Text("ক্লাউড ব্যাকআপ", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    Text(
                        account?.let { "কানেক্টেড: ${it.name}" } ?: "কানেক্ট করা নেই",
                        color = Color(0xFF94A3B8), fontSize = 12.sp
                    )
                }
            }
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            DriveButton("Connect Google Drive", Icons.Default.Cloud, Color(0xFF28324B)) {
                // Sign out first so the account chooser is shown every time
                client.signOut().addOnCompleteListener { signIn.launch(client.signInIntent) }
            }
            DriveButton("Backup to Google Drive", Icons.Default.CloudUpload, Color(0xFF2563EB)) {
                run("ব্যাকআপ সম্পন্ন", DriveBackup::backup)
            }
            DriveButton("Restore from Google Drive", Icons.Default.CloudDownload, Color(0xFF059669)) {
                confirmRestore = true
            }
        }
    }

    if (confirmRestore) {
        AlertDialog(
            onDismissRequest = { confirmRestore = false },
            title = { Text("রিস্টোর করবেন?") },
            text = { Text("Drive-এর সর্বশেষ ব্যাকআপ এই app-এর ডাটার সাথে যুক্ত হবে; একই আইটেম থাকলে বদলে যাবে।") },
            confirmButton = {
                TextButton(onClick = {
                    confirmRestore = false
                    run("রিস্টোর সম্পন্ন", DriveBackup::restore)
                }) { Text("Restore") }
            },
            dismissButton = { TextButton(onClick = { confirmRestore = false }) { Text("বাতিল") } }
        )
    }
}
