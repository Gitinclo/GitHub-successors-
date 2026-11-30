package com.example.core

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

data class Vec3(val x: Float, val y: Float, val z: Float)

data class Mesh3DData(
    val name: String,
    val vertices: List<Vec3>,
    val edges: List<Pair<Int, Int>>,
    val faceCount: Int
)

object ObjMeshParser {
    fun parseObj(name: String, text: String): Mesh3DData? {
        val vertices = mutableListOf<Vec3>()
        val edges = linkedSetOf<Pair<Int, Int>>()
        var faces = 0

        text.lineSequence().forEach { rawLine ->
            val line = rawLine.trim()
            if (line.startsWith("v ")) {
                val parts = line.split(Regex("""\s+"""))
                if (parts.size >= 4) {
                    val x = parts[1].toFloatOrNull()
                    val y = parts[2].toFloatOrNull()
                    val z = parts[3].toFloatOrNull()
                    if (x != null && y != null && z != null) {
                        vertices.add(Vec3(x, y, z))
                    }
                }
            } else if (line.startsWith("f ")) {
                val parts = line.split(Regex("""\s+""")).drop(1)
                val indices = parts.mapNotNull { token ->
                    token.substringBefore("/").toIntOrNull()?.let { idx ->
                        if (idx > 0) idx - 1 else vertices.size + idx
                    }
                }.filter { it in vertices.indices }

                if (indices.size >= 2) {
                    faces++
                    for (i in indices.indices) {
                        val a = indices[i]
                        val b = indices[(i + 1) % indices.size]
                        if (a != b) {
                            val pair = if (a < b) a to b else b to a
                            edges.add(pair)
                        }
                    }
                }
            }
        }

        if (vertices.isEmpty()) return null
        return normalizeMesh(name, vertices, edges.take(1500), faces)
    }

    fun normalizeMesh(
        name: String,
        vertices: List<Vec3>,
        edges: List<Pair<Int, Int>>,
        faceCount: Int
    ): Mesh3DData {
        var minX = Float.POSITIVE_INFINITY
        var maxX = Float.NEGATIVE_INFINITY
        var minY = Float.POSITIVE_INFINITY
        var maxY = Float.NEGATIVE_INFINITY
        var minZ = Float.POSITIVE_INFINITY
        var maxZ = Float.NEGATIVE_INFINITY

        vertices.forEach { v ->
            if (v.x < minX) minX = v.x
            if (v.x > maxX) maxX = v.x
            if (v.y < minY) minY = v.y
            if (v.y > maxY) maxY = v.y
            if (v.z < minZ) minZ = v.z
            if (v.z > maxZ) maxZ = v.z
        }

        val cx = (minX + maxX) / 2f
        val cy = (minY + maxY) / 2f
        val cz = (minZ + maxZ) / 2f
        val scale = max(max(maxX - minX, maxY - minY), maxZ - minZ).coerceAtLeast(0.001f)

        val normalized = vertices.map { v ->
            Vec3(
                x = (v.x - cx) / (scale * 0.6f),
                y = (v.y - cy) / (scale * 0.6f),
                z = (v.z - cz) / (scale * 0.6f)
            )
        }
        return Mesh3DData(name = name, vertices = normalized, edges = edges, faceCount = faceCount)
    }

    /** Procedural aerospace 3D meshes used for built-in inspection or fallback previewing. */
    fun builtInMesh(seedName: String): Mesh3DData {
        val lower = seedName.lowercase()
        return when {
            lower.contains("torus") || lower.contains("ring") || lower.contains("turbine") -> createTorusMesh(seedName)
            lower.contains("wing") || lower.contains("kestrel") || lower.contains("drone") -> createDeltaWingMesh(seedName)
            else -> createGeodesicCapsuleMesh(seedName)
        }
    }

    private fun createGeodesicCapsuleMesh(name: String): Mesh3DData {
        val vertices = mutableListOf<Vec3>()
        val edges = linkedSetOf<Pair<Int, Int>>()
        val rings = 8
        val segs = 12
        for (r in 0..rings) {
            val phi = PI * r / rings
            val y = cos(phi).toFloat() * 1.1f
            val rad = sin(phi).toFloat() * 0.85f
            for (s in 0 until segs) {
                val theta = 2.0 * PI * s / segs
                vertices.add(Vec3((rad * cos(theta)).toFloat(), y, (rad * sin(theta)).toFloat()))
            }
        }
        for (r in 0 until rings) {
            for (s in 0 until segs) {
                val cur = r * segs + s
                val nextS = r * segs + (s + 1) % segs
                val nextR = (r + 1) * segs + s
                edges.add(cur to nextS)
                edges.add(cur to nextR)
            }
        }
        return Mesh3DData(name, vertices, edges.toList(), rings * segs)
    }

    private fun createTorusMesh(name: String): Mesh3DData {
        val vertices = mutableListOf<Vec3>()
        val edges = linkedSetOf<Pair<Int, Int>>()
        val majorSegs = 18
        val minorSegs = 10
        val majorR = 0.78f
        val minorR = 0.28f
        for (i in 0 until majorSegs) {
            val u = 2.0 * PI * i / majorSegs
            for (j in 0 until minorSegs) {
                val v = 2.0 * PI * j / minorSegs
                val x = ((majorR + minorR * cos(v)) * cos(u)).toFloat()
                val y = (minorR * sin(v)).toFloat()
                val z = ((majorR + minorR * cos(v)) * sin(u)).toFloat()
                vertices.add(Vec3(x, y, z))
            }
        }
        for (i in 0 until majorSegs) {
            for (j in 0 until minorSegs) {
                val cur = i * minorSegs + j
                val nextJ = i * minorSegs + (j + 1) % minorSegs
                val nextI = ((i + 1) % majorSegs) * minorSegs + j
                edges.add(cur to nextJ)
                edges.add(cur to nextI)
            }
        }
        return Mesh3DData(name, vertices, edges.toList(), majorSegs * minorSegs)
    }

    private fun createDeltaWingMesh(name: String): Mesh3DData {
        val vertices = listOf(
            Vec3(0f, 0.12f, 1.25f),    // 0 nose
            Vec3(0f, -0.10f, 1.0f),    // 1 chin
            Vec3(-1.35f, 0.0f, -0.75f),// 2 left wingtip
            Vec3(1.35f, 0.0f, -0.75f), // 3 right wingtip
            Vec3(-0.35f, 0.25f, -0.6f),// 4 left spine
            Vec3(0.35f, 0.25f, -0.6f), // 5 right spine
            Vec3(-0.35f, -0.18f, -0.6f),// 6 left belly
            Vec3(0.35f, -0.18f, -0.6f), // 7 right belly
            Vec3(0f, 0.58f, -0.95f),   // 8 tail fin tip
            Vec3(0f, 0.05f, -1.05f),   // 9 thruster center
            Vec3(-0.78f, 0.06f, -0.35f),// 10 left mid spar
            Vec3(0.78f, 0.06f, -0.35f)  // 11 right mid spar
        )
        val edges = listOf(
            0 to 1, 0 to 4, 0 to 5, 0 to 10, 0 to 11, 0 to 2, 0 to 3,
            1 to 6, 1 to 7, 1 to 2, 1 to 3,
            2 to 4, 2 to 6, 2 to 10,
            3 to 5, 3 to 7, 3 to 11,
            4 to 5, 4 to 6, 4 to 8, 4 to 9, 4 to 10,
            5 to 7, 5 to 8, 5 to 9, 5 to 11,
            6 to 7, 6 to 9, 7 to 9, 8 to 9
        )
        return Mesh3DData(name, vertices, edges, 18)
    }

    fun formatObjFromMesh(mesh: Mesh3DData): String {
        val sb = StringBuilder("# Kestrel 3D Mesh: ${mesh.name}\n")
        mesh.vertices.forEach { v ->
            sb.append("v %.4f %.4f %.4f\n".format(v.x, v.y, v.z))
        }
        mesh.edges.forEach { (a, b) ->
            sb.append("l ${a + 1} ${b + 1}\n")
        }
        return sb.toString()
    }
}
