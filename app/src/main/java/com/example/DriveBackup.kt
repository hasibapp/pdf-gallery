package com.example

import android.accounts.Account
import android.content.Context
import android.net.Uri
import com.google.android.gms.auth.GoogleAuthUtil
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit

/** Google Drive REST v3 with the drive.file scope. All functions block: call on Dispatchers.IO. */
object DriveBackup {
    const val SCOPE = "https://www.googleapis.com/auth/drive.file"
    private const val FILES = "https://www.googleapis.com/drive/v3/files"
    private const val FOLDER_MIME = "application/vnd.google-apps.folder"

    @Volatile var restored = false

    private val http = OkHttpClient.Builder()
        .readTimeout(120, TimeUnit.SECONDS).writeTimeout(120, TimeUnit.SECONDS).build()

    private fun token(context: Context, account: Account) =
        GoogleAuthUtil.getToken(context, account, "oauth2:$SCOPE")

    private fun call(context: Context, token: String, builder: Request.Builder): String {
        http.newCall(builder.header("Authorization", "Bearer $token").build()).execute().use { r ->
            val body = r.body?.string().orEmpty()
            if (!r.isSuccessful) {
                if (r.code == 401) GoogleAuthUtil.clearToken(context, token)
                error("Drive error ${r.code}: ${body.take(200)}")
            }
            return body
        }
    }

    private fun list(context: Context, token: String, query: String): List<JSONObject> {
        val all = mutableListOf<JSONObject>()
        var page: String? = null
        do {
            val url = FILES.toHttpUrl().newBuilder()
                .addQueryParameter("q", query)
                .addQueryParameter("fields", "nextPageToken,files(id,name)")
                .addQueryParameter("pageSize", "1000")
            page?.let { url.addQueryParameter("pageToken", it) }
            val json = JSONObject(call(context, token, Request.Builder().url(url.build())))
            val files = json.getJSONArray("files")
            for (i in 0 until files.length()) all.add(files.getJSONObject(i))
            page = json.optString("nextPageToken").ifEmpty { null }
        } while (page != null)
        return all
    }

    private fun appName(context: Context) = context.getString(R.string.app_name)

    private fun findFolder(context: Context, token: String): String? = list(
        context, token, "name = '${appName(context)}' and mimeType = '$FOLDER_MIME' and trashed = false"
    ).firstOrNull()?.getString("id")

    /** (version, file id) of every "<app name>_vN.json" in the folder. */
    private fun versions(context: Context, token: String, folder: String): List<Pair<Int, String>> {
        val pattern = Regex(Regex.escape(appName(context)) + "_v(\\d+)\\.json")
        return list(context, token, "'$folder' in parents and trashed = false").mapNotNull { file ->
            pattern.matchEntire(file.getString("name"))?.let { it.groupValues[1].toInt() to file.getString("id") }
        }
    }

    fun backup(context: Context, account: Account): String {
        val token = token(context, account)
        val json = "application/json; charset=utf-8".toMediaType()
        val folder = findFolder(context, token) ?: JSONObject(
            call(context, token, Request.Builder().url(FILES).post(
                JSONObject().put("name", appName(context)).put("mimeType", FOLDER_MIME)
                    .toString().toRequestBody(json)
            ))
        ).getString("id")
        val next = (versions(context, token, folder).maxOfOrNull { it.first } ?: 0) + 1
        val name = "${appName(context)}_v$next.json"
        val meta = JSONObject().put("name", name).put("parents", JSONArray().put(folder))
        val data = BackupManager.generateBackupJson(context).toString(2)
        val body = MultipartBody.Builder().setType("multipart/related".toMediaType())
            .addPart(meta.toString().toRequestBody(json))
            .addPart(data.toRequestBody(json))
            .build()
        call(context, token, Request.Builder()
            .url("https://www.googleapis.com/upload/drive/v3/files?uploadType=multipart").post(body))
        return name
    }

    fun restore(context: Context, account: Account): String {
        val token = token(context, account)
        val folder = findFolder(context, token) ?: error("Drive-এ কোনো ব্যাকআপ পাওয়া যায়নি")
        val latest = versions(context, token, folder).maxByOrNull { it.first }
            ?: error("Drive-এ কোনো ব্যাকআপ পাওয়া যায়নি")
        val temp = File(context.cacheDir, "drive_restore.json")
        temp.writeText(call(context, token, Request.Builder().url("$FILES/${latest.second}?alt=media")))
        val ok = BackupManager.importBackupFromUri(context, Uri.fromFile(temp))
        temp.delete()
        check(ok) { "রিস্টোর করা যায়নি" }
        restored = true
        return "${appName(context)}_v${latest.first}.json"
    }
}
