package com.example

import android.content.Context
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.PermissionsRowBg
import kotlinx.coroutines.*
import rikka.shizuku.Shizuku

@Composable
fun ShizukuCard(onChanged: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var status by remember { mutableStateOf("") }

    fun toast(text: String) = Toast.makeText(context, text, Toast.LENGTH_LONG).show()

    fun apply() {
        context.getSharedPreferences("shizuku_prefs", Context.MODE_PRIVATE)
            .edit().putBoolean("enabled", true).apply()
        scope.launch {
            status = "সেটআপ হচ্ছে..."
            val ok = withContext(Dispatchers.IO) { ShizukuHelper.applyAll(context.applicationContext) }
            status = if (ok) "Active" else "কিছু পারমিশন দেওয়া যায়নি"
            onChanged()
        }
    }

    DisposableEffect(Unit) {
        val listener = Shizuku.OnRequestPermissionResultListener { code, result ->
            if (code == ShizukuHelper.REQUEST) {
                if (result == PackageManager.PERMISSION_GRANTED) apply() else toast("Shizuku পারমিশন দেওয়া হয়নি")
            }
        }
        Shizuku.addRequestPermissionResultListener(listener)
        onDispose { Shizuku.removeRequestPermissionResultListener(listener) }
    }

    Surface(shape = RoundedCornerShape(14.dp), color = PermissionsRowBg, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp)) {
            Text("Shizuku Setting", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            Text(
                "Accessibility ও ব্যাকগ্রাউন্ড সার্ভিস ভালোভাবে চালানোর জন্য (ADB লেভেল পারমিশন)",
                color = Color(0xFF94A3B8), fontSize = 12.sp
            )
            if (status.isNotEmpty()) Text(status, color = Color(0xFF10B981), fontSize = 12.sp)
            Button(
                onClick = {
                    when {
                        !ShizukuHelper.running() -> toast("আগে Shizuku app ইনস্টল করে Start করুন")
                        ShizukuHelper.granted() -> apply()
                        else -> runCatching { Shizuku.requestPermission(ShizukuHelper.REQUEST) }
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2563EB), contentColor = Color.White),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) { Text("Enable with Shizuku", fontWeight = FontWeight.Bold) }
        }
    }
}
