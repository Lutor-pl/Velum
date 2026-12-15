// Velum
// Copyright © 2026 Lutor (https://github.com/Lutor-pl)

package app.lutor.velum

import android.content.Context
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.security.KeyStore
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Ein Benutzer der App = ein Immich-Konto (E-Mail und Passwort).
 * Der Hauptnutzer braucht keine PIN, solange er allein ist; sobald es mehrere Benutzer gibt, hat jeder eine PIN.
 */
data class Account(
    val id: String,          // Immich-Benutzer-ID
    val name: String,
    val email: String,
    val main: Boolean,
    val pinHash: String?,
    val token: String,       // verschlüsselt gespeichert
    val password: String,    // verschlüsselt gespeichert, für neue Anmeldung, falls die Sitzung abläuft
) {
    val hasPin get() = pinHash != null
    val initial get() = (name.ifBlank { email }).firstOrNull()?.uppercase() ?: "?"
    val firstName get() = name.ifBlank { email.substringBefore('@') }.substringBefore(' ')
}

/** Serveradressen: lokal (Heimnetz) und von außen (Internetadresse). Die App nimmt, was gerade erreichbar ist. */
class Accounts(context: Context) {
    private val prefs = context.getSharedPreferences("accounts", Context.MODE_PRIVATE)

    var localUrl by mutableStateOf(prefs.getString("local", "") ?: "")
        private set
    var externalUrl by mutableStateOf(prefs.getString("external", "") ?: "")
        private set
    var list by mutableStateOf(load())
        private set
    var slideSeconds: Int
        get() = prefs.getInt("slide", 6)
        set(v) { prefs.edit().putInt("slide", v).apply() }

    val hasServer get() = localUrl.isNotBlank() || externalUrl.isNotBlank()
    val main get() = list.firstOrNull { it.main } ?: list.firstOrNull()
    /** Abfrage „Wer schaut gerade?“ nur bei mehreren Benutzern oder wenn der Hauptnutzer selbst eine PIN gesetzt hat. */
    val needsPicker get() = list.size > 1 || (list.size == 1 && list[0].hasPin)

    fun setServer(local: String, external: String) {
        localUrl = ServerUrl.normalize(local); externalUrl = ServerUrl.normalize(external)
        prefs.edit().putString("local", localUrl).putString("external", externalUrl).apply()
    }

    fun put(a: Account) {
        list = (list.filter { it.id != a.id } + a).sortedByDescending { it.main }
        save()
    }

    fun remove(id: String) {
        val wasMain = list.firstOrNull { it.id == id }?.main == true
        list = list.filter { it.id != id }
        if (wasMain && list.isNotEmpty()) list = listOf(list[0].copy(main = true)) + list.drop(1)
        save()
    }

    fun setPin(id: String, pin: String?) { list.firstOrNull { it.id == id }?.let { put(it.copy(pinHash = pin?.let(::hash))) } }
    fun checkPin(a: Account, pin: String) = a.pinHash == null || a.pinHash == hash(pin)
    fun updateToken(id: String, token: String) { list.firstOrNull { it.id == id }?.let { put(it.copy(token = token)) } }

    var lastUserId: String?
        get() = prefs.getString("last", null)
        set(v) { prefs.edit().putString("last", v).apply() }

    private fun load(): List<Account> = runCatching {
        val a = JSONArray(prefs.getString("list", "[]"))
        (0 until a.length()).map { a.getJSONObject(it) }.map {
            Account(it.getString("id"), it.optString("name"), it.optString("email"), it.optBoolean("main"),
                it.optString("pin").ifBlank { null }, Secret.open(it.optString("token")), Secret.open(it.optString("pw")))
        }
    }.getOrDefault(emptyList())

    private fun save() {
        val a = JSONArray()
        for (x in list) a.put(JSONObject().put("id", x.id).put("name", x.name).put("email", x.email).put("main", x.main)
            .put("pin", x.pinHash ?: "").put("token", Secret.seal(x.token)).put("pw", Secret.seal(x.password)))
        prefs.edit().putString("list", a.toString()).apply()
    }

    private fun hash(pin: String): String =
        MessageDigest.getInstance("SHA-256").digest("velum:$pin".toByteArray()).joinToString("") { "%02x".format(it) }
}

object ServerUrl {
    fun normalize(raw: String): String {
        var s = raw.trim().trimEnd('/')
        if (s.isEmpty() || s == "http:" || s == "https:" || s == "http://" || s == "https://") return ""
        if (!s.startsWith("http://") && !s.startsWith("https://")) s = "http://$s"
        return s.removeSuffix("/api")
    }

    /** Prüft, ob unter der Adresse ein Immich-Server antwortet. */
    suspend fun ping(base: String, timeoutMs: Int = 2500): Boolean = withContext(Dispatchers.IO) {
        if (base.isBlank()) return@withContext false
        runCatching {
            val c = URL("$base/api/server/ping").openConnection() as HttpURLConnection
            c.connectTimeout = timeoutMs; c.readTimeout = timeoutMs
            try { c.responseCode == 200 && c.inputStream.bufferedReader().readText().contains("pong") } finally { c.disconnect() }
        }.getOrDefault(false)
    }

    /** Zuerst die lokale Adresse (schnell, im Heimnetz), sonst die Internetadresse – wie in der Immich-App. */
    suspend fun resolve(local: String, external: String): String? = coroutineScope {
        val l = async { ping(local, 1500) }
        val e = async { ping(external, 6000) }
        when {
            withTimeoutOrNull(2000) { l.await() } == true -> { e.cancel(); local }
            e.await() -> external
            else -> null
        }
    }

    /** Anmeldung mit E-Mail und Passwort. Liefert Token, Benutzer-ID und Namen. */
    suspend fun login(base: String, email: String, password: String): Triple<String, String, String> = withContext(Dispatchers.IO) {
        val c = URL("$base/api/auth/login").openConnection() as HttpURLConnection
        try {
            c.requestMethod = "POST"; c.connectTimeout = 10_000; c.readTimeout = 20_000; c.doOutput = true
            c.setRequestProperty("Content-Type", "application/json")
            c.outputStream.use { it.write(JSONObject().put("email", email.trim()).put("password", password).toString().toByteArray()) }
            val code = c.responseCode
            if (code !in 200..299) throw ApiException(code, "HTTP $code")
            val o = JSONObject(c.inputStream.bufferedReader().readText())
            Triple(o.getString("accessToken"), o.getString("userId"), o.optString("name"))
        } finally { c.disconnect() }
    }
}

/** Verschlüsselt Token und Passwort mit einem Schlüssel aus dem Android-Schlüsselspeicher (ab Android 6). */
private object Secret {
    private const val ALIAS = "velum-secret"
    private fun key(): SecretKey? {
        if (Build.VERSION.SDK_INT < 23) return null
        return runCatching {
            val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            (ks.getKey(ALIAS, null) as? SecretKey) ?: KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
                init(KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
            }.generateKey()
        }.getOrNull()
    }

    fun seal(plain: String): String {
        if (plain.isEmpty()) return ""
        val k = key() ?: return "p:" + Base64.encodeToString(plain.toByteArray(), Base64.NO_WRAP)
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, k) }
        val out = c.iv + c.doFinal(plain.toByteArray())
        return "k:" + Base64.encodeToString(out, Base64.NO_WRAP)
    }

    fun open(s: String): String = runCatching {
        when {
            s.startsWith("p:") -> String(Base64.decode(s.drop(2), Base64.NO_WRAP))
            s.startsWith("k:") -> {
                val b = Base64.decode(s.drop(2), Base64.NO_WRAP)
                val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, b, 0, 12)) }
                String(c.doFinal(b, 12, b.size - 12))
            }
            else -> ""
        }
    }.getOrDefault("")
}
