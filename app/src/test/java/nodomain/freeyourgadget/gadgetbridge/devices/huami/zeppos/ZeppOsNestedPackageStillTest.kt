// SPDX-License-Identifier: AGPL-3.0-or-later
package nodomain.freeyourgadget.gadgetbridge.devices.huami.zeppos

import android.net.Uri
import nodomain.freeyourgadget.gadgetbridge.test.TestBase
import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Synthetic ZIP containers, never installed on hardware. Exercises the original installer parser. */
class ZeppOsNestedPackageStillTest : TestBase() {
    private fun zip(vararg entries: Pair<String, ByteArray>): ByteArray {
        val output=ByteArrayOutputStream()
        ZipOutputStream(output).use { z -> entries.forEach { (name,bytes) -> z.putNextEntry(ZipEntry(name)); z.write(bytes); z.closeEntry() } }
        return output.toByteArray()
    }
    private fun device(type:String="watchface")=zip("app.json" to """{"app":{"appId":19082001,"appName":"Synthetic","version":{"name":"0.0.0"},"appType":"$type","vender":"Test","icon":""}}""".toByteArray())
    private fun entry(name:String,source:Int=8913152)="""{"name":"$name","platforms":[{"deviceSource":$source}]}"""
    private fun zab(entries: List<Pair<String,ByteArray>>, manifest: String, extra: Pair<String,ByteArray>?=null): ByteArray =
        zip(*((listOf("manifest.json" to manifest.toByteArray())+entries+listOfNotNull(extra)).toTypedArray()))
    private fun parse(bytes:ByteArray):ZeppOsFwHelper {
        val file=File.createTempFile("synthetic-zab-",".zab",context.cacheDir);file.writeBytes(bytes)
        return try { ZeppOsFwHelper(Uri.fromFile(file),context,listOf("Amazfit Active 2"),setOf(8913152)) } finally { file.delete() }
    }
    @Test fun invalidFirstDeviceArchiveDoesNotHideCompatibleSecondArchive() {
        val good=device()
        val result=parse(zab(listOf("bad.zpk" to zip("device.zip" to "not a zip".toByteArray()),"corrupt.zpk" to zip("device.zip" to byteArrayOf(0x50,0x4b,0x03,0x04,0)),"good.zpk" to zip("device.zip" to good)),
            """{"zpks":[${entry("bad.zpk")},${entry("corrupt.zpk")},${entry("good.zpk")}]}"""))
        assertTrue(result.isValid);assertArrayEquals(good,result.file.readBytes())
    }
    @Test fun compatibleAppAndDirectZpkWork() {
        val good=device("app")
        val result=parse(zab(listOf("good.zpk" to zip("device.zip" to good)),"""{"zpks":[${entry("good.zpk")}]}"""))
        assertTrue(result.isValid);assertArrayEquals(good,result.file.readBytes())
        assertTrue(parse(zip("device.zip" to good)).isValid)
        assertTrue(parse(zip("manifest.json" to "{}".toByteArray(), "device.zip" to good)).isValid)
    }
    @Test fun incompatibleManifestCannotFallBackToUnscopedDeviceArchive() {
        val good=device()
        assertFalse(parse(zab(listOf("other.zpk" to zip("device.zip" to good)),"""{"zpks":[${entry("other.zpk",123)}]}""","device.zip" to good)).isValid)
        assertFalse(parse(zip("device.zip" to zip("device.zip" to good))).isValid)
    }
}
