package my.fgestudio.chargelink.data

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.URLEncoder
import java.net.UnknownHostException
import java.nio.charset.StandardCharsets
import java.security.SecureRandom
import java.util.Locale
import java.util.UUID
import java.util.concurrent.Executors

data class FirebaseServiceAccount(
    val projectId: String,
    val clientEmail: String,
    val privateKey: String,
)

data class CloudflareDeployRequest(
    val apiToken: String,
    val workerName: String = "charge-link-api",
    val accessKey: String = "",
    val firebaseAccount: FirebaseServiceAccount? = null,
    val webhookUrl: String = "",
    val webhookSecret: String = "",
)

sealed class CloudflareDeployResult {
    data class Success(
        val workerUrl: String,
        val upgraded: Boolean,
        val firebaseConfigured: Boolean,
        val accessKeyRequired: Boolean,
        val webhookConfigured: Boolean = false,
        val protocolVersion: Int = 4,
    ) : CloudflareDeployResult()

    data class Error(
        val message: String,
    ) : CloudflareDeployResult()
}

/**
 * Pure HTTPS client talking exclusively to https://api.cloudflare.com to deploy or safely upgrade
 * the user's own ChargeLink Cloudflare Worker right inside the Android app.
 *
 * Security guarantees:
 * - The Cloudflare API Token is used only in memory for this single deployment call and NEVER persisted.
 * - Upgrading an existing Worker strictly preserves its CHARGE_ROOMS KV namespace and any existing secrets,
 *   and performs a post-deploy /settings verification to confirm zero bindings were dropped.
 */
object CloudflareDeployer {
    private const val CF_API = "https://api.cloudflare.com/client/v4"
    private const val CONNECT_TIMEOUT_MS = 10_000
    private const val READ_TIMEOUT_MS = 20_000
    private const val OVERALL_TIMEOUT_MS = 65_000L
    private const val KV_TITLE = "CHARGE_ROOMS"
    private val WORKER_NAME_REGEX = Regex("^[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?$")
    private val SUBDOMAIN_REGEX = Regex("^[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?$")
    private val TOKEN_REGEX = Regex("^[\\x21-\\x7E]{16,512}$")

    private val disconnectExecutor = Executors.newCachedThreadPool { runnable ->
        Thread(runnable, "ChargeLink-CfDisconnect").apply { isDaemon = true }
    }

    private fun isZh(): Boolean = Locale.getDefault().language.startsWith("zh")
    private fun msg(zh: String, en: String): String = if (isZh()) zh else en

    fun sanitizeWorkerName(raw: String): String {
        val cleaned = raw.trim().lowercase(Locale.US)
            .replace(Regex("[^a-z0-9-]+"), "-")
            .trim('-')
            .take(63)
        return if (cleaned.isEmpty()) "charge-link-api" else cleaned
    }

    fun isValidWorkerName(name: String): Boolean = WORKER_NAME_REGEX.matches(name)

    fun isValidWebhookUrl(raw: String): Boolean {
        val trimmed = raw.trim()
        if (trimmed.isEmpty() || trimmed.length > 512) return false
        if (trimmed.any { it.isWhitespace() }) return false
        return runCatching {
            val uri = java.net.URI(trimmed)
            if (!uri.scheme.equals("https", ignoreCase = true)) return@runCatching false
            if (uri.userInfo != null) return@runCatching false
            val host = uri.host?.lowercase(Locale.US)?.trim() ?: return@runCatching false
            if (host.isEmpty() || host.startsWith(".") || host.endsWith(".") || host.contains("..") || !host.contains(".")) {
                return@runCatching false
            }
            if (uri.port != -1 && uri.port !in 1..65535) return@runCatching false
            !isPrivateOrLoopbackHost(host)
        }.getOrDefault(false)
    }

    private fun isPrivateOrLoopbackHost(host: String): Boolean {
        val bare = host.trim('[', ']').lowercase(Locale.US)
        if (bare == "localhost" || bare.endsWith(".localhost") || bare.endsWith(".local") || bare.endsWith(".internal")) {
            return true
        }
        if (bare.contains(":")) return true
        val labels = bare.split('.')
        val allNumericLike = labels.isNotEmpty() && labels.all { label ->
            if (label.isEmpty()) return@all false
            if (label.startsWith("0x")) {
                label.length > 2 && label.drop(2).all { it in '0'..'9' || it in 'a'..'f' }
            } else {
                label.all { it in '0'..'9' }
            }
        }
        if (allNumericLike) {
            if (labels.size != 4) return true
            if (labels.any { it.startsWith("0x") || (it.length > 1 && it.startsWith("0")) }) return true
            val parts = labels.mapNotNull { it.toIntOrNull() }
            if (parts.size != 4 || parts.any { it !in 0..255 }) return true
            val (a, b) = parts[0] to parts[1]
            if (a == 0 || a == 10 || a == 127 || a >= 224) return true
            if (a == 169 && b == 254) return true
            if (a == 192 && b == 168) return true
            if (a == 172 && b in 16..31) return true
            if (a == 100 && b in 64..127) return true
        }
        return false
    }

    fun parseFirebaseServiceAccountJson(rawJson: String): FirebaseServiceAccount? {
        val trimmed = rawJson.trim()
        if (!trimmed.startsWith("{") || !trimmed.endsWith("}")) return null
        val json = runCatching { JSONObject(trimmed) }.getOrNull() ?: return null
        val projectId = json.optString("project_id", "").trim()
        val clientEmail = json.optString("client_email", "").trim()
        val privateKey = json.optString("private_key", "").trim()
        if (projectId.isEmpty() || clientEmail.isEmpty() || !privateKey.contains("PRIVATE KEY")) {
            return null
        }
        return FirebaseServiceAccount(projectId, clientEmail, privateKey)
    }

    fun generateRandomAccessKey(length: Int = 20): String {
        val alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789"
        val random = SecureRandom()
        val sb = StringBuilder("CL-")
        repeat(length) {
            sb.append(alphabet[random.nextInt(alphabet.length)])
        }
        return sb.toString()
    }

    suspend fun deployFromAssets(
        context: Context,
        request: CloudflareDeployRequest,
        onProgress: (String) -> Unit = {},
    ): CloudflareDeployResult = withContext(Dispatchers.IO) {
        val workerSource = runCatching {
            context.assets.open("worker.js").bufferedReader(StandardCharsets.UTF_8).use { it.readText() }
        }.getOrNull()
        if (workerSource.isNullOrBlank()) {
            return@withContext CloudflareDeployResult.Error(
                msg("安装包内缺少内置 worker.js 文件。", "Bundled worker.js asset is missing in this APK."),
            )
        }
        deploy(request = request, workerSource = workerSource, onProgress = onProgress)
    }

    suspend fun deploy(
        request: CloudflareDeployRequest,
        workerSource: String,
        onProgress: (String) -> Unit = {},
    ): CloudflareDeployResult = withContext(Dispatchers.IO) {
        val token = request.apiToken.trim()
        if (!TOKEN_REGEX.matches(token)) {
            return@withContext CloudflareDeployResult.Error(
                msg(
                    "Cloudflare API Token 格式无效，请粘贴不含空格或换行的完整 Token。",
                    "Invalid Cloudflare API Token format. Paste the complete token with no spaces or newlines.",
                ),
            )
        }
        val workerName = sanitizeWorkerName(request.workerName)
        if (!isValidWorkerName(workerName)) {
            return@withContext CloudflareDeployResult.Error(
                msg(
                    "Worker 名称只能包含小写字母、数字和短横线。",
                    "Worker name may only contain lowercase letters, digits, and hyphens.",
                ),
            )
        }
        val trimmedWebhookUrl = request.webhookUrl.trim()
        if (trimmedWebhookUrl.isNotEmpty() && !isValidWebhookUrl(trimmedWebhookUrl)) {
            return@withContext CloudflareDeployResult.Error(
                msg(
                    "智能插座 Webhook 地址必须是公网有效的 https:// URL（禁止内网/本地地址）。",
                    "Smart-plug Webhook URL must be a valid public https:// URL.",
                ),
            )
        }
        val trimmedWebhookSecret = request.webhookSecret.trim().filter { it.code in 0x20..0x7E }.take(256)

        try {
            withTimeout(OVERALL_TIMEOUT_MS) {
                // 1. Discover Cloudflare Account ID (multi-account aware: prefer the account hosting this Worker)
                onProgress(msg("1/5 正在验证 Cloudflare 账号权限…", "1/5 Verifying Cloudflare account permissions…"))
                val accountsResp = cfRequest("GET", "/accounts?per_page=20", token)
                val accounts = accountsResp.optJSONArray("result")
                if (accounts == null || accounts.length() == 0) {
                    return@withTimeout CloudflareDeployResult.Error(
                        msg(
                            "无法读取 Cloudflare 账号，请确认 API Token 拥有 Workers Scripts、Workers KV 与 Account Settings（只读）权限。",
                            "Unable to read Cloudflare accounts. Ensure the API Token has Workers Scripts, Workers KV, and Account Settings (Read) permissions.",
                        ),
                    )
                }
                val encWorker = urlEncode(workerName)
                var selectedAccountId = accounts.getJSONObject(0).getString("id")
                var existingSettings: JSONObject? = null
                if (accounts.length() > 1) {
                    for (idx in 0 until accounts.length()) {
                        val candidateId = accounts.optJSONObject(idx)?.optString("id", "").orEmpty()
                        if (candidateId.isEmpty()) continue
                        val candidateEnc = urlEncode(candidateId)
                        val found = try {
                            cfRequest("GET", "/accounts/$candidateEnc/workers/scripts/$encWorker/settings", token)
                                .optJSONObject("result")
                        } catch (e: CfApiException) {
                            if (e.httpStatus == 403 || e.httpStatus == 404 || e.cfCode == 10007) null else throw e
                        }
                        if (found != null) {
                            selectedAccountId = candidateId
                            existingSettings = found
                            break
                        }
                    }
                }
                val encAccount = urlEncode(selectedAccountId)

                // 2. Fetch workers.dev subdomain
                onProgress(msg("2/5 正在获取你的专属 workers.dev 子域名…", "2/5 Fetching your workers.dev subdomain…"))
                val subdomainResp = try {
                    cfRequest("GET", "/accounts/$encAccount/workers/subdomain", token)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    null
                }
                val subdomain = subdomainResp?.optJSONObject("result")?.optString("subdomain", "")?.trim()?.lowercase(Locale.US).orEmpty()
                if (subdomain.isEmpty() || !SUBDOMAIN_REGEX.matches(subdomain)) {
                    return@withTimeout CloudflareDeployResult.Error(
                        msg(
                            "尚未启用免费的 workers.dev 子域名。请先打开 Cloudflare 控制台进入 Workers & Pages 启用一次默认子域名后再重试。",
                            "Your free workers.dev subdomain is not enabled yet. Open Cloudflare Dashboard → Workers & Pages once to enable it, then retry.",
                        ),
                    )
                }

                // 3. Check if Worker already exists (safe upgrade vs fresh deploy).
                // Only treat explicit HTTP 404 / CF 10007 (script_not_found) as a fresh deploy;
                // abort on any other error so an existing Worker's secrets & KV are NEVER wiped.
                onProgress(msg("3/5 正在检查现有 Worker 与 CHARGE_ROOMS 数据库…", "3/5 Inspecting existing Worker and CHARGE_ROOMS KV…"))
                if (existingSettings == null) {
                    existingSettings = try {
                        cfRequest("GET", "/accounts/$encAccount/workers/scripts/$encWorker/settings", token)
                            .optJSONObject("result")
                    } catch (e: CfApiException) {
                        if (e.httpStatus == 404 || e.cfCode == 10007) {
                            null
                        } else {
                            throw e
                        }
                    }
                }
                val existingBindings = existingSettings?.optJSONArray("bindings")
                val upgraded = existingSettings != null

                val overrideNames = mutableSetOf<String>()
                val newSecrets = linkedMapOf<String, String>()
                request.firebaseAccount?.let { fb ->
                    newSecrets["FIREBASE_PROJECT_ID"] = fb.projectId
                    newSecrets["FIREBASE_CLIENT_EMAIL"] = fb.clientEmail
                    newSecrets["FIREBASE_PRIVATE_KEY"] = fb.privateKey
                    overrideNames += listOf("FIREBASE_PROJECT_ID", "FIREBASE_CLIENT_EMAIL", "FIREBASE_PRIVATE_KEY")
                }
                val trimmedKey = request.accessKey.trim().filter { it.code in 0x20..0x7E }
                if (trimmedKey.isNotEmpty()) {
                    newSecrets["SERVER_ACCESS_KEY"] = trimmedKey
                    overrideNames += "SERVER_ACCESS_KEY"
                }
                if (trimmedWebhookUrl.isNotEmpty()) {
                    newSecrets["ALERT_WEBHOOK_URL"] = trimmedWebhookUrl
                    overrideNames += "ALERT_WEBHOOK_URL"
                }
                if (trimmedWebhookSecret.isNotEmpty()) {
                    newSecrets["ALERT_WEBHOOK_SECRET"] = trimmedWebhookSecret
                    overrideNames += "ALERT_WEBHOOK_SECRET"
                }

                val bindingsArray = JSONArray()
                val preservedBindingNames = linkedSetOf<String>()
                var hasKvBinding = false

                if (upgraded && existingBindings != null) {
                    for (i in 0 until existingBindings.length()) {
                        val b = existingBindings.getJSONObject(i)
                        val bName = b.optString("name", "")
                        val bType = b.optString("type", "")
                        if (bName == KV_TITLE && bType == "kv_namespace") {
                            hasKvBinding = true
                        }
                        if (bName.isNotEmpty() && bName !in overrideNames) {
                            preservedBindingNames += bName
                            bindingsArray.put(
                                JSONObject()
                                    .put("name", bName)
                                    .put("type", "inherit"),
                            )
                        }
                    }
                }

                if (!hasKvBinding) {
                    val kvId = ensureChargeRoomsKv(encAccount, token)
                    bindingsArray.put(
                        JSONObject()
                            .put("name", KV_TITLE)
                            .put("type", "kv_namespace")
                            .put("namespace_id", kvId),
                    )
                }

                for ((secretName, secretValue) in newSecrets) {
                    bindingsArray.put(
                        JSONObject()
                            .put("name", secretName)
                            .put("type", "secret_text")
                            .put("text", secretValue),
                    )
                }

                // 4. Upload ES module Worker + bindings
                onProgress(
                    if (upgraded) {
                        msg("4/5 正在升级 Worker 代码（自动保留原有 KV 与密钥）…", "4/5 Upgrading Worker code (preserving existing KV & secrets)…")
                    } else {
                        msg("4/5 正在上传并部署新版 Worker…", "4/5 Uploading and deploying new Worker…")
                    },
                )
                val metadata = JSONObject()
                    .put("main_module", "worker.js")
                    .put("compatibility_date", existingSettings?.optString("compatibility_date")?.takeIf { it.isNotBlank() } ?: "2026-08-23")
                    .put("bindings", bindingsArray)
                if (existingSettings != null) {
                    metadata.put("keep_bindings", JSONArray().put("kv_namespace").put("plain_text").put("secret_text"))
                    existingSettings.optJSONArray("compatibility_flags")?.let { metadata.put("compatibility_flags", it) }
                    existingSettings.optJSONObject("observability")?.let { metadata.put("observability", it) }
                    if (existingSettings.has("logpush")) metadata.put("logpush", existingSettings.optBoolean("logpush"))
                    existingSettings.optJSONObject("limits")?.let { metadata.put("limits", it) }
                    existingSettings.optString("usage_model").takeIf { it.isNotBlank() }?.let { metadata.put("usage_model", it) }
                }

                val uploadPath = if (upgraded) {
                    "/accounts/$encAccount/workers/scripts/$encWorker?bindings_inherit=strict"
                } else {
                    "/accounts/$encAccount/workers/scripts/$encWorker"
                }
                cfUploadWorker(uploadPath, token, metadata.toString(), workerSource)

                // Verify post-deploy bindings survived intact on upgrade
                var postWebhookConfigured = trimmedWebhookUrl.isNotEmpty()
                runCatching {
                    val postSettings = cfRequest("GET", "/accounts/$encAccount/workers/scripts/$encWorker/settings", token)
                        .optJSONObject("result")
                    val postBindings = postSettings?.optJSONArray("bindings")
                    if (postBindings != null) {
                        val afterNames = mutableSetOf<String>()
                        for (i in 0 until postBindings.length()) {
                            val name = postBindings.optJSONObject(i)?.optString("name", "").orEmpty()
                            if (name.isNotEmpty()) afterNames += name
                        }
                        if ("ALERT_WEBHOOK_URL" in afterNames) {
                            postWebhookConfigured = true
                        }
                        if (upgraded && preservedBindingNames.isNotEmpty()) {
                            val missing = preservedBindingNames.filter { it !in afterNames }
                            if (missing.isNotEmpty()) {
                                throw IllegalStateException(
                                    msg(
                                        "部署后校验发现缺失绑定: ${missing.joinToString(", ")}，请在 Cloudflare 控制台核对。",
                                        "Post-deploy check detected missing bindings: ${missing.joinToString(", ")}. Please verify in Cloudflare Dashboard.",
                                    ),
                                )
                            }
                        }
                    }
                }.onFailure { err ->
                    if (err is CancellationException || err is IllegalStateException) throw err
                }

                // Enable workers.dev route
                runCatching {
                    cfRequest(
                        method = "POST",
                        path = "/accounts/$encAccount/workers/scripts/$encWorker/subdomain",
                        token = token,
                        jsonBody = JSONObject().put("enabled", true).toString(),
                    )
                }.onFailure { err ->
                    if (err is CancellationException) throw err
                }

                // 5. Verify live /health (5 attempts × 1.5s for global edge propagation)
                val workerUrl = "https://$workerName.$subdomain.workers.dev"
                onProgress(msg("5/5 正在验证 $workerUrl/health …", "5/5 Verifying $workerUrl/health …"))
                var health: HealthStatus? = null
                for (attempt in 0 until 5) {
                    if (attempt > 0) delay(1_500L)
                    val check = BackendClient(workerUrl, trimmedKey).checkHealth()
                    if (check is ApiResult.Success && check.value.ok) {
                        health = check.value
                        break
                    }
                }

                CloudflareDeployResult.Success(
                    workerUrl = workerUrl,
                    upgraded = upgraded,
                    firebaseConfigured = health?.firebaseConfigured ?: (request.firebaseAccount != null),
                    accessKeyRequired = health?.accessKeyRequired ?: trimmedKey.isNotEmpty(),
                    webhookConfigured = health?.webhookConfigured ?: postWebhookConfigured,
                    protocolVersion = health?.protocolVersion ?: 4,
                )
            }
        } catch (_: TimeoutCancellationException) {
            CloudflareDeployResult.Error(
                msg("连接 Cloudflare 超时，请检查网络或切换稳定 Wi-Fi 后重试。", "Timed out connecting to Cloudflare. Check your connection and try again."),
            )
        } catch (e: CancellationException) {
            throw e
        } catch (_: SocketTimeoutException) {
            CloudflareDeployResult.Error(
                msg("连接 Cloudflare 超时，请检查网络或切换稳定 Wi-Fi 后重试。", "Timed out connecting to Cloudflare. Check your connection and try again."),
            )
        } catch (_: UnknownHostException) {
            CloudflareDeployResult.Error(
                msg("无法解析 api.cloudflare.com，请检查当前网络连接。", "Unable to resolve api.cloudflare.com. Check your network connection."),
            )
        } catch (e: CfApiException) {
            CloudflareDeployResult.Error(
                e.message ?: msg("Cloudflare API 请求失败，请检查权限。", "Cloudflare API request failed. Check token permissions."),
            )
        } catch (e: IllegalStateException) {
            CloudflareDeployResult.Error(
                e.message ?: msg("部署失败，请检查 Cloudflare API Token 权限。", "Deployment failed. Check Cloudflare API Token permissions."),
            )
        } catch (_: Exception) {
            // Never echo raw runtime exceptions (e.g. header validation errors) that could contain API tokens.
            CloudflareDeployResult.Error(
                msg("部署失败，请检查网络连接和 Cloudflare API Token 格式与权限。", "Deployment failed. Verify network access and API Token format/permissions."),
            )
        }
    }

    private suspend fun ensureChargeRoomsKv(encAccount: String, token: String): String {
        val listResp = cfRequest("GET", "/accounts/$encAccount/storage/kv/namespaces?per_page=100", token)
        val arr = listResp.optJSONArray("result")
        if (arr != null) {
            for (i in 0 until arr.length()) {
                val item = arr.getJSONObject(i)
                if (item.optString("title") == KV_TITLE) {
                    val id = item.optString("id", "")
                    if (id.isNotEmpty()) return id
                }
            }
        }
        val createResp = cfRequest(
            method = "POST",
            path = "/accounts/$encAccount/storage/kv/namespaces",
            token = token,
            jsonBody = JSONObject().put("title", KV_TITLE).toString(),
        )
        val newId = createResp.optJSONObject("result")?.optString("id", "").orEmpty()
        if (newId.isEmpty()) {
            throw IllegalStateException(
                msg(
                    "创建 CHARGE_ROOMS KV 命名空间失败，请确认 API Token 包含 Workers KV Storage 编辑权限。",
                    "Failed to create CHARGE_ROOMS KV namespace. Ensure the API Token has Workers KV Storage Edit permission.",
                ),
            )
        }
        return newId
    }

    private suspend fun cfRequest(
        method: String,
        path: String,
        token: String,
        jsonBody: String? = null,
    ): JSONObject {
        val conn = (URL("$CF_API$path").openConnection() as HttpURLConnection).apply {
            requestMethod = method
            instanceFollowRedirects = false
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            setRequestProperty("Authorization", "Bearer $token")
            setRequestProperty("Accept", "application/json")
            if (jsonBody != null) {
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
            }
        }
        val cancelHandle = currentCoroutineContext()[Job]?.invokeOnCompletion { cause ->
            if (cause != null) {
                disconnectExecutor.execute { runCatching { conn.disconnect() } }
            }
        }
        try {
            if (jsonBody != null) {
                val payload = jsonBody.toByteArray(StandardCharsets.UTF_8)
                conn.outputStream.use { it.write(payload) }
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader(StandardCharsets.UTF_8)?.use { it.readText() }.orEmpty()
            val parsed = runCatching { JSONObject(text) }.getOrNull()
            if (code !in 200..299 || parsed?.optBoolean("success", false) != true) {
                val cfErr = extractCfError(parsed)
                val cfCode = parsed?.optJSONArray("errors")?.optJSONObject(0)?.optInt("code", -1)?.takeIf { it > 0 }
                throw CfApiException(
                    httpStatus = code,
                    cfCode = cfCode,
                    message = if (cfErr.isNotBlank()) {
                        msg("Cloudflare API 错误 (HTTP $code): $cfErr", "Cloudflare API error (HTTP $code): $cfErr")
                    } else {
                        msg("Cloudflare API 请求失败 (HTTP $code)", "Cloudflare API request failed (HTTP $code)")
                    },
                )
            }
            return parsed
        } catch (err: Exception) {
            currentCoroutineContext().ensureActive()
            throw err
        } finally {
            cancelHandle?.dispose()
            conn.disconnect()
        }
    }

    private suspend fun cfUploadWorker(
        path: String,
        token: String,
        metadataJson: String,
        workerSource: String,
    ): JSONObject {
        val boundary = "----ChargeLinkBoundary${UUID.randomUUID().toString().replace("-", "")}"
        val payload = ByteArrayOutputStream().apply {
            writeMultipartPart(
                boundary = boundary,
                name = "metadata",
                filename = "metadata.json",
                contentType = "application/json",
                content = metadataJson,
            )
            writeMultipartPart(
                boundary = boundary,
                name = "worker.js",
                filename = "worker.js",
                contentType = "application/javascript+module",
                content = workerSource,
            )
            write("--$boundary--\r\n".toByteArray(StandardCharsets.UTF_8))
        }.toByteArray()

        val conn = (URL("$CF_API$path").openConnection() as HttpURLConnection).apply {
            requestMethod = "PUT"
            instanceFollowRedirects = false
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            doOutput = true
            setRequestProperty("Authorization", "Bearer $token")
            setRequestProperty("Accept", "application/json")
            setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
        }
        val cancelHandle = currentCoroutineContext()[Job]?.invokeOnCompletion { cause ->
            if (cause != null) {
                disconnectExecutor.execute { runCatching { conn.disconnect() } }
            }
        }
        try {
            conn.outputStream.use { it.write(payload) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader(StandardCharsets.UTF_8)?.use { it.readText() }.orEmpty()
            val parsed = runCatching { JSONObject(text) }.getOrNull()
            if (code !in 200..299 || parsed?.optBoolean("success", false) != true) {
                val cfErr = extractCfError(parsed)
                val cfCode = parsed?.optJSONArray("errors")?.optJSONObject(0)?.optInt("code", -1)?.takeIf { it > 0 }
                throw CfApiException(
                    httpStatus = code,
                    cfCode = cfCode,
                    message = if (cfErr.isNotBlank()) {
                        msg("Worker 上传失败 (HTTP $code): $cfErr", "Worker upload failed (HTTP $code): $cfErr")
                    } else {
                        msg("Worker 上传失败 (HTTP $code)", "Worker upload failed (HTTP $code)")
                    },
                )
            }
            return parsed
        } catch (err: Exception) {
            currentCoroutineContext().ensureActive()
            throw err
        } finally {
            cancelHandle?.dispose()
            conn.disconnect()
        }
    }

    private class CfApiException(
        val httpStatus: Int,
        val cfCode: Int?,
        override val message: String,
    ) : IllegalStateException(message)

    private fun OutputStream.writeMultipartPart(
        boundary: String,
        name: String,
        filename: String,
        contentType: String,
        content: String,
    ) {
        val header = buildString {
            append("--").append(boundary).append("\r\n")
            append("Content-Disposition: form-data; name=\"").append(name).append("\"; filename=\"").append(filename).append("\"\r\n")
            append("Content-Type: ").append(contentType).append("\r\n\r\n")
        }
        write(header.toByteArray(StandardCharsets.UTF_8))
        write(content.toByteArray(StandardCharsets.UTF_8))
        write("\r\n".toByteArray(StandardCharsets.UTF_8))
    }

    private fun extractCfError(json: JSONObject?): String {
        val errors = json?.optJSONArray("errors") ?: return ""
        val parts = mutableListOf<String>()
        for (i in 0 until errors.length()) {
            val e = errors.optJSONObject(i) ?: continue
            val msg = e.optString("message", "").trim()
            if (msg.isNotEmpty()) parts += msg
        }
        return parts.joinToString("; ")
    }

    private fun urlEncode(value: String): String =
        URLEncoder.encode(value, StandardCharsets.UTF_8.name())
}
