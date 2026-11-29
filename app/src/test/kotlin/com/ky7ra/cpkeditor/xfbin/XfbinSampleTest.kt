package com.ky7ra.cpkeditor.xfbin

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * Facts proven against the two real Storm 4 files (3kksbod1.xfbin / 3kksacc1.xfbin). The files are game assets and
 * are not in the repository: set XFBIN_SAMPLE_DIR to a folder holding them, otherwise these tests are skipped.
 */
class XfbinSampleTest {
    private fun sample(vararg names: String): ByteArray? {
        val dir = System.getenv("XFBIN_SAMPLE_DIR") ?: return null
        val f = File(dir).listFiles()?.firstOrNull { file -> names.any { file.name.endsWith(it) } } ?: return null
        return f.readBytes()
    }

    @Test fun containerOfBothSamples() {
        for (n in listOf("3kksbod1.xfbin", "3kksacc1.xfbin")) {
            val bytes = sample(n)
            assumeTrue("sample $n not available", bytes != null)
            val f = XfbinParser.parse(bytes!!)
            assertEquals(247, f.chunks.size)
            assertEquals(7, f.pages.size)
            assertEquals(25, f.chunksOfType(XfbinFile.TYPE_MODEL).size)
            assertEquals(191, f.chunksOfType(XfbinFile.TYPE_COORD).size)
            assertEquals(5, f.chunksOfType(XfbinFile.TYPE_TEXTURE).size)
            assertEquals(9, f.chunksOfType(XfbinFile.TYPE_MATERIAL).size)
            // every texture chunk carries an NTP3, every model chunk an NDP3 (this is what proved the page-local mapping)
            f.chunksOfType(XfbinFile.TYPE_TEXTURE).forEach { assertTrue(f.bin.find("NTP3", it.dataOffset, 0x20) >= 0) }
            f.chunksOfType(XfbinFile.TYPE_MODEL).forEach { assertTrue(f.bin.find("NDP3", it.dataOffset, 0x40) >= 0) }
        }
    }

    @Test fun fullModelOfBothSamples() {
        for (n in listOf("3kksbod1.xfbin", "3kksacc1.xfbin")) {
            val bytes = sample(n)
            assumeTrue("sample $n not available", bytes != null)
            val r = XfbinLoader.load(bytes!!, n)
            assertNull(r.fatal)
            assertEquals(0, r.report.issues.size)
            val m = r.model!!
            assertEquals(26, m.meshes.size)
            assertEquals(17603, m.vertexCount)
            assertEquals(18388, m.triangleCount)
            assertEquals(9, m.materials.size)
            assertEquals(5, m.textures.size)
            assertEquals(191, m.skeleton.bones.size)
            assertEquals(0, m.animations.size)
            assertEquals(-1, m.skeleton.bones[0].parent)
            assertTrue(m.skeleton.bones.drop(1).all { it.parent in 0 until it.index })
            // the model hangs on bones whose names we can check: skinned body is the biggest mesh
            assertEquals(10018, m.meshes.maxOf { it.vertexCount })
            // every mesh got a diffuse texture
            assertTrue(m.meshes.all { m.materials[it.materialIndex].diffuseTexture >= 0 })
            // skin weights sum to 1 and indices are inside the skeleton
            val body = m.meshes.first { it.vertexCount == 10018 }
            for (i in 0 until 10018) {
                var s = 0f
                for (k in 0..3) s += body.boneWeights!![i * 4 + k]
                assertEquals(1f, s, 1e-3f)
            }
            assertTrue(body.boneIndices!!.all { it in 0 until 191 })
            // the fitting box ignores the 3-vertex tongue that sits outside the body
            assertTrue(m.fitBounds[5] - m.fitBounds[2] < 100f)
        }
    }

    @Test fun skeletonNamesMatchRiggedParts() {
        val bytes = sample("3kksbod1.xfbin")
        assumeTrue(bytes != null)
        val m = XfbinLoader.load(bytes!!, "x").model!!
        // bone indices stored in the model prefixes were verified by name against these coords
        assertTrue(m.skeleton.bones[73].name.contains("tongue", true))
        assertTrue(m.skeleton.bones[74].name.contains("lower teeth", true))
        assertTrue(m.skeleton.bones[87].name.contains("eye_r2", true))
    }

    @Test fun skinnedVerticesSitNearTheirDominantBone() {
        val bytes = sample("3kksbod1.xfbin")
        assumeTrue(bytes != null)
        val m = XfbinLoader.load(bytes!!, "x").model!!
        val body = m.meshes.first { it.vertexCount == 10018 }
        // evidence for the Euler order: mean distance to the dominant bone is ~10 units for Rx*Ry*Rz, > 30 for the other orders
        var sum = 0.0
        val weights = body.boneWeights!!
        for (i in 0 until body.vertexCount) {
            var best = 0
            for (k in 1..3) if (weights[i * 4 + k] > weights[i * 4 + best]) best = k
            val j = m.boneJoints
            val b = body.boneIndices!![i * 4 + best]
            val dx = body.positions[i * 3] - j[b * 3]; val dy = body.positions[i * 3 + 1] - j[b * 3 + 1]; val dz = body.positions[i * 3 + 2] - j[b * 3 + 2]
            sum += Math.sqrt((dx * dx + dy * dy + dz * dz).toDouble())
        }
        assertTrue("mean distance ${sum / body.vertexCount}", sum / body.vertexCount < 15.0)
    }

    @Test fun truncatedRealFileFailsCleanly() {
        val bytes = sample("3kksbod1.xfbin")
        assumeTrue(bytes != null)
        for (cut in listOf(10, 100, 0x1f60, 0x2d6000, 0x2d7000, 3_000_000, 5_000_000)) {
            val r = XfbinLoader.load(bytes!!.copyOf(cut), "cut")
            assertNotNull(r)
        }
    }
}
