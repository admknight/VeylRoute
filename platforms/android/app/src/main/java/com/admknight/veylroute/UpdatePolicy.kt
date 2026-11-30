package com.admknight.veylroute

import java.util.Locale

object UpdatePolicy {
    const val REPOSITORY_ID = 1463968322L
    val repositories = listOf("admknight/VeylRouteNexus", "admknight/VeylRoute")
    fun trustedRepository(id: Long, fullName: String): String {
        require(id == REPOSITORY_ID && fullName in repositories)
        return fullName
    }
    fun assetName(tag: String): String {
        require(Regex("android-v[0-9]+\\.[0-9]+\\.[0-9]+").matches(tag))
        return "VeylRoute-Nexus-Android-${tag.removePrefix("android-v")}.apk"
    }
    fun validateAsset(tag: String, name: String, url: String, digest: String, checksumUrl: String) {
        require(Regex("android-v[0-9]+\\.[0-9]+\\.[0-9]+").matches(tag))
        require(name == assetName(tag))
        require(Regex("[0-9a-f]{64}").matches(digest))
        require(repositories.any { repo ->
            val base = "https://github.com/$repo/releases/download/$tag/"
            url == base + name && checksumUrl == base + "SHA256SUMS-Android.txt"
        })
    }
    fun checksumMatches(lines: List<String>, name: String, digest: String): Boolean {
        val matches = lines.mapNotNull { Regex("([0-9a-fA-F]{64})[ \\t]+\\*?([^/\\\\]+)").matchEntire(it.trim()) }.filter { it.groupValues[2] == name }
        return matches.size == 1 && matches.single().groupValues[1].lowercase(Locale.ROOT) == digest
    }
    fun verifyIdentity(packageName: String, currentVersion: Long, currentSigner: Set<String>, candidatePackage: String, candidateVersion: Long, candidateVersionName: String?, candidateSigner: Set<String>, tag: String) {
        require(packageName == candidatePackage && candidateVersion > currentVersion)
        require(candidateVersionName == tag.removePrefix("android-v"))
        require(currentSigner.isNotEmpty() && candidateSigner == currentSigner)
    }
    fun version(tag:String): List<Int> = tag.removePrefix("android-v").split('.').map { it.toInt() }.also { require(it.size == 3 && it.all { n -> n >= 0 }) }
    fun compare(a:List<Int>, b:List<Int>):Int {
        require(a.size==3 && b.size==3)
        for(i in 0..2) if(a[i]!=b[i]) return a[i].compareTo(b[i])
        return 0
    }
}
