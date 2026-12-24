package net.mypapit.yellowroom.render

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.pow
import kotlin.math.sqrt

/** Growable quad mesh: position, normal, uv and a brightness baked into the vertex colour. */
class QuadMesh {
    private var buf = ByteBuffer.allocate(1 shl 16).order(ByteOrder.LITTLE_ENDIAN)
    private val lo = FloatArray(3) { Float.MAX_VALUE }; private val hi = FloatArray(3) { -Float.MAX_VALUE }
    val vertices get() = buf.position() / STRIDE
    val quads get() = vertices / 4
    val byteSize get() = buf.position() + quads * 24
    val min get() = lo.joinToString(",", "[", "]")
    val max get() = hi.joinToString(",", "[", "]")

    private fun vert(x: Float, y: Float, z: Float, n: FloatArray, s: Float, t: Float, c: Float) {
        if (buf.remaining() < STRIDE) { val b = ByteBuffer.allocate(buf.capacity() * 2).order(ByteOrder.LITTLE_ENDIAN); buf.flip(); b.put(buf); buf = b }
        buf.putFloat(x).putFloat(y).putFloat(z).putFloat(n[0]).putFloat(n[1]).putFloat(n[2]).putFloat(s).putFloat(t)
        val g = (c.coerceIn(0f, 1f) * 255).toInt().toByte(); buf.put(g).put(g).put(g).put(-1)
        lo[0] = minOf(lo[0], x); lo[1] = minOf(lo[1], y); lo[2] = minOf(lo[2], z); hi[0] = maxOf(hi[0], x); hi[1] = maxOf(hi[1], y); hi[2] = maxOf(hi[2], z)
    }

    /** Corner [o] plus edges [a] and [b]; the front faces a x b. [uv] is u0,v0,u1,v1 and [shade] is for o, o+a, o+a+b, o+b. */
    fun quad(o: FloatArray, a: FloatArray, b: FloatArray, uv: FloatArray, shade: FloatArray) {
        val n = floatArrayOf(a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0])
        val l = sqrt(n[0] * n[0] + n[1] * n[1] + n[2] * n[2]); for (i in 0..2) n[i] /= l
        vert(o[0], o[1], o[2], n, uv[0], uv[1], shade[0])
        vert(o[0] + a[0], o[1] + a[1], o[2] + a[2], n, uv[2], uv[1], shade[1])
        vert(o[0] + a[0] + b[0], o[1] + a[1] + b[1], o[2] + a[2] + b[2], n, uv[2], uv[3], shade[2])
        vert(o[0] + b[0], o[1] + b[1], o[2] + b[2], n, uv[0], uv[3], shade[3])
    }

    fun write(out: ByteBuffer) {
        out.put(buf.array(), 0, buf.position())
        for (q in 0 until quads) { val k = q * 4; out.putInt(k).putInt(k + 1).putInt(k + 2).putInt(k).putInt(k + 2).putInt(k + 3) }
    }
    companion object { const val STRIDE = 36 }
}

class Surface(val color: String, val normal: String? = null, val tint: Int = 0xFFFFFF, val roughness: Float = .95f, val blend: Boolean = false, val normalScale: Float = 1f)

/** Packs meshes into an in-memory GLB, so level geometry goes through the same loader and lit materials as the models. */
object Glb {
    private fun linear(c: Int) = (c / 255f).pow(2.2f)

    fun build(surfaces: List<Surface>, parts: List<Pair<Int, QuadMesh>>): ByteBuffer {
        val live = parts.filter { it.second.quads > 0 }
        val images = LinkedHashSet<String>().apply { surfaces.forEach { add(it.color); it.normal?.let(::add) } }.toList()
        val bin = ByteBuffer.allocate(live.sumOf { it.second.byteSize }).order(ByteOrder.LITTLE_ENDIAN)
        val views = ArrayList<String>(); val acc = ArrayList<String>(); val meshes = ArrayList<String>(); val nodes = ArrayList<String>()
        live.forEachIndexed { i, (mat, m) ->
            val at = bin.position(); m.write(bin); val vb = m.vertices * QuadMesh.STRIDE; val v = i * 2; val a = i * 5
            views += """{"buffer":0,"byteOffset":$at,"byteLength":$vb,"byteStride":${QuadMesh.STRIDE},"target":34962}"""
            views += """{"buffer":0,"byteOffset":${at + vb},"byteLength":${m.quads * 24},"target":34963}"""
            acc += """{"bufferView":$v,"componentType":5126,"count":${m.vertices},"type":"VEC3","min":${m.min},"max":${m.max}}"""
            acc += """{"bufferView":$v,"byteOffset":12,"componentType":5126,"count":${m.vertices},"type":"VEC3"}"""
            acc += """{"bufferView":$v,"byteOffset":24,"componentType":5126,"count":${m.vertices},"type":"VEC2"}"""
            acc += """{"bufferView":$v,"byteOffset":32,"componentType":5121,"normalized":true,"count":${m.vertices},"type":"VEC4"}"""
            acc += """{"bufferView":${v + 1},"componentType":5125,"count":${m.quads * 6},"type":"SCALAR"}"""
            meshes += """{"primitives":[{"attributes":{"POSITION":$a,"NORMAL":${a + 1},"TEXCOORD_0":${a + 2},"COLOR_0":${a + 3}},"indices":${a + 4},"material":$mat}]}"""
            nodes += """{"mesh":$i,"name":"part$i"}"""
        }
        val mats = surfaces.map { s ->
            val t = s.tint; val nrm = s.normal?.let { ""","normalTexture":{"index":${images.indexOf(it)},"scale":${s.normalScale}}""" } ?: ""
            """{"pbrMetallicRoughness":{"baseColorTexture":{"index":${images.indexOf(s.color)}},"baseColorFactor":[${linear(t shr 16 and 255)},${linear(t shr 8 and 255)},${linear(t and 255)},1],"metallicFactor":0,"roughnessFactor":${s.roughness}}$nrm${if (s.blend) ""","alphaMode":"BLEND"""" else ""}}"""
        }
        val json = """{"asset":{"version":"2.0"},"scene":0,"scenes":[{"nodes":[${nodes.indices.joinToString(",")}]}],"nodes":[${nodes.joinToString(",")}],"meshes":[${meshes.joinToString(",")}],""" +
            """"accessors":[${acc.joinToString(",")}],"bufferViews":[${views.joinToString(",")}],"buffers":[{"byteLength":${bin.capacity()}}],""" +
            """"images":[${images.joinToString(",") { """{"uri":"$it"}""" }}],"samplers":[{"magFilter":9729,"minFilter":9987,"wrapS":10497,"wrapT":10497}],""" +
            """"textures":[${images.indices.joinToString(",") { """{"source":$it,"sampler":0}""" }}],"materials":[${mats.joinToString(",")}]}"""
        val j = json.toByteArray(); val pad = (4 - j.size % 4) % 4
        return ByteBuffer.allocateDirect(28 + j.size + pad + bin.capacity()).order(ByteOrder.LITTLE_ENDIAN).apply {
            putInt(0x46546C67); putInt(2); putInt(capacity()); putInt(j.size + pad); putInt(0x4E4F534A); put(j); repeat(pad) { put(32) }
            putInt(bin.capacity()); putInt(0x004E4942); put(bin.array()); flip()
        }
    }
}
