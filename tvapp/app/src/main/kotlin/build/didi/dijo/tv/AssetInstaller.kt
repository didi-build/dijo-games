package build.didi.dijo.tv

import android.content.Context
import java.io.File

/**
 * Copies an asset folder (the phone pages, the games) from the APK into
 * files/<name>/<version>/ once per installed build, so the server serves real files.
 * Old versions are deleted.
 */
object AssetInstaller {
    fun install(context: Context, name: String): File {
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        val root = File(context.filesDir, name)
        val dir = File(root, "${info.longVersionCode}-${info.lastUpdateTime}")
        val marker = File(dir, ".complete")
        if (!marker.exists()) {
            dir.deleteRecursively()
            copyAssets(context, name, dir)
            marker.writeText("ok")
        }
        root.listFiles()?.filter { it != dir }?.forEach { it.deleteRecursively() }
        return dir
    }

    private fun copyAssets(context: Context, path: String, dest: File) {
        val children = context.assets.list(path).orEmpty()
        if (children.isEmpty()) {
            // A file (AssetManager can't tell files from empty dirs; ours have none).
            dest.parentFile?.mkdirs()
            context.assets.open(path).use { input -> dest.outputStream().use { input.copyTo(it) } }
        } else {
            dest.mkdirs()
            for (child in children) copyAssets(context, "$path/$child", File(dest, child))
        }
    }
}
