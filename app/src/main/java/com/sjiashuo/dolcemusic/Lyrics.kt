package com.sjiashuo.dolcemusic

import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File
import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

/** 一行歌词:[timeMs] 是这行开始唱的时间(毫秒) */
data class LyricLine(val timeMs: Long, val text: String)

/**
 * 本地 .lrc 歌词:自动读取与歌曲同名的 .lrc 文件
 * (例如歌曲是「我的未来式.mp3」,就找同文件夹里的「我的未来式.lrc」;
 * 找不到同名文件时,再按歌名找「歌名.lrc」)。
 *
 * 读取顺序:歌曲同文件夹 → 系统媒体库按文件名查 → Music/Download 文件夹里找。
 * Android 的存储限制下,读同文件夹的 .lrc 通常需要「所有文件访问」权限,
 * 设置里打开歌词开关时会引导授权;没授权时媒体库那条路能读到就读,读不到就显示暂无歌词。
 */
object Lyrics {

    /**
     * 在后台线程调用。先找同名 .lrc 文件,找不到再读音乐文件里内嵌的歌词
     * (MP3 的 ID3 USLT/SYLT、FLAC/OGG 的 LYRICS 标签、M4A 的 ©lyr)。
     * 找不到或解析不出歌词时返回空列表。
     */
    fun load(
        ctx: Context, fileName: String?, title: String?, path: String?,
        uri: String? = null, durationMs: Long = 0L
    ): List<LyricLine> {
        val names = candidateNames(fileName, title)
        if (names.isNotEmpty()) {
            val bytes = readSibling(path, names)
                ?: readFromMediaStore(ctx, names)
                ?: readFromCommonFolders(names)
            if (bytes != null) {
                val lines = parse(decode(bytes))
                if (lines.isNotEmpty()) return lines
            }
        }
        val embedded = EmbeddedLyrics.load(ctx, path, uri) ?: return emptyList()
        if (embedded.first.isNotEmpty()) return embedded.first
        val text = embedded.second?.takeIf { it.isNotBlank() } ?: return emptyList()
        val timed = parse(text)
        if (timed.isNotEmpty()) return timed
        // 纯文本内嵌歌词没有时间轴:按歌曲时长平均分配,高亮大致跟随
        val plain = text.lineSequence().map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("[") }
            .toList()
        if (plain.isEmpty()) return emptyList()
        val step = if (durationMs > 0) durationMs / plain.size else 5000L
        return plain.mapIndexed { i, line -> LyricLine(i * step, line) }
    }

    private fun candidateNames(fileName: String?, title: String?): List<String> {
        val bases = LinkedHashSet<String>()
        fileName?.substringBeforeLast('.', fileName)?.takeIf { it.isNotBlank() }?.let { bases.add(it) }
        title?.takeIf { it.isNotBlank() }?.let { bases.add(it) }
        return bases.flatMap { listOf("$it.lrc", "$it.LRC") }
    }

    /** 歌曲文件同文件夹里的同名 .lrc */
    private fun readSibling(path: String?, names: List<String>): ByteArray? {
        val dir = path?.let { File(it).parentFile } ?: return null
        for (name in names) {
            val f = File(dir, name)
            if (f.isFile) try { return f.readBytes() } catch (e: Exception) { /* 没权限就继续 */ }
        }
        // 文件名大小写对不上时,在同文件夹里按名字不分大小写再找一遍
        try {
            val wanted = names.map { it.lowercase() }.toSet()
            dir.listFiles()?.firstOrNull { it.isFile && it.name.lowercase() in wanted }
                ?.let { return it.readBytes() }
        } catch (e: Exception) { /* 同上 */ }
        return null
    }

    /** 在系统媒体库里按文件名找 .lrc(不需要文件路径) */
    private fun readFromMediaStore(ctx: Context, names: List<String>): ByteArray? {
        val collection = if (Build.VERSION.SDK_INT >= 29) {
            MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL)
        } else {
            MediaStore.Files.getContentUri("external")
        }
        for (name in names) {
            try {
                ctx.contentResolver.query(
                    collection,
                    arrayOf(MediaStore.Files.FileColumns._ID),
                    "${MediaStore.Files.FileColumns.DISPLAY_NAME} = ?",
                    arrayOf(name), null
                )?.use { c ->
                    if (c.moveToFirst()) {
                        val uri = android.content.ContentUris.withAppendedId(collection, c.getLong(0))
                        ctx.contentResolver.openInputStream(uri)?.use { return it.readBytes() }
                    }
                }
            } catch (e: Exception) { /* 查不到/没权限就继续 */ }
        }
        return null
    }

    /** 在 Music / Download 文件夹(含子文件夹,最多 4 层)里按文件名找 */
    private fun readFromCommonFolders(names: List<String>): ByteArray? {
        val wanted = names.map { it.lowercase() }.toSet()
        val root = Environment.getExternalStorageDirectory() ?: return null
        for (folder in listOf("Music", "Download", "Downloads")) {
            val found = findByName(File(root, folder), wanted, 0) ?: continue
            try { return found.readBytes() } catch (e: Exception) { /* 继续 */ }
        }
        return null
    }

    private fun findByName(dir: File, wanted: Set<String>, depth: Int): File? {
        if (depth > 4 || !dir.isDirectory) return null
        val children = try { dir.listFiles() } catch (e: Exception) { null } ?: return null
        children.firstOrNull { it.isFile && it.name.lowercase() in wanted }?.let { return it }
        for (child in children) {
            if (child.isDirectory) findByName(child, wanted, depth + 1)?.let { return it }
        }
        return null
    }

    /** .lrc 常见 UTF-8 和 GBK 两种编码:先严格按 UTF-8 解,失败再用 GBK */
    internal fun decode(bytes: ByteArray): String {
        val body = if (bytes.size >= 3 && bytes[0] == 0xEF.toByte() &&
            bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()
        ) bytes.copyOfRange(3, bytes.size) else bytes
        return try {
            Charsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(body)).toString()
        } catch (e: Exception) {
            try { String(body, Charset.forName("GBK")) } catch (e2: Exception) { String(body, Charsets.UTF_8) }
        }
    }

    private val timeTag = Regex("""\[(\d+):(\d+)(?:[.:](\d+))?]""")
    private val offsetTag = Regex("""\[offset:\s*([+-]?\d+)\s*]""", RegexOption.IGNORE_CASE)
    private val wordTag = Regex("""<\d+:\d+(?:[.:]\d+)?>""")

    /** 解析 .lrc:支持一行多个时间标签、[offset:] 偏移、逐字歌词的时间标记 */
    fun parse(text: String): List<LyricLine> {
        val offset = offsetTag.find(text)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
        val lines = ArrayList<LyricLine>()
        for (raw in text.lineSequence()) {
            val tags = timeTag.findAll(raw).toList()
            if (tags.isEmpty()) continue
            val content = wordTag.replace(timeTag.replace(raw, ""), "").trim()
            if (content.isEmpty()) continue
            for (tag in tags) {
                val min = tag.groupValues[1].toLong()
                val sec = tag.groupValues[2].toLong()
                val fracText = tag.groupValues[3]
                val fracMs = when (fracText.length) {
                    0 -> 0L
                    1 -> fracText.toLong() * 100
                    2 -> fracText.toLong() * 10
                    else -> fracText.take(3).toLong()
                }
                val time = (min * 60 + sec) * 1000 + fracMs + offset
                lines.add(LyricLine(time.coerceAtLeast(0L), content))
            }
        }
        return lines.sortedBy { it.timeMs }
    }
}

/**
 * 音乐文件内嵌歌词:
 * - MP3:ID3v2 的 USLT(非同步)/ SYLT(同步)/ TXXX(LYRICS)
 * - FLAC / OGG Vorbis / Opus:Vorbis Comment 的 LYRICS 标签
 * - M4A / MP4:©lyr 原子
 * 返回 (同步歌词行, 纯文本歌词),都没有时返回 null。
 */
object EmbeddedLyrics {

    fun load(ctx: Context, path: String?, uri: String?): Pair<List<LyricLine>, String?>? {
        return try {
            openChannel(ctx, path, uri)?.use { ch ->
                val size = ch.size()
                if (size <= 0) return null
                val head = readAt(ch, 0, minOf(size, 12L * 1024 * 1024).toInt())
                parseId3(head)
                    ?: parseFlac(head)
                    ?: parseOgg(head)
                    ?: parseMp4(ch, size)
            }
        } catch (e: Exception) {
            null
        }
    }

    private fun openChannel(ctx: Context, path: String?, uri: String?): java.nio.channels.FileChannel? {
        if (!path.isNullOrBlank()) {
            val f = File(path)
            if (f.isFile) try { return java.io.FileInputStream(f).channel } catch (e: Exception) { /* 继续用 uri */ }
        }
        if (!uri.isNullOrBlank()) {
            val pfd = ctx.contentResolver.openFileDescriptor(android.net.Uri.parse(uri), "r") ?: return null
            return java.io.FileInputStream(pfd.fileDescriptor).channel
        }
        return null
    }

    private fun readAt(ch: java.nio.channels.FileChannel, pos: Long, len: Int): ByteArray {
        val buf = ByteBuffer.allocate(len)
        var read = 0
        while (read < len) {
            val n = ch.read(buf, pos + read)
            if (n <= 0) break
            read += n
        }
        return buf.array().copyOf(read)
    }

    // ---------- ID3v2 (MP3) ----------

    private fun parseId3(b: ByteArray): Pair<List<LyricLine>, String?>? {
        if (b.size < 10 || b[0] != 'I'.code.toByte() || b[1] != 'D'.code.toByte() || b[2] != '3'.code.toByte()) return null
        val major = b[3].toInt()
        val tagSize = synchsafe(b, 6)
        var pos = 10
        if (b[5].toInt() and 0x40 != 0 && pos + 4 <= b.size) { // 扩展头
            val extSize = if (major >= 4) synchsafe(b, pos) else int32(b, pos)
            pos += extSize.coerceAtLeast(4)
        }
        val end = minOf(b.size, 10 + tagSize)
        var text: String? = null
        while (pos < end) {
            val idLen = if (major == 2) 3 else 4
            if (pos + idLen + 3 > end) break
            val id = String(b, pos, idLen, Charsets.ISO_8859_1)
            if (id[0].code == 0) break
            val frameSize: Int
            val headerLen: Int
            if (major == 2) {
                frameSize = (b[pos + 3].toInt() and 0xFF shl 16) or (b[pos + 4].toInt() and 0xFF shl 8) or (b[pos + 5].toInt() and 0xFF)
                headerLen = 6
            } else {
                frameSize = if (major >= 4) synchsafe(b, pos + 4) else int32(b, pos + 4)
                headerLen = 10
            }
            if (frameSize <= 0 || pos + headerLen + frameSize > b.size) break
            val frame = b.copyOfRange(pos + headerLen, pos + headerLen + frameSize)
            when (id) {
                "USLT", "ULT" -> decodeUslt(frame)?.let { text = it }
                "SYLT", "SLT" -> decodeSylt(frame)?.takeIf { it.isNotEmpty() }?.let { return it to null }
                "TXXX" -> decodeTxxx(frame)?.let { text = it }
            }
            pos += headerLen + frameSize
        }
        return text?.takeIf { it.isNotBlank() }?.let { emptyList<LyricLine>() to it }
    }

    private fun synchsafe(b: ByteArray, off: Int): Int =
        ((b[off].toInt() and 0x7F) shl 21) or ((b[off + 1].toInt() and 0x7F) shl 14) or
            ((b[off + 2].toInt() and 0x7F) shl 7) or (b[off + 3].toInt() and 0x7F)

    private fun int32(b: ByteArray, off: Int): Int =
        ((b[off].toInt() and 0xFF) shl 24) or ((b[off + 1].toInt() and 0xFF) shl 16) or
            ((b[off + 2].toInt() and 0xFF) shl 8) or (b[off + 3].toInt() and 0xFF)

    /** ID3 文本编码:0=ISO-8859-1(中文常实际是 GBK) 1=UTF-16 2=UTF-16BE 3=UTF-8 */
    private fun decodeId3Text(enc: Int, bytes: ByteArray): String = when (enc) {
        1 -> String(bytes, Charsets.UTF_16)
        2 -> String(bytes, Charsets.UTF_16BE)
        3 -> String(bytes, Charsets.UTF_8)
        else -> Lyrics.decode(bytes)
    }.trim { it == '\u0000' || it.isWhitespace() }

    /** 跳过以空字符结尾的描述字段,返回正文起始下标 */
    private fun skipDescriptor(enc: Int, b: ByteArray, start: Int): Int {
        var i = start
        if (enc == 1 || enc == 2) {
            while (i + 1 < b.size && !(b[i].toInt() == 0 && b[i + 1].toInt() == 0)) i += 2
            return minOf(i + 2, b.size)
        }
        while (i < b.size && b[i].toInt() != 0) i++
        return minOf(i + 1, b.size)
    }

    private fun decodeUslt(frame: ByteArray): String? {
        if (frame.size < 5) return null
        val enc = frame[0].toInt()
        val start = skipDescriptor(enc, frame, 4) // 编码1 + 语言3 + 描述
        if (start >= frame.size) return null
        return decodeId3Text(enc, frame.copyOfRange(start, frame.size)).takeIf { it.isNotBlank() }
    }

    private fun decodeTxxx(frame: ByteArray): String? {
        if (frame.size < 2) return null
        val enc = frame[0].toInt()
        val start = skipDescriptor(enc, frame, 1)
        if (start >= frame.size) return null
        val desc = decodeId3Text(enc, frame.copyOfRange(1, start))
        if (!desc.contains("lyric", ignoreCase = true)) return null
        return decodeId3Text(enc, frame.copyOfRange(start, frame.size)).takeIf { it.isNotBlank() }
    }

    private fun decodeSylt(frame: ByteArray): List<LyricLine>? {
        if (frame.size < 7) return null
        val enc = frame[0].toInt()
        val timeFormat = frame[4].toInt() // 2 = 毫秒
        if (timeFormat != 2) return null
        var pos = skipDescriptor(enc, frame, 6) // 编码1+语言3+格式1+类型1+描述
        val lines = ArrayList<LyricLine>()
        while (pos < frame.size) {
            val textEnd = skipDescriptor(enc, frame, pos)
            if (textEnd + 4 > frame.size) break
            val text = decodeId3Text(enc, frame.copyOfRange(pos, textEnd))
            val time = int32(frame, textEnd).toLong() and 0xFFFFFFFFL
            if (text.isNotBlank()) lines.add(LyricLine(time, text))
            pos = textEnd + 4
        }
        return lines.sortedBy { it.timeMs }.takeIf { it.isNotEmpty() }
    }

    // ---------- FLAC / OGG (Vorbis Comment) ----------

    private fun parseFlac(b: ByteArray): Pair<List<LyricLine>, String?>? {
        if (b.size < 8 || String(b, 0, 4, Charsets.ISO_8859_1) != "fLaC") return null
        var pos = 4
        while (pos + 4 <= b.size) {
            val last = b[pos].toInt() and 0x80 != 0
            val type = b[pos].toInt() and 0x7F
            val len = ((b[pos + 1].toInt() and 0xFF) shl 16) or ((b[pos + 2].toInt() and 0xFF) shl 8) or (b[pos + 3].toInt() and 0xFF)
            if (type == 4 && pos + 4 + len <= b.size) {
                return vorbisLyrics(b, pos + 4)?.let { emptyList<LyricLine>() to it }
            }
            pos += 4 + len
            if (last) break
        }
        return null
    }

    private fun parseOgg(b: ByteArray): Pair<List<LyricLine>, String?>? {
        for ((magic, magicLen) in listOf("\u0003vorbis" to 7, "OpusTags" to 8)) {
            val idx = indexOf(b, magic.toByteArray(Charsets.ISO_8859_1))
            if (idx >= 0) {
                return vorbisLyrics(b, idx + magicLen)?.let { emptyList<LyricLine>() to it }
            }
        }
        return null
    }

    private fun vorbisLyrics(b: ByteArray, start: Int): String? {
        var pos = start
        fun le32(): Int {
            if (pos + 4 > b.size) return -1
            val v = (b[pos].toInt() and 0xFF) or ((b[pos + 1].toInt() and 0xFF) shl 8) or
                ((b[pos + 2].toInt() and 0xFF) shl 16) or ((b[pos + 3].toInt() and 0xFF) shl 24)
            pos += 4
            return v
        }
        val vendorLen = le32(); if (vendorLen < 0) return null
        pos += vendorLen
        val count = le32(); if (count < 0 || count > 10000) return null
        repeat(count) {
            val len = le32(); if (len < 0 || pos + len > b.size) return null
            val entry = String(b, pos, len, Charsets.UTF_8)
            pos += len
            val eq = entry.indexOf('=')
            if (eq > 0) {
                val key = entry.substring(0, eq).uppercase()
                if (key == "LYRICS" || key == "UNSYNCEDLYRICS" || key == "SYNCEDLYRICS") {
                    return entry.substring(eq + 1).takeIf { it.isNotBlank() }
                }
            }
        }
        return null
    }

    private fun indexOf(haystack: ByteArray, needle: ByteArray): Int {
        outer@ for (i in 0..haystack.size - needle.size) {
            for (j in needle.indices) if (haystack[i + j] != needle[j]) continue@outer
            return i
        }
        return -1
    }

    // ---------- MP4 / M4A (©lyr) ----------

    private fun parseMp4(ch: java.nio.channels.FileChannel, size: Long): Pair<List<LyricLine>, String?>? {
        val head = readAt(ch, 0, minOf(size, 16L).toInt())
        if (head.size < 8 || String(head, 4, 4, Charsets.ISO_8859_1) != "ftyp") return null
        val text = scanBoxes(ch, 0, size, 0) ?: return null
        return emptyList<LyricLine>() to text
    }

    private fun scanBoxes(ch: java.nio.channels.FileChannel, start: Long, end: Long, depth: Int): String? {
        if (depth > 6) return null
        var pos = start
        while (pos + 8 <= end) {
            val header = readAt(ch, pos, 16)
            if (header.size < 8) return null
            var boxSize = int32(header, 0).toLong() and 0xFFFFFFFFL
            val type = String(header, 4, 4, Charsets.ISO_8859_1)
            var headerLen = 8L
            if (boxSize == 1L) {
                if (header.size < 16) return null
                boxSize = (int32(header, 8).toLong() shl 32) or (int32(header, 12).toLong() and 0xFFFFFFFFL)
                headerLen = 16L
            } else if (boxSize == 0L) {
                boxSize = end - pos
            }
            if (boxSize < headerLen || pos + boxSize > end + headerLen) return null
            val contentStart = pos + headerLen
            val contentEnd = minOf(pos + boxSize, end)
            when {
                type == "\u00A9lyr" -> {
                    val content = readAt(ch, contentStart, minOf(contentEnd - contentStart, 2L * 1024 * 1024).toInt())
                    decodeMp4Data(content)?.let { return it }
                }
                type in setOf("moov", "udta", "ilst") ->
                    scanBoxes(ch, contentStart, contentEnd, depth + 1)?.let { return it }
                type == "meta" ->
                    scanBoxes(ch, contentStart + 4, contentEnd, depth + 1)?.let { return it }
                depth >= 3 -> // ilst 里的条目盒子,继续往里找 ©lyr/data
                    scanBoxes(ch, contentStart, contentEnd, depth + 1)?.let { return it }
            }
            pos += boxSize
        }
        return null
    }

    private fun decodeMp4Data(content: ByteArray): String? {
        var pos = 0
        while (pos + 8 <= content.size) {
            val boxSize = int32(content, pos)
            val type = String(content, pos + 4, 4, Charsets.ISO_8859_1)
            if (boxSize < 8 || pos + boxSize > content.size) break
            if (type == "data" && boxSize > 16) {
                val dataType = int32(content, pos + 8)
                val payload = content.copyOfRange(pos + 16, pos + boxSize)
                val text = if (dataType == 2) String(payload, Charsets.UTF_16BE) else Lyrics.decode(payload)
                return text.trim { it == '\u0000' || it.isWhitespace() }.takeIf { it.isNotBlank() }
            }
            pos += boxSize
        }
        return null
    }
}
