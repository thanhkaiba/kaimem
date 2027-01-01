package io.github.thanhkaiba.kaimem.data

import android.content.Context
import android.os.Build
import io.github.thanhkaiba.kaimem.core.ai.ClaudeLauncher
import io.github.thanhkaiba.kaimem.core.ai.ClaudeProcess
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.URL
import java.security.DigestInputStream
import java.security.MessageDigest
import java.util.Base64

/** The download did not match what Anthropic published. */
class MismatchException : IOException("The download does not match the published file")

/**
 * Claude Code, Anthropic's own program, running on the phone.
 *
 * Claude Code is only built for ordinary Linux, so it runs inside a small Linux folder (Alpine)
 * with the help of proot. The `claude` file comes straight from Anthropic's npm packages, is
 * checked against the published hash, and is left exactly as it is.
 */
class ClaudeCode(private val context: Context) : ClaudeLauncher {
    private val native get() = File(context.applicationInfo.nativeLibraryDir)
    private val home = File(context.filesDir, "claude")
    private val linux = File(home, "linux")
    private val installed = File(home, "version")

    /** Needs a 64-bit phone, and the Android version this way of running it has been used on. */
    val isSupported get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && abi != null

    val isInstalled get() = installed.exists() && installed.readText() == VERSION

    /** Downloads Claude Code (about 165 MB). [onProgress] gets the part done, from 0 to 1. */
    @Throws(IOException::class)
    fun install(onProgress: (Float) -> Unit) {
        val release = RELEASES[abi] ?: throw IOException("This phone cannot run Claude Code")
        home.deleteRecursively()
        File(home, "tmp").mkdirs()
        File(home, "lib").mkdirs()
        // Android's installer only accepts file names ending in .so, and proot looks for this name.
        File(native, "libtalloc.so").copyTo(File(home, "lib/libtalloc.so.2"))

        context.assets.open("linux-$abi.rootfs").use { unpack(it, linux) }
        File(linux, "etc/resolv.conf").writeText("nameserver 1.1.1.1\nnameserver 8.8.8.8\n")

        val connection = URL(release.url).openConnection().apply {
            connectTimeout = 20_000
            readTimeout = 30_000
        }
        val total = connection.contentLengthLong
        val digest = MessageDigest.getInstance("SHA-512")
        val counted = object : DigestInputStream(connection.getInputStream(), digest) {
            var done = 0L
            override fun read(b: ByteArray, off: Int, len: Int) = super.read(b, off, len).also {
                if (it > 0) {
                    done += it
                    if (total > 0) onProgress(done.toFloat() / total)
                }
            }
        }
        counted.use { unpack(it, File(linux, "opt")) }
        if (Base64.getEncoder().encodeToString(digest.digest()) != release.sha512) {
            home.deleteRecursively()
            throw MismatchException()
        }
        installed.writeText(VERSION)
    }

    /** Runs the `claude` command. The token goes into the environment of that one process only. */
    override fun start(arguments: List<String>, token: String): ClaudeProcess {
        val command = listOf(
            // Prints its process id and then becomes proot, so that the command can be stopped later.
            "/system/bin/sh", "-c", "echo \$\$; exec \"\$@\"", "kaimem",
            File(native, "libproot.so").path,
            "--kill-on-exit", "--link2symlink", "-0",
            "-r", linux.path, "-b", "/dev", "-b", "/proc", "-b", "/sys", "-w", "/root",
            "/opt/package/claude",
        ) + arguments
        val builder = ProcessBuilder(command).directory(home)
        builder.environment().apply {
            clear()
            put("LD_LIBRARY_PATH", "${File(home, "lib")}:$native")
            put("PROOT_LOADER", File(native, "libproot-loader.so").path)
            put("PROOT_TMP_DIR", File(home, "tmp").path)
            put("HOME", "/root")
            put("PATH", "/usr/bin:/bin")
            put("TMPDIR", "/tmp")
            put("LANG", "C.UTF-8")
            put("DISABLE_AUTOUPDATER", "1")
            // With no connection the person is told soon, not after a long run of attempts.
            put("CLAUDE_CODE_MAX_RETRIES", "2")
            put("CLAUDE_CODE_OAUTH_TOKEN", token)
        }
        val process = builder.start()
        val output = process.inputStream
        val first = generateSequence { output.read().takeIf { it >= 0 && it != '\n'.code } }.map { it.toChar() }.joinToString("")
        val pid = first.toIntOrNull() ?: run {
            process.destroy()
            throw IOException("The command did not start: ${first.take(200)}")
        }
        return object : ClaudeProcess {
            override val stdin = process.outputStream
            override val stdout = output
            override val stderr = process.errorStream
            override fun waitFor() = process.waitFor()

            /** Process.destroy() only asks politely, and proot ignores that; Claude goes down with proot. */
            override fun kill() = android.os.Process.killProcess(pid)
        }
    }

    private fun unpack(archive: InputStream, target: File) {
        target.mkdirs()
        val tar = ProcessBuilder("/system/bin/tar", "-xz", "-C", target.path).redirectErrorStream(true).start()
        // tar can stop reading early when it fails; its own message says why.
        runCatching { tar.outputStream.use { archive.copyTo(it, 1 shl 16) } }
        val output = tar.inputStream.bufferedReader().readText()
        if (tar.waitFor() != 0) throw IOException("Could not unpack: ${output.take(300)}")
    }

    private data class Release(val url: String, val sha512: String)

    private companion object {
        const val VERSION = "2.1.358"
        val abi: String? = Build.SUPPORTED_ABIS.firstOrNull { it == "arm64-v8a" || it == "x86_64" }

        fun npm(name: String, sha512: String) =
            Release("https://registry.npmjs.org/@anthropic-ai/claude-code-$name/-/claude-code-$name-$VERSION.tgz", sha512)

        /** The hashes npm publishes for these packages (`dist.integrity`). */
        val RELEASES = mapOf(
            "arm64-v8a" to npm("linux-arm64-musl", "5Pep2fW9+VIUCm02ZZGPMealGtbLFRvCQQFboxEml0q3SxGb4UXFzBtRb5LKW27aqBVRjmW40K/06P6ADmOGdA=="),
            "x86_64" to npm("linux-x64-musl", "4tCEWyxuCRkLzTjMtkGpLcbHZPBKBbZ0Wv/EgXGQEln1CGYOmo1Vv6lJ50dzXUAMryX0qF7YQp/BMDDna7eqxA=="),
        )
    }
}

/** Where the download of Claude Code stands. */
sealed interface InstallState {
    /** This phone cannot run Claude Code. */
    data object Unsupported : InstallState
    data object Missing : InstallState
    data class Downloading(val progress: Float) : InstallState
    data object Ready : InstallState

    /** [mismatch]: the file arrived but is not the one Anthropic published. */
    data class Failed(val mismatch: Boolean) : InstallState
}

/** The download of Claude Code; it carries on while the person moves between screens. */
class ClaudeInstaller(private val claude: ClaudeCode, private val scope: CoroutineScope, private val onChange: () -> Unit) {
    private val current = MutableStateFlow(settled())
    val state: StateFlow<InstallState> = current

    private fun settled() = when {
        !claude.isSupported -> InstallState.Unsupported
        claude.isInstalled -> InstallState.Ready
        else -> InstallState.Missing
    }

    fun start() {
        if (current.value is InstallState.Downloading || !claude.isSupported) return
        current.value = InstallState.Downloading(0f)
        scope.launch(Dispatchers.IO) {
            current.value = try {
                claude.install { current.value = InstallState.Downloading(it) }
                InstallState.Ready
            } catch (e: IOException) {
                InstallState.Failed(mismatch = e is MismatchException)
            }
            onChange()
        }
    }
}
