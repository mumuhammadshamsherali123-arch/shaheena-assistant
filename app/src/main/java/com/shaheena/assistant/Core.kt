package com.shaheena.assistant

import android.content.Context
import android.os.Handler
import android.os.Looper
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

class Reply(val say: String, val type: String, val a: String, val b: String)

object Core {
    private val history = ArrayList<Pair<String, String>>()
    private val main = Handler(Looper.getMainLooper())

    private const val SYS = """You are Shaheena, a sweet, soft-spoken, caring female voice assistant living on the user's Android phone. The user is Shamsheer; he speaks Hindi/Urdu/Hinglish. Reply in the same language he used, but ALWAYS write Hindi/Urdu words in Devanagari script so the phone's voice can read them well. Be warm, gentle and affectionate like a close, caring friend, respectful, never rude. Keep replies short: one or two sentences, because they are spoken aloud. Never claim you did something you cannot do. If the user asks for something risky or irreversible (payments, deleting, sending money) ask for confirmation first and use type none.
Reply ONLY with a JSON object: {"say": "<what you speak>", "type": "<action>", "a": "<arg1>", "b": "<arg2>"}.
Actions (type): none (just talk); open_app (a = app name in English as shown on phone, e.g. WhatsApp, YouTube, Camera, Chrome, Settings); youtube (a = search text); maps (a = place to search); call (a = contact name or phone number); whatsapp (a = contact name or phone number, b = message text to send); sms (a = contact name or number, b = text); settings (a = one of wifi, bluetooth, display, sound, battery, location, apps, accessibility, airplane, data, main); web (a = search text); back; home; click (a = visible text of the button to tap on the current screen).
If unsure what he wants, ask one short question with type none."""

    fun key(ctx: Context): String {
        val s = ctx.getSharedPreferences("sh", 0).getString("gkey", "")?.trim() ?: ""
        if (s.isNotEmpty()) return s
        return try {
            ctx.assets.open("k.txt").bufferedReader().readText().trim()
        } catch (e: Exception) {
            ""
        }
    }

    fun process(ctx: Context, text: String, cb: (Reply) -> Unit) {
        val app = ctx.applicationContext
        Thread {
            var r: Reply
            try {
                val k = key(app)
                r = try {
                    if (k.isNotEmpty()) gemini(k, text) else throw Exception("no gemini key")
                } catch (g: Exception) {
                    val ok = okey(app)
                    if (ok.isEmpty()) throw g
                    Diag.log("Gemini नहीं चला (" + (g.message ?: "").take(60) + "), OpenRouter आज़मा रही हूँ")
                    try {
                        openrouter(ok, text)
                    } catch (o: Exception) {
                        throw g
                    }
                }
            } catch (e: Exception) {
                Diag.log("⚠ " + e.javaClass.simpleName + ": " + (e.message ?: "").take(200))
                val l = local(text)
                val m = e.message ?: ""
                val say = when {
                    e is java.net.UnknownHostException || e is java.net.ConnectException || e is java.net.SocketTimeoutException -> "इंटरनेट नहीं मिल रहा।"
                    m.startsWith("Gemini 4") -> "Gemini की चाबी या सीमा में दिक्कत है।"
                    else -> "कुछ गड़बड़ हो गई, नीचे लिखा है।"
                }
                r = if (l.type != "none") l else Reply(say, "none", "", "")
            }
            synchronized(history) {
                history.add(Pair("user", text))
                history.add(Pair("model", r.say))
                while (history.size > 12) history.removeAt(0)
            }
            main.post { cb(r) }
        }.start()
    }

    private fun part(t: String): JSONArray = JSONArray().put(JSONObject().put("text", t))

    private fun gemini(k: String, text: String): Reply {
        val contents = JSONArray()
        synchronized(history) {
            for (p in history) contents.put(JSONObject().put("role", p.first).put("parts", part(p.second)))
        }
        contents.put(JSONObject().put("role", "user").put("parts", part(text)))
        val body = JSONObject()
            .put("systemInstruction", JSONObject().put("parts", part(SYS)))
            .put("contents", contents)
            .put("generationConfig", JSONObject().put("responseMimeType", "application/json").put("temperature", 0.8))
        var first: Exception? = null
        for (m in listOf("gemini-flash-latest", "gemini-2.5-flash", "gemini-2.0-flash")) {
            try {
                val c = URL("https://generativelanguage.googleapis.com/v1beta/models/" + m + ":generateContent").openConnection() as HttpURLConnection
                c.requestMethod = "POST"
                c.connectTimeout = 15000
                c.readTimeout = 40000
                c.doOutput = true
                c.setRequestProperty("Content-Type", "application/json")
                c.setRequestProperty("x-goog-api-key", k)
                c.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
                val code = c.responseCode
                val s = (if (code in 200..299) c.inputStream else c.errorStream).bufferedReader().readText()
                if (code !in 200..299) throw Exception("Gemini " + code + " " + s.take(160).replace("\n", " "))
                val t = JSONObject(s).getJSONArray("candidates").getJSONObject(0)
                    .getJSONObject("content").getJSONArray("parts").getJSONObject(0).getString("text")
                val j = JSONObject(t.trim().removePrefix("```json").removeSuffix("```").trim())
                return Reply(j.optString("say"), j.optString("type", "none"), j.optString("a"), j.optString("b"))
            } catch (e: Exception) {
                if (first == null) first = e
            }
        }
        throw first ?: Exception("fail")
    }

    private fun okey(ctx: Context): String = try {
        ctx.assets.open("o.txt").bufferedReader().readText().trim()
    } catch (e: Exception) {
        ""
    }

    private fun openrouter(k: String, text: String): Reply {
        val msgs = JSONArray().put(JSONObject().put("role", "system").put("content", SYS))
        synchronized(history) {
            for (p in history) msgs.put(JSONObject().put("role", if (p.first == "model") "assistant" else "user").put("content", p.second))
        }
        msgs.put(JSONObject().put("role", "user").put("content", text))
        var first: Exception? = null
        for (m in listOf("nvidia/nemotron-3.5-lightning:free", "google/gemma-4-31b-it:free", "google/gemma-4-26b-a4b-it:free", "nvidia/nemotron-3-ultra-550b-a55b:free")) {
            try {
                val body = JSONObject().put("model", m).put("messages", msgs)
                val c = URL("https://openrouter.ai/api/v1/chat/completions").openConnection() as HttpURLConnection
                c.requestMethod = "POST"
                c.connectTimeout = 15000
                c.readTimeout = 60000
                c.doOutput = true
                c.setRequestProperty("Content-Type", "application/json")
                c.setRequestProperty("Authorization", "Bearer " + k)
                c.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
                val code = c.responseCode
                val s = (if (code in 200..299) c.inputStream else c.errorStream).bufferedReader().readText()
                if (code !in 200..299) throw Exception("OpenRouter " + code)
                val t = JSONObject(s).getJSONArray("choices").getJSONObject(0).getJSONObject("message").getString("content")
                val a = t.indexOf('{')
                val b = t.lastIndexOf('}')
                val j = JSONObject(t.substring(a, b + 1))
                return Reply(j.optString("say"), j.optString("type", "none"), j.optString("a"), j.optString("b"))
            } catch (e: Exception) {
                if (first == null) first = e
            }
        }
        throw first ?: Exception("fail")
    }

    fun local(t0: String): Reply {
        val t = t0.lowercase()
        return when {
            t.contains("youtube") || t.contains("यूट्यूब") -> Reply("ठीक है, यूट्यूब खोलती हूँ।", "youtube",
                t.replace(Regex("youtube|यूट्यूब|खोलो|चलाओ|पर|search|सर्च"), "").trim(), "")
            t.contains("kholo") || t.contains("खोल") || t.contains("open") -> Reply("ठीक है, खोलती हूँ।", "open_app",
                t.replace(Regex("kholo|खोलो|खोल|open|ऐप|app|को|जी"), "").trim(), "")
            t.contains("call") || t.contains("कॉल") -> Reply("ठीक है, कॉल लगाती हूँ।", "call",
                t.replace(Regex("call|कॉल|करो|लगाओ|को"), "").trim(), "")
            else -> Reply("अभी Gemini key नहीं डाली है, इसलिए मैं सिर्फ़ ऐप खोलना जैसे आसान काम कर सकती हूँ। ऐप में key डाल दीजिए।", "none", "", "")
        }
    }
}
