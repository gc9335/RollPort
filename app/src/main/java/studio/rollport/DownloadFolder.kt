package studio.rollport

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import java.io.IOException

/** A persisted system picker grant, never general access to the phone's files. */
internal data class DownloadFolder(val tree: Uri?, val label: String) {
    companion object {
        const val DEFAULT = "Pictures / RollPort"
        private const val GRANT = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION

        fun read(context: Context): DownloadFolder {
            val prefs = context.getSharedPreferences("download", Context.MODE_PRIVATE)
            val uri = prefs.getString("tree", null)?.let(Uri::parse)
            return DownloadFolder(uri, prefs.getString("label", null) ?: DEFAULT)
        }

        fun choose(context: Context, tree: Uri?): DownloadFolder {
            val resolver = context.contentResolver
            val previous = read(context)
            val selected = if (tree == null) DownloadFolder(null, DEFAULT) else {
                requireTransfer(DocumentsContract.isTreeUri(tree), "请选择一个文件夹")
                val id = DocumentsContract.getTreeDocumentId(tree)
                val folder = DocumentsContract.buildDocumentUriUsingTree(tree, id)
                val name = resolver.query(folder, arrayOf(Document.COLUMN_DISPLAY_NAME, Document.COLUMN_FLAGS),
                    null, null, null)?.use { data ->
                    requireTransfer(data.moveToFirst() && data.getInt(1) and Document.FLAG_DIR_SUPPORTS_CREATE != 0,
                        "该文件夹不可写，请重新选择")
                    data.getString(0)
                } ?: throw IOException("无法读取这个文件夹")
                if (tree.authority == "com.android.externalstorage.documents" && id == "primary:Pictures/RollPort") {
                    DownloadFolder(null, DEFAULT)
                } else {
                    resolver.takePersistableUriPermission(tree, GRANT)
                    val display = if (tree.authority == "com.android.externalstorage.documents")
                        id.substringAfter(':').replace("/", " / ").ifBlank { name } else name
                    DownloadFolder(tree, display)
                }
            }
            context.getSharedPreferences("download", Context.MODE_PRIVATE).edit()
                .putString("tree", selected.tree?.toString()).putString("label", selected.label).apply()
            if (previous.tree != null && previous.tree != selected.tree) {
                runCatching { resolver.releasePersistableUriPermission(previous.tree, GRANT) }
            }
            return selected
        }
    }
}
