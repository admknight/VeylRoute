package com.admknight.veylroute

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File
import java.net.URL
import java.security.MessageDigest
import java.util.zip.ZipFile
import javax.net.ssl.HttpsURLConnection

/** GitHub-only stable signed APK staging; no silent installation and no debug-to-release signing bypass. */
object VerifiedUpdate {
    data class Asset(val tag: String, val name: String, val url: String, val digest: String, val checksumUrl: String, val bytes: Long)
    private const val maxApk = 200L * 1024L * 1024L
    internal fun eligible(context: Context) {
        check(BuildConfig.FLAVOR == "github")
        check(!SessionState.status.value.active) { "Disconnect VeylRoute Nexus before updating." }
        check(!context.getSharedPreferences(VeylVpnService.PREFS, Context.MODE_PRIVATE).getBoolean(VeylVpnService.SESSION_REQUESTED, false))
        val cm = context.getSystemService(ConnectivityManager::class.java)
        check(cm.getNetworkCapabilities(cm.activeNetwork)?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) != true) { "Disconnect VPN before updating" }
    }
    private fun connection(url: String, guard: () -> Unit): HttpsURLConnection {
        var next = URL(url)
        repeat(5) {
            guard()
            check(next.protocol == "https" && next.host in setOf("github.com","release-assets.githubusercontent.com","objects.githubusercontent.com") && next.userInfo == null && next.port in setOf(-1,443))
            val c = next.openConnection() as HttpsURLConnection
            c.instanceFollowRedirects = false; c.connectTimeout = 12000; c.readTimeout = 30000
            c.setRequestProperty("User-Agent","VeylRoute-Android")
            val code = c.responseCode
            if (code == 200) return c
            val location = c.getHeaderField("Location")
            c.disconnect()
            check(code in setOf(301,302,303,307,308) && !location.isNullOrBlank())
            next = URL(next,location)
        }
        error("Too many redirects")
    }
    private fun download(url: String, target: File, max: Long, guard: () -> Unit,
        expected: Long? = null, progress: (Long,Long) -> Unit = { _,_ -> }): String {
        val c = connection(url,guard)
        val sha = MessageDigest.getInstance("SHA-256")
        try {
            if (c.contentLengthLong >= 0) check(c.contentLengthLong <= max && (expected == null || c.contentLengthLong == expected)) { "Unexpected download length." }
            c.inputStream.use { input -> target.outputStream().use { out ->
                var total=0L
                val buffer=ByteArray(65536)
                while(true) {
                    guard()
                    val n=input.read(buffer); if(n<0) break
                    total+=n; check(total<=max && (expected == null || total<=expected)) { "Download exceeds expected size." }
                    out.write(buffer,0,n); sha.update(buffer,0,n)
                    progress(total,expected ?: c.contentLengthLong)
                }
                check(total>0 && (expected == null || total == expected)) { "Incomplete download." }
            } }
            return sha.digest().joinToString("") { "%02x".format(it.toInt() and 255) }
        } finally { c.disconnect() }
    }
    private fun digest(file: File): String {
        val md=MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val b=ByteArray(65536)
            while(true) { val n=input.read(b); if(n<0) break; md.update(b,0,n) }
        }
        return md.digest().joinToString("") { "%02x".format(it.toInt() and 255) }
    }
    private fun verifyArchive(context: Context, file: File, asset: Asset) {
        check(file.isFile && asset.bytes in 1..maxApk && file.length()==asset.bytes && digest(file)==asset.digest) { "APK size or fingerprint mismatch." }
        val pm=context.packageManager
        @Suppress("DEPRECATION")
        val current=pm.getPackageInfo(context.packageName,PackageManager.GET_SIGNING_CERTIFICATES)
        @Suppress("DEPRECATION")
        val candidate=pm.getPackageArchiveInfo(file.absolutePath,PackageManager.GET_SIGNING_CERTIFICATES) ?: error("APK metadata unavailable")
        fun signer(info:android.content.pm.PackageInfo):Set<String> {
            val signatures=requireNotNull(info.signingInfo).apkContentsSigners
            require(signatures.isNotEmpty())
            return signatures.map { sig -> MessageDigest.getInstance("SHA-256").digest(sig.toByteArray()).joinToString("") { "%02x".format(it.toInt() and 255) } }.toSet()
        }
        UpdatePolicy.verifyIdentity(context.packageName,current.longVersionCode,signer(current),candidate.packageName,candidate.longVersionCode,candidate.versionName,signer(candidate),asset.tag)
        // Verify the signed archive matches the declared standalone APK ABI, not just its filename.
        val expectedAbis = UpdatePolicy.expectedAbis(asset.tag,asset.name)
        check(android.os.Build.SUPPORTED_ABIS.any { it in expectedAbis })
        ZipFile(file).use { zip ->
            val abis = zip.entries().asSequence().map { it.name }.filter { it.startsWith("lib/") && it.endsWith(".so") }
                .map { it.substringAfter("lib/").substringBefore('/') }.toSet()
            check(abis == expectedAbis) { "APK architecture mismatch" }
            for (abi in abis) for (lib in listOf("libtor.so","libhev-socks5-tunnel.so","libgojni.so"))
                check(zip.getEntry("lib/$abi/$lib") != null)
        }
    }
    @Synchronized fun stage(context: Context, asset: Asset, progress: (Long,Long) -> Unit = { _,_ -> }): File {
        eligible(context)
        UpdatePolicy.validateAsset(asset.tag,asset.name,asset.url,asset.digest,asset.checksumUrl)
        check(asset.bytes in 1..maxApk) { "Invalid APK size." }
        val guard = { eligible(context) }
        val dir=File(context.cacheDir,"verified-updates")
        check(dir.isDirectory || dir.mkdirs())
        val manifest=File(dir,"checksums.tmp")
        val partial=File(dir,"candidate.tmp")
        val final=File(dir,asset.name)
        try {
            download(asset.checksumUrl,manifest,128*1024L,guard)
            check(UpdatePolicy.checksumMatches(manifest.readLines(),asset.name,asset.digest)) { "Release fingerprint mismatch." }
            // Keep a previously staged APK only if the new trusted metadata and full
            // package, version, ABI and signing checks all still agree.
            if (final.isFile && runCatching { verifyArchive(context,final,asset) }.isSuccess) {
                eligible(context); progress(asset.bytes,asset.bytes); return final
            }
            check(!final.exists() || final.delete())
            check(download(asset.url,partial,maxApk,guard,asset.bytes,progress)==asset.digest) { "Downloaded APK fingerprint mismatch." }
            // The archive parser expects an APK path; verify after staging with a valid extension.
            check(!final.exists() || final.delete())
            check(partial.renameTo(final))
            try { verifyArchive(context,final,asset); eligible(context); return final }
            catch(e:Exception) { final.delete(); throw e }
        } finally { manifest.delete(); partial.delete() }
    }
    @Synchronized fun install(context: Context, asset: Asset, file: File): Intent {
        eligible(context); verifyArchive(context,file,asset)
        check(context.packageManager.canRequestPackageInstalls()) { "Allow this app to install unknown apps in Android settings." }
        val uri=FileProvider.getUriForFile(context,context.packageName+".updates",file)
        return Intent(Intent.ACTION_VIEW).setDataAndType(uri,"application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
}
