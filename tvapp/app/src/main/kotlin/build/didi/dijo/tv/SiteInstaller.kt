package build.didi.dijo.tv

import android.content.Context
import java.io.File

/**
 * Copies the static site from the APK's assets (assets/www) into files/site/<version>/ once
 * per installed build. Serving real files gives the server cheap existence checks and HTTP
 * Range support; AssetManager offers neither. Old versions are deleted.
 */
object SiteInstaller {
    fun install(context: Context): File {
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        val root = File(context.filesDir, "site")
        val dir = File(root, "${info.longVersionCode}-${info.lastUpdateTime}")
        val marker = File(dir, ".complete")
        if (!marker.exists()) {
            dir.deleteRecursively()
            copyAssets(context, "www", dir)
            marker.writeText("ok")
        }
        root.listFiles()?.filter { it != dir }?.forEach { it.deleteRecursively() }
        return dir
    }

    private fun copyAssets(context: Context, path: String, dest: File) {
        val children = context.assets.list(path).orEmpty()
        if (children.isEmpty()) {
            // A file (AssetManager can't tell files from empty dirs; the site has no empty dirs).
            dest.parentFile?.mkdirs()
            context.assets.open(path).use { input -> dest.outputStream().use { input.copyTo(it) } }
        } else {
            dest.mkdirs()
            for (child in children) copyAssets(context, "$path/$child", File(dest, child))
        }
    }
}
