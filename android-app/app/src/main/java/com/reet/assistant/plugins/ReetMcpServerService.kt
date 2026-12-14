package com.reet.assistant.plugins

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.IBinder
import com.reet.assistant.MainActivity
import com.reet.assistant.R
import com.reet.assistant.data.AppPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.util.UUID

object McpServerBus {
    private val _isRunning = MutableStateFlow(false)
    val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

    private val _endpointUrl = MutableStateFlow("")
    val endpointUrl: StateFlow<String> = _endpointUrl.asStateFlow()

    private val _statusNote = MutableStateFlow("")
    val statusNote: StateFlow<String> = _statusNote.asStateFlow()

    internal fun updateState(running: Boolean, endpoint: String, note: String = "") {
        _isRunning.value = running
        _endpointUrl.value = endpoint
        _statusNote.value = note
    }
}

class ReetMcpServerService : Service() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var serverSocket: ServerSocket? = null
    private var acceptJob: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopServerAndSelf()
            return START_NOT_STICKY
        }
        startForeground(NOTIF_ID, buildNotification("Starting MCP server..."))
        startServerLoop()
        return START_STICKY
    }

    private fun startServerLoop() {
        if (acceptJob?.isActive == true) return
        val prefs = AppPreferences(applicationContext)
        val port = prefs.mcpServerPort
        val allowLan = prefs.mcpAllowLan
        val token = prefs.mcpBearerToken
        val sessionId = "reet-${UUID.randomUUID().toString().take(8)}"

        acceptJob = serviceScope.launch {
            try {
                val bindAddr = if (allowLan) InetAddress.getByName("0.0.0.0") else InetAddress.getByName("127.0.0.1")
                val socket = ServerSocket(port, 16, bindAddr)
                serverSocket = socket

                val hostDisplay = if (allowLan) resolveLocalLanIp() ?: "0.0.0.0" else "127.0.0.1"
                val url = "http://$hostDisplay:$port/mcp"
                McpServerBus.updateState(true, url, "Listening ($hostDisplay:$port)")
                updateNotification("Running on $hostDisplay:$port/mcp")

                while (isActive && !socket.isClosed) {
                    val client = try {
                        socket.accept()
                    } catch (_: Exception) {
                        break
                    }
                    launch {
                        handleClient(client, prefs, token, sessionId)
                    }
                }
            } catch (e: Exception) {
                McpServerBus.updateState(false, "", "MCP server error: ${e.message ?: "Port busy"}")
                stopSelf()
            }
        }
    }

    private suspend fun handleClient(
        client: Socket,
        prefs: AppPreferences,
        bearerToken: String,
        sessionId: String,
    ) {
        client.use { sock ->
            sock.soTimeout = 15_000
            val input = BufferedInputStream(sock.getInputStream())
            val output = sock.getOutputStream()

            val headerBytes = readUntilHeaderEnd(input) ?: return
            val headerText = headerBytes.toString(Charsets.ISO_8859_1)
            val lines = headerText.split("\r\n")
            val requestLine = lines.firstOrNull().orEmpty().split(" ")
            if (requestLine.size < 2) {
                writeHttp(output, 400, "application/json", """{"error":"Bad HTTP request"}""", sessionId)
                return
            }
            val method = requestLine[0].uppercase()
            val rawPath = requestLine[1].substringBefore("?")

            val headers = HashMap<String, String>()
            for (line in lines.drop(1)) {
                val colon = line.indexOf(':')
                if (colon > 0) {
                    headers[line.substring(0, colon).trim().lowercase()] = line.substring(colon + 1).trim()
                }
            }

            if (method == "OPTIONS") {
                writeHttp(output, 204, "text/plain", "", sessionId)
                return
            }

            val contentLength = headers["content-length"]?.toIntOrNull()?.coerceIn(0, 1_048_576) ?: 0
            val bodyBytes = ByteArray(contentLength)
            var totalRead = 0
            while (totalRead < contentLength) {
                val n = input.read(bodyBytes, totalRead, contentLength - totalRead)
                if (n < 0) break
                totalRead += n
            }
            val bodyStr = String(bodyBytes, 0, totalRead, Charsets.UTF_8)

            val activeTools = PluginRegistry.activeTools(
                enablePhone = prefs.enablePhonePlugin,
                enableInstagram = prefs.enableInstagramPlugin,
                enableProductivity = prefs.enableProductivityPlugin,
                enableScreenControl = prefs.enableScreenControlPlugin,
                enableUtilities = prefs.enableUtilitiesPlugin,
                enableWorkspace = prefs.enableWorkspacePlugin,
                includeAgentCollab = false,
            )

            if (rawPath == "/health" && method == "GET") {
                val healthJson = """{"status":"ok","server":"reet-ai-mcp","tools":${activeTools.size}}"""
                writeHttp(output, 200, "application/json", healthJson, sessionId)
                return
            }

            if (rawPath != "/mcp") {
                writeHttp(output, 404, "application/json", """{"error":"Use POST /mcp or GET /health"}""", sessionId)
                return
            }

            if (!McpAuthHelper.isAuthorized(headers["authorization"], bearerToken)) {
                writeHttp(output, 401, "application/json", """{"error":"Unauthorized: valid Bearer token required"}""", sessionId)
                return
            }

            if (method == "DELETE") {
                writeHttp(output, 200, "application/json", """{"closed":true}""", sessionId)
                return
            }
            if (method != "POST") {
                writeHttp(output, 405, "application/json", """{"error":"Use POST /mcp"}""", sessionId)
                return
            }

            val rpcResp = McpJsonRpcEngine.handleRequest(
                rawJson = bodyStr,
                tools = activeTools,
                executeTool = { toolName, args ->
                    PluginRegistry.executeTool(applicationContext, prefs, toolName, args)
                },
            )
            writeHttp(output, rpcResp.statusCode, "application/json", rpcResp.jsonBody, sessionId)
        }
    }

    private fun readUntilHeaderEnd(input: BufferedInputStream): ByteArray? {
        val out = ByteArrayOutputStream()
        var matched = 0
        while (out.size() < 32_768) {
            val b = input.read()
            if (b == -1) return if (out.size() == 0) null else out.toByteArray()
            out.write(b)
            matched = when {
                b == '\r'.code && (matched == 0 || matched == 2) -> matched + 1
                b == '\n'.code && (matched == 1 || matched == 3) -> matched + 1
                b == '\r'.code -> 1
                else -> 0
            }
            if (matched == 4) return out.toByteArray()
        }
        return null
    }

    private fun writeHttp(
        output: java.io.OutputStream,
        status: Int,
        contentType: String,
        body: String,
        sessionId: String,
    ) {
        val statusText = when (status) {
            200 -> "OK"
            202 -> "Accepted"
            204 -> "No Content"
            400 -> "Bad Request"
            401 -> "Unauthorized"
            404 -> "Not Found"
            405 -> "Method Not Allowed"
            else -> "Error"
        }
        val bodyBytes = body.toByteArray(Charsets.UTF_8)
        val headers = buildString {
            append("HTTP/1.1 $status $statusText\r\n")
            append("Access-Control-Allow-Origin: *\r\n")
            append("Access-Control-Allow-Headers: Authorization, Content-Type, Accept, Mcp-Session-Id\r\n")
            append("Access-Control-Allow-Methods: GET, POST, DELETE, OPTIONS\r\n")
            append("Mcp-Session-Id: $sessionId\r\n")
            if (bodyBytes.isNotEmpty()) {
                append("Content-Type: $contentType; charset=utf-8\r\n")
            }
            append("Content-Length: ${bodyBytes.size}\r\n")
            append("Connection: close\r\n\r\n")
        }
        output.write(headers.toByteArray(Charsets.ISO_8859_1))
        if (bodyBytes.isNotEmpty()) {
            output.write(bodyBytes)
        }
        output.flush()
    }

    private fun resolveLocalLanIp(): String? {
        return runCatching {
            NetworkInterface.getNetworkInterfaces().toList().forEach { iface ->
                if (!iface.isUp || iface.isLoopback) return@forEach
                iface.inetAddresses.toList().forEach { addr ->
                    if (!addr.isLoopbackAddress && addr is Inet4Address) {
                        return@runCatching addr.hostAddress
                    }
                }
            }
            null
        }.getOrNull()
    }

    private fun buildNotification(text: String): Notification {
        ensureChannel()
        val pending = PendingIntent.getActivity(
            this,
            6101,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("Reet MCP Server Active")
            .setContentText(text)
            .setOngoing(true)
            .setContentIntent(pending)
            .build()
    }

    private fun updateNotification(text: String) {
        val mgr = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        mgr.notify(NOTIF_ID, buildNotification(text))
    }

    private fun ensureChannel() {
        val mgr = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (mgr.getNotificationChannel(CHANNEL_ID) == null) {
            mgr.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    "Reet MCP Server",
                    NotificationManager.IMPORTANCE_LOW,
                )
            )
        }
    }

    private fun stopServerAndSelf() {
        acceptJob?.cancel()
        runCatching { serverSocket?.close() }
        serverSocket = null
        McpServerBus.updateState(false, "", "")
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        acceptJob?.cancel()
        runCatching { serverSocket?.close() }
        serverSocket = null
        McpServerBus.updateState(false, "", "")
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL_ID = "reet_mcp_server"
        private const val NOTIF_ID = 6102
        const val ACTION_START = "com.reet.assistant.action.START_MCP"
        const val ACTION_STOP = "com.reet.assistant.action.STOP_MCP"

        fun start(context: Context) {
            val intent = Intent(context, ReetMcpServerService::class.java).setAction(ACTION_START)
            context.startForegroundService(intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, ReetMcpServerService::class.java).setAction(ACTION_STOP)
            context.startService(intent)
        }
    }
}
