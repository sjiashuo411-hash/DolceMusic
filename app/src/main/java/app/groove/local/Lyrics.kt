package app.groove.local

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

    /** 在后台线程调用。找不到或解析不出歌词时返回空列表。 */
    fun load(ctx: Context, fileName: String?, title: String?, path: String?): List<LyricLine> {
        val names = candidateNames(fileName, title)
        if (names.isEmpty()) return emptyList()
        val bytes = readSibling(path, names)
            ?: readFromMediaStore(ctx, names)
            ?: readFromCommonFolders(names)
            ?: return emptyList()
        return parse(decode(bytes))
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
    private fun decode(bytes: ByteArray): String {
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
