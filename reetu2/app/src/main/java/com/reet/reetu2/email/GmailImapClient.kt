package com.reet.reetu2.email

import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.nio.charset.Charset
import java.util.Base64
import java.util.Locale
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

/**
 * Alternative Gmail metadata connector that avoids Google Cloud Console / OAuth setup.
 *
 * Uses Gmail IMAP over TLS 993 with a user-generated 16-character Google App Password:
 * - read-only EXAMINE INBOX (no writes, no flags changed)
 * - BODY.PEEK[HEADER.FIELDS (FROM SUBJECT DATE MESSAGE-ID)] + FLAGS + UID + X-GM-THRID only
 * - message bodies and attachments are never requested or read
 * - password is never logged; repository stores it only in Android Keystore-encrypted storage
 */
object GmailImapClient {

    private const val HOST = "imap.gmail.com"
    private const val PORT = 993
    private const val TIMEOUT_MS = 15_000
    private const val MAX_RESULTS = 6
    private const val MAX_LITERAL_BYTES = 128 * 1024
    private val LITERAL_RE = Regex("\\{(\\d+)\\+?\\}\\s*$")

    sealed class ImapFetchResult {
        data class Success(
            val email: String,
            val unreadCount: Int?,
            val items: List<GmailEmailItem>,
        ) : ImapFetchResult()

        data class AuthFailure(val message: String) : ImapFetchResult()
        data class Failure(val message: String) : ImapFetchResult()
    }

    data class FetchEnvelope(
        val sequence: Int,
        val uid: String,
        val threadId: String,
        val seen: Boolean,
    )

    fun normalizeAppPassword(raw: String): String = raw.filterNot { it.isWhitespace() }

    fun validateCredentials(email: String, normalizedPassword: String): String? {
        val cleanEmail = email.trim()
        val emailOk = cleanEmail.isNotEmpty() &&
            !cleanEmail.contains(' ') &&
            !cleanEmail.contains('\n') &&
            !cleanEmail.contains('\r') &&
            Regex("^[A-Za-z0-9._%+\\-]+@[A-Za-z0-9.\\-]+\\.[A-Za-z]{2,}$").matches(cleanEmail)
        if (!emailOk) return "Enter a valid Gmail address (for example you@gmail.com)."
        if (!Regex("^[A-Za-z0-9]{16}$").matches(normalizedPassword)) {
            return "Enter the 16-character Google App Password (spaces optional), not your normal Gmail password. " +
                "Turn on 2-Step Verification, then create one at myaccount.google.com/apppasswords."
        }
        return null
    }

    fun fetchInboxMetadata(email: String, appPassword: String): ImapFetchResult {
        val cleanEmail = email.trim()
        val cleanPassword = normalizeAppPassword(appPassword)
        validateCredentials(cleanEmail, cleanPassword)?.let { return ImapFetchResult.Failure(it) }

        var socket: Socket? = null
        try {
            val ssl = openTlsSocket()
            socket = ssl
            return fetchInboxMetadataFromStreams(
                input = ssl.getInputStream(),
                output = ssl.getOutputStream(),
                email = cleanEmail,
                appPassword = cleanPassword,
            )
        } catch (_: SocketTimeoutException) {
            return ImapFetchResult.Failure("Gmail IMAP timed out. Check your internet connection and try again.")
        } catch (_: IOException) {
            return ImapFetchResult.Failure("Gmail IMAP connection failed. Check your internet connection and try again.")
        } catch (_: Exception) {
            return ImapFetchResult.Failure("Gmail IMAP connection failed. Please try again.")
        } finally {
            runCatching { socket?.close() }
        }
    }

    internal fun fetchInboxMetadataFromStreams(
        input: InputStream,
        output: OutputStream,
        email: String,
        appPassword: String,
        maxResults: Int = MAX_RESULTS,
    ): ImapFetchResult {
        val cleanEmail = email.trim()
        val cleanPassword = normalizeAppPassword(appPassword)
        validateCredentials(cleanEmail, cleanPassword)?.let { return ImapFetchResult.Failure(it) }

        return try {
            val session = ImapSession(input, output)
            val greeting = session.readLine()
            if (!greeting.startsWith("* OK", ignoreCase = true)) {
                return ImapFetchResult.Failure("Gmail IMAP server rejected the connection.")
            }

            var tagCounter = 0
            fun nextTag(): String = "R${++tagCounter}"

            val login = runCommand(
                session = session,
                tag = nextTag(),
                command = "LOGIN \"${escapeImapString(cleanEmail)}\" \"${escapeImapString(cleanPassword)}\"",
            ) { _, _ -> }
            if (!login.ok) {
                return ImapFetchResult.AuthFailure(authErrorMessage(login.detail))
            }

            var unreadCount: Int? = null
            val status = runCommand(
                session = session,
                tag = nextTag(),
                command = "STATUS INBOX (UNSEEN)",
            ) { line, _ ->
                parseStatusUnseen(line)?.let { unreadCount = it }
            }
            if (!status.ok) {
                // Non-fatal: still attempt to read the inbox headers.
                unreadCount = null
            }

            var exists = 0
            val examine = runCommand(
                session = session,
                tag = nextTag(),
                command = "EXAMINE INBOX",
            ) { line, _ ->
                parseExists(line)?.let { exists = it }
            }
            if (!examine.ok) {
                val msg = if (examine.status == "NO") authErrorMessage(examine.detail)
                else "Unable to open Gmail INBOX over IMAP."
                return ImapFetchResult.Failure(msg)
            }

            val items = mutableListOf<GmailEmailItem>()
            if (exists > 0) {
                val start = maxOf(1, exists - maxResults + 1)
                val fetch = runCommand(
                    session = session,
                    tag = nextTag(),
                    command = "FETCH $start:$exists (UID X-GM-THRID FLAGS " +
                        "BODY.PEEK[HEADER.FIELDS (FROM SUBJECT DATE MESSAGE-ID)])",
                ) { line, literal ->
                    if (literal != null) {
                        val envelope = parseFetchEnvelope(line)
                        if (envelope != null) {
                            val item = buildEmailItem(envelope, literal.toString(Charsets.UTF_8))
                            if (item != null) items.add(item)
                        }
                    }
                }
                if (!fetch.ok) {
                    return ImapFetchResult.Failure("Unable to read Gmail message metadata over IMAP.")
                }
            }

            runCatching {
                runCommand(session, nextTag(), "LOGOUT") { _, _ -> }
            }

            val sorted = items.sortedByDescending { it.receivedAtMs }.take(maxResults)
            ImapFetchResult.Success(
                email = cleanEmail,
                unreadCount = unreadCount,
                items = sorted,
            )
        } catch (_: SocketTimeoutException) {
            ImapFetchResult.Failure("Gmail IMAP timed out. Check your internet connection and try again.")
        } catch (_: IOException) {
            ImapFetchResult.Failure("Gmail IMAP connection failed. Check your internet connection and try again.")
        } catch (_: Exception) {
            ImapFetchResult.Failure("Gmail IMAP connection failed. Please try again.")
        }
    }

    private fun openTlsSocket(): SSLSocket {
        val plain = Socket()
        plain.connect(InetSocketAddress(HOST, PORT), TIMEOUT_MS)
        plain.soTimeout = TIMEOUT_MS
        val factory = SSLSocketFactory.getDefault() as SSLSocketFactory
        val ssl = factory.createSocket(plain, HOST, PORT, true) as SSLSocket
        ssl.soTimeout = TIMEOUT_MS
        val params = ssl.sslParameters
        params.endpointIdentificationAlgorithm = "HTTPS"
        ssl.sslParameters = params
        ssl.startHandshake()
        return ssl
    }

    private fun authErrorMessage(detail: String): String {
        val lower = detail.lowercase(Locale.ROOT)
        return if (lower.contains("imap") && lower.contains("disabled")) {
            "Gmail IMAP is disabled. Enable IMAP in Gmail settings (Settings → Forwarding and POP/IMAP), then try again."
        } else {
            "Gmail login failed. Use a 16-character Google App Password (not your normal password). " +
                "Turn on 2-Step Verification, create one at myaccount.google.com/apppasswords, " +
                "and make sure IMAP is enabled in Gmail settings."
        }
    }

    private fun escapeImapString(value: String): String =
        value.replace("\\", "\\\\").replace("\"", "\\\"")

    private class ImapSession(rawInput: InputStream, private val output: OutputStream) {
        private val input = BufferedInputStream(rawInput)

        fun send(line: String) {
            output.write((line + "\r\n").toByteArray(Charsets.UTF_8))
            output.flush()
        }

        fun readLine(): String {
            val buffer = ByteArrayOutputStream()
            var sawAny = false
            while (true) {
                val b = input.read()
                if (b < 0) {
                    if (!sawAny) throw EOFException("IMAP connection closed")
                    break
                }
                sawAny = true
                if (b == '\n'.code) break
                if (b != '\r'.code) buffer.write(b)
                if (buffer.size() > 65_536) throw IOException("IMAP line too long")
            }
            return String(buffer.toByteArray(), Charsets.ISO_8859_1)
        }

        fun readExact(count: Int): ByteArray {
            if (count < 0 || count > MAX_LITERAL_BYTES) throw IOException("IMAP literal too large")
            val bytes = ByteArray(count)
            var offset = 0
            while (offset < count) {
                val read = input.read(bytes, offset, count - offset)
                if (read <= 0) throw EOFException("IMAP literal truncated")
                offset += read
            }
            return bytes
        }
    }

    private data class CommandResult(val ok: Boolean, val status: String, val detail: String)

    private fun runCommand(
        session: ImapSession,
        tag: String,
        command: String,
        onLine: (String, ByteArray?) -> Unit,
    ): CommandResult {
        session.send("$tag $command")
        while (true) {
            val line = session.readLine()
            val literalMatch = LITERAL_RE.find(line)
            if (literalMatch != null) {
                val size = literalMatch.groupValues[1].toIntOrNull() ?: throw IOException("Invalid IMAP literal size")
                val literal = session.readExact(size)
                val tail = buildString {
                    var last = session.readLine()
                    append(last)
                    var combined = "$line $last"
                    var safety = 0
                    while (!last.trimEnd().endsWith(")") &&
                        combined.count { it == '(' } > combined.count { it == ')' } &&
                        LITERAL_RE.find(last) == null &&
                        safety < 4
                    ) {
                        last = session.readLine()
                        append(' ').append(last)
                        combined = "$line $this"
                        safety++
                    }
                }
                val fullLine = if (tail.isBlank()) line else "$line $tail"
                onLine(fullLine, literal)
                continue
            }
            if (line.startsWith("$tag ", ignoreCase = true)) {
                val rest = line.substring(tag.length + 1).trim()
                val status = rest.substringBefore(' ').uppercase(Locale.ROOT)
                return CommandResult(
                    ok = status == "OK",
                    status = status,
                    detail = rest,
                )
            }
            onLine(line, null)
        }
    }

    // ---- Pure parsing helpers (JVM unit-tested) ----

    fun parseExists(line: String): Int? = Regex("^\\*\\s+(\\d+)\\s+EXISTS\\b", RegexOption.IGNORE_CASE)
        .find(line)?.groupValues?.get(1)?.toIntOrNull()

    fun parseStatusUnseen(line: String): Int? =
        Regex("(?i)\\bSTATUS\\s+\"?INBOX\"?\\s+\\([^)]*\\bUNSEEN\\s+(\\d+)")
            .find(line)?.groupValues?.get(1)?.toIntOrNull()

    fun parseFetchEnvelope(line: String): FetchEnvelope? {
        val prefix = Regex("^\\*\\s+(\\d+)\\s+FETCH\\s+\\(", RegexOption.IGNORE_CASE)
            .find(line) ?: return null
        val sequence = prefix.groupValues[1].toIntOrNull() ?: return null
        val uid = Regex("(?i)\\bUID\\s+(\\d+)").find(line)?.groupValues?.get(1).orEmpty()
        val threadId = Regex("(?i)\\bX-GM-THRID\\s+(\\d+)").find(line)?.groupValues?.get(1).orEmpty()
        val seen = Regex("\\\\Seen\\b", RegexOption.IGNORE_CASE).containsMatchIn(line)
        return FetchEnvelope(sequence = sequence, uid = uid, threadId = threadId, seen = seen)
    }

    fun parseHeaderMap(rawHeaders: String): Map<String, String> {
        val normalized = rawHeaders.replace("\r\n", "\n").replace('\r', '\n')
        val unfolded = StringBuilder()
        for (line in normalized.split('\n')) {
            if (line.startsWith(" ") || line.startsWith("\t")) {
                if (unfolded.isNotEmpty()) unfolded.append(' ')
                unfolded.append(line.trim())
            } else {
                if (unfolded.isNotEmpty()) unfolded.append('\n')
                unfolded.append(line)
            }
        }
        val headers = LinkedHashMap<String, String>()
        for (line in unfolded.toString().split('\n')) {
            val colon = line.indexOf(':')
            if (colon <= 0) continue
            val key = line.substring(0, colon).trim().lowercase(Locale.ROOT)
            val value = line.substring(colon + 1).trim()
            if (key.isNotEmpty() && !headers.containsKey(key)) headers[key] = value
        }
        return headers
    }

    private val encodedWordRegex = Regex("=\\?([^?]+)\\?([bBqQ])\\?([^?]*)\\?=")

    fun decodeEncodedWords(input: String): String {
        if (!input.contains("=?")) return input.trim()
        val out = StringBuilder()
        var cursor = 0
        var previousEncodedEnd = -1
        for (match in encodedWordRegex.findAll(input)) {
            if (match.range.first > cursor) {
                val between = input.substring(cursor, match.range.first)
                val onlyWhitespace = between.all { it == ' ' || it == '\t' || it == '\r' || it == '\n' }
                if (!(previousEncodedEnd == cursor && onlyWhitespace)) out.append(between)
            }
            val decoded = decodeSingleEncodedWord(
                charsetPart = match.groupValues[1],
                encoding = match.groupValues[2],
                encodedText = match.groupValues[3],
            )
            if (decoded != null) {
                out.append(decoded)
                previousEncodedEnd = match.range.last + 1
            } else {
                out.append(match.value)
                previousEncodedEnd = -1
            }
            cursor = match.range.last + 1
        }
        if (cursor < input.length) out.append(input.substring(cursor))
        return out.toString().trim()
    }

    private fun decodeSingleEncodedWord(charsetPart: String, encoding: String, encodedText: String): String? {
        val cleanCharset = charsetPart.substringBefore('*').trim()
        val charset: Charset = runCatching { Charset.forName(cleanCharset) }.getOrDefault(Charsets.UTF_8)
        val bytes = try {
            when (encoding.uppercase(Locale.ROOT)) {
                "B" -> Base64.getDecoder().decode(encodedText.filterNot { it.isWhitespace() })
                "Q" -> decodeQEncoding(encodedText)
                else -> return null
            }
        } catch (_: Exception) {
            return null
        }
        return runCatching { String(bytes, charset) }.getOrNull()
    }

    private fun decodeQEncoding(text: String): ByteArray {
        val out = ByteArrayOutputStream()
        var i = 0
        while (i < text.length) {
            val c = text[i]
            when {
                c == '_' -> {
                    out.write(' '.code)
                    i++
                }
                c == '=' && i + 2 < text.length -> {
                    val hex = text.substring(i + 1, i + 3)
                    val value = hex.toIntOrNull(16)
                    if (value != null) {
                        out.write(value)
                        i += 3
                    } else {
                        out.write(c.code)
                        i++
                    }
                }
                else -> {
                    val bytes = c.toString().toByteArray(Charsets.ISO_8859_1)
                    out.write(bytes, 0, bytes.size)
                    i++
                }
            }
        }
        return out.toByteArray()
    }

    fun buildEmailItem(envelope: FetchEnvelope, rawHeaders: String): GmailEmailItem? {
        val headers = parseHeaderMap(rawHeaders)
        val rawFrom = headers["from"].orEmpty()
        val subject = decodeEncodedWords(headers["subject"].orEmpty())
            .ifBlank { "(No subject)" }
        val sender = GmailApiParser.cleanSenderName(decodeEncodedWords(rawFrom))
            .ifBlank { "Unknown sender" }
        val receivedAtMs = GmailApiParser.parseRfc2822Millis(headers["date"].orEmpty())
        val messageId = headers["message-id"].orEmpty().trim().removeSurrounding("<", ">")
        val id = envelope.uid.ifBlank { envelope.sequence.toString() }
        return GmailEmailItem(
            id = "imap:$id",
            threadId = envelope.threadId,
            sender = sender,
            subject = subject,
            receivedAtMs = receivedAtMs,
            isUnread = !envelope.seen,
            source = EmailItemSource.IMAP_API,
            messageId = messageId,
        )
    }
}
