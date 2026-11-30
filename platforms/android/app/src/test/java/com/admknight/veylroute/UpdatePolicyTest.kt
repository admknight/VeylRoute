package com.admknight.veylroute

import org.junit.Assert.*
import org.junit.Test

class UpdatePolicyTest {
    private val tag="android-v1.0.0"
    private val name="VeylRoute-Nexus-Android-1.0.0.apk"
    private val base="https://github.com/admknight/VeylRoute/releases/download/$tag/"
    private val hash="a".repeat(64)
    @Test fun exactAndroidAssetOnly() {
        assertEquals(name, UpdatePolicy.assetName(tag))
        UpdatePolicy.validateAsset(tag,name,base+name,hash,base+"SHA256SUMS-Android.txt")
        for (wrong in listOf("VeylRoute-Android-1.0.0-GitHub.apk", "VeylRoute-Nexus-Android-1.0.0-qualification-GitHub.apk", "VeylRoute-Nexus-Android-1.0.0-github-debug.apk")) {
            assertThrows(IllegalArgumentException::class.java) { UpdatePolicy.validateAsset(tag,wrong,base+wrong,hash,base+"SHA256SUMS-Android.txt") }
        }
        assertThrows(IllegalArgumentException::class.java) { UpdatePolicy.validateAsset("v3.0.1",name,base+name,hash,base+"SHA256SUMS-Android.txt") }
        assertThrows(IllegalArgumentException::class.java) { UpdatePolicy.validateAsset(tag,name,"https://example.org/$name",hash,base+"SHA256SUMS-Android.txt") }
    }
    @Test fun repositoryLookedUpByPermanentId() {
        assertEquals("https://api.github.com/repositories/1463968322", UpdatePolicy.repositoryApi())
        assertTrue(UpdatePolicy.releasesApi().startsWith("https://api.github.com/repositories/1463968322/releases"))
    }
    @Test fun repositoryRenamePreservesStrictIdentity() {
        val renamed = "https://github.com/admknight/VeylRouteNexus/releases/download/$tag/"
        assertEquals("admknight/VeylRouteNexus", UpdatePolicy.trustedRepository(1463968322L, "admknight/VeylRouteNexus"))
        assertEquals("admknight/VeylRoute", UpdatePolicy.trustedRepository(1463968322L, "admknight/VeylRoute"))
        assertThrows(IllegalArgumentException::class.java) { UpdatePolicy.trustedRepository(123L, "admknight/VeylRouteNexus") }
        assertThrows(IllegalArgumentException::class.java) { UpdatePolicy.trustedRepository(1463968322L, "other/VeylRouteNexus") }
        UpdatePolicy.validateAsset(tag,name,renamed+name,hash,renamed+"SHA256SUMS-Android.txt")
        assertThrows(IllegalArgumentException::class.java) { UpdatePolicy.validateAsset(tag,name,renamed+name,hash,base+"SHA256SUMS-Android.txt") }
    }
    @Test fun rejectsChangedOrAmbiguousManifest() {
        assertTrue(UpdatePolicy.checksumMatches(listOf("$hash  $name"),name,hash))
        assertFalse(UpdatePolicy.checksumMatches(listOf("${"b".repeat(64)}  $name"),name,hash))
        assertFalse(UpdatePolicy.checksumMatches(listOf("$hash  $name","$hash  $name"),name,hash))
        assertFalse(UpdatePolicy.checksumMatches(listOf("$hash  ../$name"),name,hash))
    }
    @Test fun rejectsWrongSignerPackageAndDowngrade() {
        val s=setOf("signer-a")
        UpdatePolicy.verifyIdentity("pkg",1,s,"pkg",2,"1.0.0",s,tag)
        assertThrows(IllegalArgumentException::class.java) { UpdatePolicy.verifyIdentity("pkg",1,s,"other",2,"1.0.0",s,tag) }
        assertThrows(IllegalArgumentException::class.java) { UpdatePolicy.verifyIdentity("pkg",1,s,"pkg",1,"1.0.0",s,tag) }
        assertThrows(IllegalArgumentException::class.java) { UpdatePolicy.verifyIdentity("pkg",1,s,"pkg",2,"1.0.0",setOf("signer-b"),tag) }
        assertThrows(IllegalArgumentException::class.java) { UpdatePolicy.verifyIdentity("pkg",1,s,"pkg",2,"2.0.0",s,tag) }
    }
    @Test fun selectsNativeAbiAndUniversalFallbackWithoutChangingVersion() {
        val arm64=UpdatePolicy.assetName(tag,"arm64-v8a")
        val arm=UpdatePolicy.assetName(tag,"armeabi-v7a")
        val x64=UpdatePolicy.assetName(tag,"x86_64")
        val names=listOf(name,arm64,arm,x64)
        assertEquals(arm64,UpdatePolicy.selectAsset(tag,listOf("arm64-v8a","armeabi-v7a"),names))
        assertEquals(arm,UpdatePolicy.selectAsset(tag,listOf("armeabi-v7a"),names))
        assertEquals(x64,UpdatePolicy.selectAsset(tag,listOf("x86_64"),names))
        assertEquals(name,UpdatePolicy.selectAsset(tag,listOf("arm64-v8a"),listOf(name)))
        assertEquals(name,UpdatePolicy.selectAsset(tag,listOf("x86_64"),listOf(arm64,name)))
        assertNull(UpdatePolicy.selectAsset(tag,listOf("riscv64"),names))
        assertNull(UpdatePolicy.selectAsset(tag,listOf("x86_64"),listOf(arm64)))
        assertThrows(IllegalArgumentException::class.java) { UpdatePolicy.selectAsset(tag,listOf("arm64-v8a"),listOf(arm64,arm64,name)) }
        assertEquals(setOf("arm64-v8a"),UpdatePolicy.expectedAbis(tag,arm64))
        assertEquals(UpdatePolicy.supportedAbis.toSet(),UpdatePolicy.expectedAbis(tag,name))
        for (asset in names) UpdatePolicy.validateAsset(tag,asset,base+asset,hash,base+"SHA256SUMS-Android.txt")
        val unsupported="VeylRoute-Nexus-Android-1.0.0-riscv64.apk"
        assertThrows(IllegalArgumentException::class.java) { UpdatePolicy.validateAsset(tag,unsupported,base+unsupported,hash,base+"SHA256SUMS-Android.txt") }
    }
    @Test fun numericVersionOrder() {
        assertTrue(UpdatePolicy.compare(UpdatePolicy.version("android-v1.10.0"),UpdatePolicy.version("android-v1.2.0")) > 0)
    }
}
