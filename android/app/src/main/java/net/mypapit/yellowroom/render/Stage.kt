package net.mypapit.yellowroom.render

import android.content.res.AssetManager
import android.view.Choreographer
import android.view.Surface
import android.view.SurfaceView
import com.google.android.filament.*
import com.google.android.filament.android.DisplayHelper
import com.google.android.filament.android.UiHelper
import com.google.android.filament.gltfio.*
import net.mypapit.yellowroom.core.*
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.*

/** Everything a maze needs that can be prepared away from the UI thread. */
class LevelData(val maze: Maze, assets: AssetManager) {
    val dressing = Dressing(maze)
    private val marks = maze.marks.indices.map { "mark$it.png" }
    private val stencils = dressing.stencils.indices.map { "stencil$it.png" }
    val glb: ByteBuffer = MazeMesh.build(maze, dressing, marks, stencils)
    val images: Map<String, ByteBuffer> = TEXTURES.associateWith { Stage.read(assets, "textures/$it") } +
        marks.withIndex().associate { (i, n) -> n to Decals.paint(Decals.markText(i, marks.size), true, i + 1) } +
        stencils.withIndex().associate { (i, n) -> n to Decals.paint(dressing.stencils[i].lines, false, i + 50) }
    val models: Map<Prop, ByteBuffer> = dressing.items.map { it.prop }.plus(Prop.FIXTURE).distinct().associateWith { Stage.read(assets, "models/${it.file}.glb") }
    companion object { private val TEXTURES = listOf("wall_a", "wall_b", "wall_hall", "tile", "floor", "ceiling").flatMap { listOf("${it}_c.jpg", "${it}_n.jpg") } }
}

/** Picture quality chosen in the settings. */
enum class Detail(val hint: String, val minScale: Float, val maxScale: Float, val lights: Int, val see: Float) {
    LOW("Softest picture, no shadows", .40f, .60f, 3, 20f), MEDIUM("One shadow, softer picture", .55f, .80f, 4, 27f),
    HIGH("Full shadows and corner shading", .70f, 1f, 6, 34f), ULTRA("Sharpest, for flagship phones", 1f, 1f, 6, 44f)
}

/** Filament scene, on OpenGL ES. Call from the UI thread only. */
class Stage(private val view: SurfaceView, private val assets: AssetManager) {
    companion object {
        init { Filament.init(); Gltfio.init() }
        fun read(a: AssetManager, path: String): ByteBuffer = a.open(path).use { s -> val b = s.readBytes(); ByteBuffer.allocateDirect(b.size).order(ByteOrder.nativeOrder()).apply { put(b); flip() } }
        private const val CEILING_LIGHTS = 6; private const val LAMP_LIGHTS = 3; private const val SCREEN_LIGHTS = 2
    }

    val engine: Engine = Engine.Builder().backend(Engine.Backend.OPENGL).build()
    private val renderer = engine.createRenderer()
    private val scene = engine.createScene()
    private val fview = engine.createView()
    private val camera = engine.createCamera(engine.entityManager.create())
    private val materials = UbershaderProvider(engine)
    private val loader = AssetLoader(engine, materials, EntityManager.get())
    private val resources = ResourceLoader(engine, true)
    private val tm = engine.transformManager; private val lm = engine.lightManager
    private var swap: SwapChain? = null
    private val ui = UiHelper(UiHelper.ContextErrorPolicy.DONT_CHECK)
    private val display = DisplayHelper(view.context)
    private var width = 1; private var height = 1
    private var grading: ColorGrading? = null
    private val ambient: IndirectLight; private val cube: Texture

    private class Placed(val inst: FilamentInstance, val x: Float, val z: Float) { var shown = false }
    private class Tube(val f: Fixture, val mats: List<MaterialInstance>) { var level = 1f }
    private class Screen(val item: Item, val glass: MaterialInstance?, val led: MaterialInstance?, val phase: Float) { var level = 0f }
    private class Lamp(val item: Item, val glow: List<MaterialInstance>, val phase: Float) { var level = 1f }
    private class Actor(val asset: FilamentAsset) { val inst: FilamentInstance = asset.instance; val anim: Animator = inst.animator; val clips = (0 until anim.animationCount).associateBy { anim.getAnimationName(it) }; var clip = ""; var prev = ""; var t = 0f; var prevT = 0f; var fade = 1f; var shown = false }

    private val levelAssets = ArrayList<FilamentAsset>(); private val placed = ArrayList<Placed>()
    private val tubes = ArrayList<Tube>(); private val screens = ArrayList<Screen>(); private val lamps = ArrayList<Lamp>()
    private val leaves = ArrayList<Pair<DoorState, IntArray>>()
    private val markMats = ArrayList<MaterialInstance?>()
    private val player: Actor; private val ghost: Actor

    private val ceilingLights = IntArray(CEILING_LIGHTS) { light(LightManager.Type.POINT, 1f, .92f, .66f, 11f) }
    private val lampLights = IntArray(LAMP_LIGHTS) { light(LightManager.Type.SPOT, 1f, .74f, .42f, 14f, shadows = it == 0) }
    private val screenLights = IntArray(SCREEN_LIGHTS) { light(LightManager.Type.POINT, .35f, .55f, 1f, 3.6f) }
    private val exitLight = light(LightManager.Type.POINT, .25f, 1f, .42f, 7f)
    private val key = light(LightManager.Type.SPOT, 1f, .94f, .72f, 7f, shadows = true)
    private var keyFor: Tube? = null; private var keyLevel = 0f

    private var clock = 0f; private var brownout = 0f; private var nextBrownout = 14f; private var cullTimer = 0f
    var onFlicker: ((x: Float, y: Float, z: Float) -> Unit)? = null
    var ready = false; private set
    private var loading: FilamentAsset? = null; private var onLoaded: (() -> Unit)? = null
    /** Fixed camera for screenshots: x, y, z, then the point it looks at. */
    var eye: FloatArray? = null
    private var behind: Fence? = null
    /** Pictures still to be paced after a change of settings, which may need new shaders. */
    private var pace = 0
    var drawn = 0
    private var detail = Detail.HIGH; private var warming = false
    /** The three closest tubes, for the sound engine. */
    val hums = Array(3) { net.mypapit.yellowroom.audio.Hum() }
    var targetRate = 60f; set(v) { field = v; rateHint() }
    private fun rateHint() { if (android.os.Build.VERSION.SDK_INT >= 30 && view.holder.surface.isValid) runCatching { view.holder.surface.setFrameRate(targetRate, Surface.FRAME_RATE_COMPATIBILITY_DEFAULT) }; renderer.setDisplayInfo(Renderer.DisplayInfo().apply { refreshRate = targetRate }) }

    init {
        fview.scene = scene; fview.camera = camera; camera.setExposure(1f)
        cube = Texture.Builder().width(8).height(8).levels(1).sampler(Texture.Sampler.SAMPLER_CUBEMAP).format(Texture.InternalFormat.RGBA8).build(engine)
        val px = ByteBuffer.allocateDirect(8 * 8 * 4 * 6)
        for (f in 0 until 6) for (yy in 0 until 8) for (xx in 0 until 8) {       // dim room: pale ceiling, dark floor, a bright strip where a tube would be
            val v = when (f) { 2 -> if (xx in 3..4) 210 else 74; 3 -> 16; else -> 20 + (7 - yy) * 7 }
            px.put(v.toByte()).put((v * .92f).toInt().toByte()).put((v * .66f).toInt().toByte()).put(-1)
        }
        px.flip()
        cube.setImage(engine, 0, 0, 0, 0, 8, 8, 6, Texture.PixelBufferDescriptor(px, Texture.Format.RGBA, Texture.Type.UBYTE))
        ambient = IndirectLight.Builder().reflections(cube).irradiance(2, floatArrayOf(.50f, .44f, .29f, .06f, .055f, .04f, 0f, 0f, 0f, 0f, 0f, 0f)).intensity(.55f).build(engine)
        scene.indirectLight = ambient
        look(0xFFFFFF, 1f); quality(Detail.HIGH, true)
        player = Actor(load(read(assets, "models/worker.glb"))); ghost = Actor(load(read(assets, "models/pocong.glb")))
        ui.renderCallback = object : UiHelper.RendererCallback {
            override fun onNativeWindowChanged(s: Surface) { swap?.let(engine::destroySwapChain); swap = engine.createSwapChain(s, ui.swapChainFlags); display.attach(renderer, view.display); rateHint() }
            override fun onDetachedFromSurface() { display.detach(); swap?.let { engine.destroySwapChain(it); engine.flushAndWait(); swap = null } }
            override fun onResized(w: Int, h: Int) { width = w; height = h; fview.viewport = Viewport(0, 0, w, h); project() }
        }
        ui.attachTo(view)
    }

    private fun project() = camera.setProjection(52.0, width.toDouble() / height, .06, 80.0, Camera.Fov.VERTICAL)

    fun quality(d: Detail, glow: Boolean) { pace = 60;
        detail = d; cullTimer = 0f; val high = d >= Detail.HIGH
        fview.bloomOptions = View.BloomOptions().apply {
            enabled = glow; strength = .30f; levels = if (d == Detail.LOW) 5 else 6; threshold = true; highlight = 600f; quality = if (high) View.QualityLevel.HIGH else View.QualityLevel.LOW
            lensFlare = d != Detail.LOW; starburst = true; ghostCount = 5; ghostSpacing = .52f; ghostThreshold = 6f; haloThickness = .08f; haloRadius = .38f; haloThreshold = 5f; chromaticAberration = .006f
        }
        fview.ambientOcclusionOptions = View.AmbientOcclusionOptions().apply { enabled = high; radius = .35f; power = 1.2f; intensity = 1.1f; resolution = .5f; quality = if (d == Detail.ULTRA) View.QualityLevel.HIGH else View.QualityLevel.LOW }
        fview.dynamicResolutionOptions = View.DynamicResolutionOptions().apply { enabled = d != Detail.ULTRA; homogeneousScaling = true; minScale = d.minScale; maxScale = d.maxScale; quality = View.QualityLevel.MEDIUM }
        fview.multiSampleAntiAliasingOptions = View.MultiSampleAntiAliasingOptions().apply { enabled = d == Detail.ULTRA; sampleCount = 4 }
        fview.antiAliasing = View.AntiAliasing.FXAA; fview.dithering = View.Dithering.TEMPORAL
        fview.setShadowingEnabled(d != Detail.LOW); fview.setShadowType(if (high) View.ShadowType.DPCF else View.ShadowType.PCF)
        lm.setShadowCaster(lm.getInstance(lampLights[0]), high)
    }
    /** Draws everything once behind the loading screen, so that no shader has to compile in the middle of a chase. */
    fun warmUp(on: Boolean) { warming = on; cullTimer = 0f; fview.setFrustumCullingEnabled(!on) }

    /** Colour and haze of a maze; later mazes are darker and closer. */
    private fun look(tint: Int, gloom: Float) {
        val g = 1f - (1f - gloom)
        fview.fogOptions = View.FogOptions().apply { enabled = true; distance = 1.5f; density = .050f / g; maximumOpacity = .97f; heightFalloff = 0f; color = floatArrayOf(.105f * g, .088f * g, .046f * g); inScatteringSize = -1f; cutOffDistance = 90f }
        fview.vignetteOptions = View.VignetteOptions().apply { enabled = true; midPoint = .42f; roundness = .4f; feather = .75f }
        val old = grading
        grading = ColorGrading.Builder().quality(ColorGrading.QualityLevel.MEDIUM).toneMapper(ToneMapper.ACESLegacy()).exposure(.35f).contrast(1.08f).saturation(.90f)
            .shadowsMidtonesHighlights(floatArrayOf(.94f, 1f, .90f, 0f), floatArrayOf(1f, 1f, .97f, 0f), floatArrayOf(1.02f, 1f, .95f, 0f), floatArrayOf(0f, .33f, .55f, 1f)).build(engine)
        fview.colorGrading = grading; old?.let(engine::destroyColorGrading)
        renderer.clearOptions = Renderer.ClearOptions().apply { clear = true; clearColor = doubleArrayOf(.02, .017, .01, 1.0) }
    }

    private fun light(type: LightManager.Type, r: Float, g: Float, b: Float, reach: Float, shadows: Boolean = false): Int {
        val e = EntityManager.get().create()
        LightManager.Builder(type).color(r, g, b).intensityCandela(0f).falloff(reach).position(0f, -50f, 0f).direction(0f, -1f, 0f).spotLightCone(.35f, .95f).castShadows(shadows)
            .shadowOptions(LightManager.ShadowOptions().apply { mapSize = 1024; constantBias = .01f; normalBias = 1.0f; shadowFar = 0f }).build(engine, e)
        scene.addEntity(e); return e
    }

    private fun load(b: ByteBuffer): FilamentAsset {
        val a = checkNotNull(loader.createAsset(b)) { "Cannot read model" }; resources.loadResources(a); a.releaseSourceData(); return a
    }

    fun load(level: LevelData, done: () -> Unit) {
        unload(); ready = false
        look(level.maze.spec.tint, 1f - (level.maze.spec.number - 1) * .045f)
        val world = checkNotNull(loader.createAsset(level.glb)); levelAssets += world
        level.images.forEach { (n, b) -> b.rewind(); resources.addResourceData(n, b) }
        val rm = engine.renderableManager
        val names = world.renderableEntities.associateBy { world.getName(it) }
        val first = names.size - level.maze.marks.size
        for (i in level.maze.marks.indices) markMats += names["part${first + i}"]?.let { rm.getMaterialInstanceAt(rm.getInstance(it), 0) }
        for ((prop, bytes) in level.models) {
            val at = if (prop == Prop.FIXTURE) level.dressing.fixtures.map { Item(prop, it.x, it.y, it.z, it.yaw) } else level.dressing.items.filter { it.prop == prop }
            if (at.isEmpty()) continue
            val arr = arrayOfNulls<FilamentInstance>(at.size); bytes.rewind()
            val a = checkNotNull(loader.createInstancedAsset(bytes, arr)) { "Cannot read ${prop.file}" }; levelAssets += a; resources.loadResources(a)
            at.forEachIndexed { i, it ->
                val inst = arr[i]!!; tm.setTransform(tm.getInstance(inst.root), matrix(it.x, it.y, it.z, it.yaw, it.scale)); placed += Placed(inst, it.x, it.z)
                fun mat(n: String) = inst.materialInstances.filter { m -> m.name.startsWith(n) }
                when (prop) {
                    Prop.FIXTURE -> tubes += Tube(level.dressing.fixtures[i], mat("MAT_TUBE"))
                    Prop.LAMP -> lamps += Lamp(it, mat("LampBulb") + mat("LampInner"), i * 7.3f)
                    Prop.CRT_DESK, Prop.CRT_BSOD, Prop.CRT_TERM -> screens += Screen(it, mat("Screen").firstOrNull(), mat("Led").firstOrNull(), i * 3.1f + it.x)
                    Prop.OFFICE_DOOR, Prop.EXIT_DOOR -> { mat("MAT_EXITGLOW").forEach { m -> m.setParameter("emissiveStrength", 3f) } }
                    else -> {}
                }
            }
        }
        loading = world; onLoaded = done; resources.asyncBeginLoad(world)
    }

    /** Connects door models to the running game, matched by position. */
    fun bind(g: Game) {
        leaves.clear()
        g.doors.forEach { d -> placed.filter { it.x == d.door.x && it.z == d.door.z }.forEach { p -> val e = p.inst.entities.filter { p.inst.asset.getName(it) == "Leaf" }.toIntArray(); if (e.isNotEmpty()) leaves += d to e } }
    }

    private fun unload() {
        if (loading != null) { resources.asyncCancelLoad(); loading = null }
        placed.forEach { scene.removeEntities(it.inst.entities) }; placed.clear(); tubes.clear(); screens.clear(); lamps.clear(); leaves.clear(); markMats.clear(); keyFor = null
        levelAssets.forEach { scene.removeEntities(it.entities); loader.destroyAsset(it) }; levelAssets.clear(); resources.evictResourceData()
    }

    private fun matrix(x: Float, y: Float, z: Float, yaw: Float, s: Float = 1f): FloatArray { val c = cos(yaw) * s; val n = sin(yaw) * s; return floatArrayOf(c, 0f, -n, 0f, 0f, s, 0f, 0f, n, 0f, c, 0f, x, y, z, 1f) }

    private fun show(a: Actor, on: Boolean) { if (a.shown == on) return; a.shown = on; if (on) scene.addEntities(a.inst.entities) else scene.removeEntities(a.inst.entities) }
    private fun animate(a: Actor, clip: String, dt: Float, rate: Float, at: Float? = null) {
        val name = if (clip in a.clips) clip else a.clips.keys.first()
        if (name != a.clip) { a.prev = a.clip; a.prevT = a.t; a.clip = name; a.fade = if (a.prev.isEmpty()) 1f else 0f; if (at == null) a.t = 0f }
        val i = a.clips.getValue(name); val len = a.anim.getAnimationDuration(i)
        a.t = if (at != null) at * len else if (name == "Lunge") min(a.t + dt, len) else (a.t + dt * rate) % len
        a.anim.applyAnimation(i, a.t); a.fade = min(1f, a.fade + dt * 6)
        if (a.fade < 1f) a.clips[a.prev]?.let { a.anim.applyCrossFade(it, a.prevT, a.fade) }
        a.anim.updateBoneMatrices()
    }

    fun frame(now: Long, dt: Float, g: Game?) {
        loading?.let { w ->
            resources.asyncUpdateLoad()
            if (resources.asyncGetLoadProgress() >= 1f) { loading = null; w.releaseSourceData(); scene.addEntities(w.entities); ready = true; cullTimer = 0f; onLoaded?.invoke(); onLoaded = null }
        }
        // While shaders are still being compiled, wait for each picture without holding up the main thread.
        behind?.let { if (it.wait(Fence.Mode.DONT_FLUSH, 0) == Fence.FenceStatus.TIMEOUT_EXPIRED) return; engine.destroyFence(it); behind = null }
        if (g != null && ready) update(dt, g)
        val s = swap ?: return
        if (ui.isReadyToRender && renderer.beginFrame(s, now)) { drawn++; renderer.render(fview); renderer.endFrame(); if (warming || !ready || pace > 0) { pace--; behind = engine.createFence(); engine.flush() } }
    }

    private fun update(dt: Float, g: Game) {
        clock += dt
        cullTimer -= dt
        if (cullTimer <= 0f) { cullTimer = .2f; placed.forEach { p -> val on = warming || Maze.dist(p.x, p.z, g.x, g.z) < detail.see; if (on != p.shown) { p.shown = on; if (on) scene.addEntities(p.inst.entities) else scene.removeEntities(p.inst.entities) } } }
        val caught = g.mode == Mode.CAUGHT
        show(player, !caught && (eye == null || eye!!.size > 6)); show(ghost, g.pocong.active || warming)
        tm.setTransform(tm.getInstance(player.asset.root), matrix(g.x, 0f, g.z, g.bodyYaw + PI.toFloat()))
        when (g.gait) { Gait.IDLE -> animate(player, "Idle", dt, 1f); Gait.WALK -> animate(player, "Walk", dt, max(.5f, g.speed / Game.WALK) * 1.15f); Gait.RUN -> animate(player, "Run", dt, g.speed / Game.RUN) }
        if (g.pocong.active || warming) {
            tm.setTransform(tm.getInstance(ghost.asset.root), matrix(g.pocong.x, 0f, g.pocong.z, g.pocong.yaw))
            if (caught) animate(ghost, "Lunge", dt, 1f) else animate(ghost, "Hop", dt, 1f, g.pocong.hop)
        }
        leaves.forEach { (d, e) -> e.forEach { tm.setTransform(tm.getInstance(it), matrix(-.59f, 0f, 0f, -d.open * 1.45f)) } }
        markMats.forEachIndexed { i, m -> if (g.found[i]) m?.setParameter("baseColorFactor", .28f, .25f, .20f, 1f) }
        lights(dt, g)
        val e = eye
        if (e != null) camera.lookAt(e[0].toDouble(), e[1].toDouble(), e[2].toDouble(), e[3].toDouble(), e[4].toDouble(), e[5].toDouble(), 0.0, 1.0, 0.0)
        else camera.lookAt(g.cam[0].toDouble(), g.cam[1].toDouble(), g.cam[2].toDouble(), g.look[0].toDouble(), g.look[1].toDouble(), g.look[2].toDouble(), sin(clock * 1.1) * .0025, 1.0, 0.0)
    }

    private fun lights(dt: Float, g: Game) {
        nextBrownout -= dt
        if (nextBrownout <= 0f) { brownout = .6f + .4f * Math.random().toFloat(); nextBrownout = 16f + 22f * Math.random().toFloat() }
        brownout = max(0f, brownout - dt * 1.1f)
        val fear = if (g.pocong.active) ((15f - g.threat) / 15f).coerceIn(0f, 1f) else 0f
        val near = tubes.filter { abs(it.f.x - g.x) < detail.see && abs(it.f.z - g.z) < detail.see }.sortedBy { hypot(it.f.x - g.x, it.f.z - g.z) }
        near.forEachIndexed { i, t ->
            val f = t.f; val s = clock + f.phase; val before = t.level
            var v = when {
                f.dead -> if (sin(s * 1.7f) * sin(s * .61f) > .93f && sin(s * 53f) > 0f) .55f else .015f
                f.sick -> if (sin(s * 2.3f) + sin(s * 3.7f) + sin(s * .7f) > 1.1f) (if (sin(s * 47f) > -.1f) .95f else .12f) else .88f
                else -> .96f + .04f * sin(s * 13f)
            }
            v *= 1f - brownout * (.55f + .45f * abs(sin(s * 41f)))
            v *= 1f - fear * .75f * (if (sin(s * 27f) + sin(s * 11f) > .4f) 1f else .35f)
            t.level = v
            t.mats.forEach { it.setParameter("emissiveFactor", v * 3.6f, v * 3.5f, v * 2.5f) }
            if (i < 3) hums[i].let { h -> h.x = f.x; h.z = f.z; h.level = v; h.sick = f.sick || f.dead; h.on = true }
            if (i < detail.lights) {
                // Fade the furthest ones so that swapping lights never pops.
                val fade = if (near.size > detail.lights) { val d = hypot(f.x - g.x, f.z - g.z); val out = near[detail.lights].let { hypot(it.f.x - g.x, it.f.z - g.z) }; ((out - d) / 2.5f).coerceIn(0f, 1f) } else 1f
                set(ceilingLights[i], f.x, f.y - .28f, f.z, v * 4.0f * fade * if (f.y > 4f) 1.7f else 1f)
                if (i < 3 && abs(v - before) > .45f) onFlicker?.invoke(f.x, f.y, f.z)
            }
        }
        for (i in min(near.size, detail.lights) until CEILING_LIGHTS) off(ceilingLights[i])
        for (i in near.size until 3) hums[i].on = false
        // One overhead spot casts soft body shadows from the closest working tube; it dips to zero before moving on.
        val want = near.firstOrNull { !it.f.dead }
        if (want !== keyFor) { keyLevel -= dt * 4; if (keyLevel <= 0f) { keyLevel = 0f; keyFor = want } } else keyLevel = min(1f, keyLevel + dt * 4)
        keyFor?.let { k -> val i = lm.getInstance(key); lm.setPosition(i, k.f.x, k.f.y - .2f, k.f.z); lm.setSpotLightCone(i, .5f, 1.15f); lm.setIntensityCandela(i, k.level * keyLevel * 5f) } ?: off(key)

        val lit = lamps.sortedBy { hypot(it.item.x - g.x, it.item.z - g.z) }
        lit.forEachIndexed { i, l ->
            val s = clock + l.phase; l.level = (if (sin(s * 1.3f) * sin(s * .37f) > .80f) (if (sin(s * 61f) > 0f) .25f else 1f) else 1f) * (1f - brownout * .5f)
            if (hypot(l.item.x - g.x, l.item.z - g.z) > detail.see) return@forEachIndexed
            l.glow.forEachIndexed { k, m -> val v = l.level * if (k == 0) 1f else .8f; m.setParameter("emissiveFactor", v, v * .76f, v * .42f); m.setParameter("emissiveStrength", if (m.name.startsWith("LampBulb")) 260f else 12f) }
            if (i < LAMP_LIGHTS) {
                val n = lm.getInstance(lampLights[i]); val sy = sin(l.item.yaw); val cy = cos(l.item.yaw); val up = sin(.42f); val fw = cos(.42f)
                lm.setPosition(n, l.item.x + sy * .10f, .17f, l.item.z + cy * .10f); lm.setDirection(n, sy * fw, up, cy * fw); lm.setSpotLightCone(n, .30f, .92f); lm.setIntensityCandela(n, l.level * 13f)
            }
        }
        for (i in lit.size until LAMP_LIGHTS) off(lampLights[i])

        val on = screens.sortedBy { hypot(it.item.x - g.x, it.item.z - g.z) }
        on.forEachIndexed { i, c ->
            val s = clock + c.phase
            val roll = .86f + .14f * sin(s * 46f)                                           // refresh shimmer
            val drop = if (sin(s * .9f) * sin(s * 2.1f) > .86f) (if (sin(s * 67f) > .1f) 1.5f else .08f) else 1f
            c.level = roll * drop; val v = c.level * 1.9f
            c.glass?.setParameter("emissiveFactor", v, v, v)
            if (i < SCREEN_LIGHTS) {
                val sy = sin(c.item.yaw); val cy = cos(c.item.yaw); val n = screenLights[i]; val k = lm.getInstance(n)
                when (c.item.prop) { Prop.CRT_BSOD -> lm.setColor(k, .10f, .16f, 1f); Prop.CRT_TERM -> lm.setColor(k, .2f, 1f, .35f); else -> lm.setColor(k, .35f, .8f, .8f) }
                set(n, c.item.x + sy * .42f, c.item.y + .3f, c.item.z + cy * .42f, c.level * if (c.item.prop == Prop.CRT_TERM) .5f else 1.1f)
            }
        }
        for (i in on.size until SCREEN_LIGHTS) off(screenLights[i])
        val e = g.exit.door; set(exitLight, e.x - e.dir.dx * .6f, 2.55f, e.z - e.dir.dz * .6f, (if (g.exitUnlocked) 3.4f else 1.1f) * (.9f + .1f * sin(clock * 9f)))
        if (g.mode == Mode.CAUGHT) { val q = g.pocong; val k = lm.getInstance(lampLights[0]); lm.setPosition(k, q.x + sin(q.yaw) * 1.15f, .95f, q.z + cos(q.yaw) * 1.15f); lm.setDirection(k, -sin(q.yaw) * .8f, .6f, -cos(q.yaw) * .8f); lm.setIntensityCandela(k, if (sin(clock * 60) > -.2f) 8f else 1.5f) }
    }
    private fun set(e: Int, x: Float, y: Float, z: Float, cd: Float) { val i = lm.getInstance(e); lm.setPosition(i, x, y, z); lm.setIntensityCandela(i, cd) }
    private fun off(e: Int) = lm.setIntensityCandela(lm.getInstance(e), 0f)

    fun destroy() {
        ui.detach(); unload(); show(player, false); show(ghost, false); loader.destroyAsset(player.asset); loader.destroyAsset(ghost.asset)
        (ceilingLights + lampLights + screenLights + intArrayOf(exitLight, key)).forEach { scene.removeEntities(intArrayOf(it)); engine.destroyEntity(it) }
        resources.destroy(); loader.destroy(); materials.destroyMaterials(); materials.destroy(); engine.destroyIndirectLight(ambient); engine.destroyTexture(cube); grading?.let(engine::destroyColorGrading)
        engine.destroyRenderer(renderer); engine.destroyView(fview); engine.destroyScene(scene); engine.destroyCameraComponent(camera.entity); engine.destroy()
    }
}
