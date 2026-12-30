package com.sasha.neoncity

import android.content.Context
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import androidx.compose.ui.graphics.Color
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

class GameSurfaceView(context: Context, state: GameState) : GLSurfaceView(context) {
    init {
        setEGLContextClientVersion(2)
        setEGLConfigChooser(8, 8, 8, 8, 16, 0)
        preserveEGLContextOnPause = true
        setRenderer(GameRenderer(state))
        renderMode = GLSurfaceView.RENDERMODE_CONTINUOUSLY
    }
}

private class GameRenderer(private val state: GameState) : GLSurfaceView.Renderer {
    private var program = 0
    private var aPos = 0
    private var aNormal = 0
    private var uModel = 0
    private var uViewProj = 0
    private var uColor = 0
    private var uCamPos = 0
    private var uFogColor = 0
    private var uUnlit = 0

    private val cubeBuffer: FloatBuffer = makeBuffer(CUBE_DATA)
    private val sphereBuffer: FloatBuffer = makeBuffer(SPHERE_DATA)
    private val sphereVertices: Int = sphereBuffer.capacity() / 6

    private val proj = FloatArray(16)
    private val view = FloatArray(16)
    private val viewProj = FloatArray(16)
    private val model = FloatArray(16)
    private val root = FloatArray(16)
    private val partM = FloatArray(16)

    private var camX = 0f
    private var camZ = 0f
    private var boundBuffer: FloatBuffer? = null

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES20.glClearColor(0.62f, 0.76f, 0.88f, 1f)
        GLES20.glEnable(GLES20.GL_DEPTH_TEST)
        GLES20.glDepthFunc(GLES20.GL_LEQUAL)
        GLES20.glDisable(GLES20.GL_CULL_FACE)
        val vs = compileShader(GLES20.GL_VERTEX_SHADER, VERTEX_SHADER)
        val fs = compileShader(GLES20.GL_FRAGMENT_SHADER, FRAGMENT_SHADER)
        program = GLES20.glCreateProgram()
        GLES20.glAttachShader(program, vs)
        GLES20.glAttachShader(program, fs)
        GLES20.glLinkProgram(program)
        val ok = IntArray(1)
        GLES20.glGetProgramiv(program, GLES20.GL_LINK_STATUS, ok, 0)
        if (ok[0] == 0) {
            val log = GLES20.glGetProgramInfoLog(program)
            throw RuntimeException("GL link error: $log")
        }
        GLES20.glDeleteShader(vs)
        GLES20.glDeleteShader(fs)
        aPos = GLES20.glGetAttribLocation(program, "aPos")
        aNormal = GLES20.glGetAttribLocation(program, "aNormal")
        uModel = GLES20.glGetUniformLocation(program, "uModel")
        uViewProj = GLES20.glGetUniformLocation(program, "uViewProj")
        uColor = GLES20.glGetUniformLocation(program, "uColor")
        uCamPos = GLES20.glGetUniformLocation(program, "uCamPos")
        uFogColor = GLES20.glGetUniformLocation(program, "uFogColor")
        uUnlit = GLES20.glGetUniformLocation(program, "uUnlit")
        boundBuffer = null
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        GLES20.glViewport(0, 0, width, height)
        val ratio = if (height == 0) 1f else width.toFloat() / height.toFloat()
        Matrix.perspectiveM(proj, 0, 62f, ratio, 4f, 6000f)
    }

    override fun onDrawFrame(gl: GL10?) {
        synchronized(state) {
            drawFrame()
        }
    }

    private fun drawFrame() {
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)
        val inCar = state.inCar && state.currentVehicle != null
        val fx = state.camX()
        val fz = state.camY()
        val angle = if (inCar) state.currentVehicle!!.angle else state.playerAngle
        val dist = if (inCar) 430f else 360f
        val dirX = cos(angle)
        val dirZ = sin(angle)
        var t = 1f
        for (i in 1..8) {
            val tt = i / 8f
            val cx = fx - dirX * dist * tt
            val cz = fz - dirZ * dist * tt
            if (state.isBlocked(cx, cz, 30f)) {
                t = ((i - 1) / 8f).coerceAtLeast(0.22f)
                break
            }
        }
        camX = fx - dirX * dist * t
        camZ = fz - dirZ * dist * t
        val camY = 105f + 105f * t
        val lookX = fx + dirX * 120f
        val lookZ = fz + dirZ * 120f
        val lookY = if (inCar) 36f else 46f
        Matrix.setLookAtM(view, 0, camX, camY, camZ, lookX, lookY, lookZ, 0f, 1f, 0f)
        Matrix.multiplyMM(viewProj, 0, proj, 0, view, 0)

        GLES20.glUseProgram(program)
        GLES20.glUniformMatrix4fv(uViewProj, 1, false, viewProj, 0)
        GLES20.glUniform3f(uCamPos, camX, camY, camZ)
        GLES20.glUniform3f(uFogColor, 0.62f, 0.76f, 0.88f)
        GLES20.glEnableVertexAttribArray(aPos)
        GLES20.glEnableVertexAttribArray(aNormal)

        bindCube()
        drawGround()
        drawRoads()
        drawBuildings()
        drawMissionPad()
        drawVehiclesAndPeople()

        GLES20.glEnable(GLES20.GL_BLEND)
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)
        GLES20.glDepthMask(false)
        drawTransparentCubes()
        bindSphere()
        drawTransparentSpheres()
        GLES20.glDepthMask(true)
        GLES20.glDisable(GLES20.GL_BLEND)

        GLES20.glDisableVertexAttribArray(aPos)
        GLES20.glDisableVertexAttribArray(aNormal)
    }

    private fun bindBuffer(buffer: FloatBuffer) {
        if (boundBuffer === buffer) return
        boundBuffer = buffer
        buffer.position(0)
        GLES20.glVertexAttribPointer(aPos, 3, GLES20.GL_FLOAT, false, 24, buffer)
        buffer.position(3)
        GLES20.glVertexAttribPointer(aNormal, 3, GLES20.GL_FLOAT, false, 24, buffer)
    }

    private fun bindCube() = bindBuffer(cubeBuffer)

    private fun drawWorldColor(color: Color, alpha: Float = 1f, unlit: Boolean = false) {
        GLES20.glUniform4f(uColor, color.red, color.green, color.blue, color.alpha * alpha)
        GLES20.glUniform1f(uUnlit, if (unlit) 1f else 0f)
    }

    private fun drawCube(matrix: FloatArray, color: Color, alpha: Float = 1f, unlit: Boolean = false) {
        GLES20.glUniformMatrix4fv(uModel, 1, false, matrix, 0)
        drawWorldColor(color, alpha, unlit)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, 36)
    }

    private fun boxAt(
        x: Float,
        baseY: Float,
        z: Float,
        sx: Float,
        sy: Float,
        sz: Float,
        color: Color,
        yawDeg: Float = 0f,
        unlit: Boolean = false,
        alpha: Float = 1f
    ) {
        Matrix.setIdentityM(model, 0)
        Matrix.translateM(model, 0, x, baseY + sy * 0.5f, z)
        if (yawDeg != 0f) Matrix.rotateM(model, 0, yawDeg, 0f, 1f, 0f)
        Matrix.scaleM(model, 0, sx, sy, sz)
        drawCube(model, color, alpha, unlit)
    }

    private fun part(
        lx: Float,
        ly: Float,
        lz: Float,
        sx: Float,
        sy: Float,
        sz: Float,
        color: Color,
        unlit: Boolean = false,
        alpha: Float = 1f
    ) {
        System.arraycopy(root, 0, partM, 0, 16)
        Matrix.translateM(partM, 0, lx, ly, lz)
        Matrix.scaleM(partM, 0, sx, sy, sz)
        drawCube(partM, color, alpha, unlit)
    }

    private fun drawGround() {
        boxAt(WORLD_W * 0.5f, -6f, WORLD_H * 0.5f, WORLD_W + 2600f, 6f, WORLD_H + 2600f, Color(0xFF3E5B42))
    }

    private fun drawRoads() {
        val sidewalk = Color(0xFF7B858F)
        val asphalt = Color(0xFF30343B)
        val lane = Color(0xFFE8C84F)
        val roadLenX = WORLD_W + 240f
        val roadLenZ = WORLD_H + 240f
        for (i in 0..GRID_X) {
            val x = i * CELL
            boxAt(x, 0f, WORLD_H * 0.5f, (ROAD_HALF + 22f) * 2f, 2.6f, roadLenZ, sidewalk)
            boxAt(x, 0f, WORLD_H * 0.5f, ROAD_HALF * 2f, 3.4f, roadLenZ, asphalt)
        }
        for (j in 0..GRID_Y) {
            val z = j * CELL
            boxAt(WORLD_W * 0.5f, 0f, z, roadLenX, 2.6f, (ROAD_HALF + 22f) * 2f, sidewalk)
            boxAt(WORLD_W * 0.5f, 0f, z, roadLenX, 3.4f, ROAD_HALF * 2f, asphalt)
        }
        for (i in 0..GRID_X) {
            for (j in 0 until GRID_Y) {
                val x = i * CELL
                var z = j * CELL + ROAD_HALF + 60f
                val endZ = (j + 1) * CELL - ROAD_HALF - 60f
                while (z + 55f <= endZ) {
                    if (hypot(x - camX, z - camZ) < 1800f) {
                        boxAt(x, 3.4f, z + 27.5f, 8f, 0.6f, 55f, lane, unlit = true)
                    }
                    z += 110f
                }
            }
        }
        for (j in 0..GRID_Y) {
            for (i in 0 until GRID_X) {
                val z = j * CELL
                var x = i * CELL + ROAD_HALF + 60f
                val endX = (i + 1) * CELL - ROAD_HALF - 60f
                while (x + 55f <= endX) {
                    if (hypot(x - camX, z - camZ) < 1800f) {
                        boxAt(x + 27.5f, 3.4f, z, 55f, 0.6f, 8f, lane, unlit = true)
                    }
                    x += 110f
                }
            }
        }
    }

    private fun drawBuildings() {
        val bandColor = Color(0xFF26333F)
        val roofColor = Color(0xFF46525C)
        for (b in state.buildings) {
            val cx = b.x + b.w * 0.5f
            val cz = b.y + b.h * 0.5f
            if (hypot(cx - camX, cz - camZ) > 2700f) continue
            boxAt(cx, 0f, cz, b.w, b.height, b.h, b.color)
            val bands = (b.height / 60f).toInt().coerceIn(1, 4)
            for (k in 1..bands) {
                val y = b.height * k / (bands + 1) - 4f
                boxAt(cx, y, cz, b.w + 3f, 9f, b.h + 3f, bandColor)
            }
            boxAt(cx, b.height, cz, b.w + 6f, 8f, b.h + 6f, roofColor)
        }
    }

    private fun missionColor(): Color = if (state.missionRequiresCar) Color(0xFFFFB300) else Color(0xFF32E676)

    private fun drawMissionPad() {
        val marker = missionColor()
        val pulse = 0.75f + 0.25f * sin(state.gameTime * 4f)
        boxAt(state.missionX, 3.4f, state.missionY, 120f, 4f, 120f, marker, unlit = true, alpha = 0.95f)
        boxAt(state.missionX, 7.4f, state.missionY, 70f * pulse, 3f, 70f * pulse, Color(0xFFB9FFD0), unlit = true)
    }

    private fun drawVehiclesAndPeople() {
        for (v in state.vehicles) {
            if (hypot(v.x - camX, v.y - camZ) > 2600f) continue
            drawVehicle(v, state.inCar && state.currentVehicle === v)
        }
        for (p in state.peds) {
            if (hypot(p.x - camX, p.y - camZ) > 1800f) continue
            val ang = atan2(p.vy, p.vx) * 180f / PI.toFloat()
            drawHuman(p.x, p.y, p.color, -ang, false)
        }
        if (!state.inCar) {
            val ang = state.playerAngle * 180f / PI.toFloat()
            drawHuman(state.playerX, state.playerY, Color(0xFF37C8FF), -ang, true)
        }
    }

    private fun drawVehicle(v: Vehicle, isPlayer: Boolean) {
        Matrix.setIdentityM(root, 0)
        Matrix.translateM(root, 0, v.x, 3.4f, v.y)
        Matrix.rotateM(root, 0, -(v.angle * 180f / PI.toFloat()), 0f, 1f, 0f)
        val dark = Color(0xFF14171C)
        val glass = Color(0xFF22384D)
        val body = if (v.flash > 0f) Color(0xFFFFFFFF) else v.color
        val wheelXs = floatArrayOf(-24f, 24f)
        val wheelZs = floatArrayOf(-21f, 21f)
        for (wx in wheelXs) {
            for (wz in wheelZs) {
                part(wx, 9f, wz, 18f, 18f, 8f, dark)
            }
        }
        part(0f, 23f, 0f, 78f, 18f, 38f, body)
        part(-4f, 39f, 0f, 40f, 16f, 32f, glass)
        part(-4f, 47f, 0f, 36f, 3f, 30f, body)
        part(39f, 17f, 0f, 5f, 10f, 38f, dark)
        part(-39f, 17f, 0f, 5f, 10f, 38f, dark)
        part(41f, 24f, 13f, 3f, 6f, 8f, Color(0xFFFFF9C4), unlit = true)
        part(41f, 24f, -13f, 3f, 6f, 8f, Color(0xFFFFF9C4), unlit = true)
        part(-41f, 24f, 13f, 3f, 6f, 8f, Color(0xFFFF5252), unlit = true)
        part(-41f, 24f, -13f, 3f, 6f, 8f, Color(0xFFFF5252), unlit = true)
        if (v.police) {
            val on = ((state.gameTime * 7f + v.x * 0.02f).toInt() % 2 == 0)
            part(0f, 51f, 0f, 16f, 4f, 26f, Color(0xFFECEFF1), unlit = true)
            part(0f, 54f, 8f, 12f, 5f, 10f, if (on) Color(0xFFFF1744) else Color(0xFF5A1A22), unlit = true)
            part(0f, 54f, -8f, 12f, 5f, 10f, if (!on) Color(0xFF2979FF) else Color(0xFF1A2A5A), unlit = true)
        }
        if (isPlayer) {
            part(0f, 64f, 0f, 8f, 10f, 8f, Color(0xFF37C8FF), unlit = true)
        }
    }

    private fun drawHuman(x: Float, z: Float, color: Color, yawDeg: Float, isPlayer: Boolean) {
        Matrix.setIdentityM(root, 0)
        Matrix.translateM(root, 0, x, 3.4f, z)
        Matrix.rotateM(root, 0, yawDeg, 0f, 1f, 0f)
        val skin = Color(0xFFF1C27D)
        val pants = Color(0xFF263238)
        part(0f, 11f, 4f, 8f, 22f, 7f, pants)
        part(0f, 11f, -4f, 8f, 22f, 7f, pants)
        part(0f, 34f, 0f, 12f, 24f, 20f, color)
        part(0f, 34f, 12f, 7f, 20f, 6f, color)
        part(0f, 34f, -12f, 7f, 20f, 6f, color)
        part(0f, 50f, 0f, 11f, 11f, 11f, skin)
        if (isPlayer) {
            part(0f, 57f, 0f, 9f, 4f, 9f, Color(0xFF37C8FF), unlit = true)
        }
    }

    private fun drawTransparentCubes() {
        val marker = missionColor()
        val pulse = 0.7f + 0.3f * sin(state.gameTime * 4f)
        boxAt(
            state.missionX,
            8f,
            state.missionY,
            52f,
            520f,
            52f,
            marker,
            unlit = true,
            alpha = 0.16f + 0.08f * pulse
        )
        for (s in state.sparks) {
            val a = (s.life * 2f).coerceIn(0f, 1f)
            boxAt(s.x, 20f, s.y, s.size * 1.6f, s.size * 1.6f, s.size * 1.6f, s.color, unlit = true, alpha = a)
        }
    }

    private fun bindSphere() = bindBuffer(sphereBuffer)

    private fun drawTransparentSpheres() {
        for (p in state.projectiles) {
            drawSphere(p.x, 42f, p.y, 11f, Color(0xFFFFB300), 0.35f)
            drawSphere(p.x, 42f, p.y, 5.5f, Color(0xFFFFF59D), 1f)
        }
        for (e in state.explosions) {
            val t = (e.age / e.maxAge).coerceIn(0f, 1f)
            val alpha = (1f - t).coerceIn(0f, 1f)
            val r = 25f + 170f * t
            drawSphere(e.x, 32f, e.y, r, Color(0xFFFF7043), 0.42f * alpha)
            drawSphere(e.x, 32f, e.y, r * 0.68f, Color(0xFFFFB300), 0.65f * alpha)
            drawSphere(e.x, 32f, e.y, r * 0.34f, Color(0xFFFFF59D), 0.85f * alpha)
        }
    }

    private fun drawSphere(x: Float, y: Float, z: Float, radius: Float, color: Color, alpha: Float) {
        Matrix.setIdentityM(model, 0)
        Matrix.translateM(model, 0, x, y, z)
        Matrix.scaleM(model, 0, radius, radius, radius)
        GLES20.glUniformMatrix4fv(uModel, 1, false, model, 0)
        drawWorldColor(color, alpha, true)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, sphereVertices)
    }

    private fun compileShader(type: Int, source: String): Int {
        val shader = GLES20.glCreateShader(type)
        GLES20.glShaderSource(shader, source)
        GLES20.glCompileShader(shader)
        val ok = IntArray(1)
        GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, ok, 0)
        if (ok[0] == 0) {
            val log = GLES20.glGetShaderInfoLog(shader)
            GLES20.glDeleteShader(shader)
            throw RuntimeException("GL shader error: $log")
        }
        return shader
    }
}

private fun makeBuffer(data: FloatArray): FloatBuffer {
    val bb = ByteBuffer.allocateDirect(data.size * 4).order(ByteOrder.nativeOrder())
    val fb = bb.asFloatBuffer()
    fb.put(data)
    fb.position(0)
    return fb
}

private fun buildCubeData(): FloatArray {
    val v = ArrayList<Float>(216)
    val p = arrayOf(
        floatArrayOf(-0.5f, -0.5f, -0.5f),
        floatArrayOf(0.5f, -0.5f, -0.5f),
        floatArrayOf(0.5f, 0.5f, -0.5f),
        floatArrayOf(-0.5f, 0.5f, -0.5f),
        floatArrayOf(-0.5f, -0.5f, 0.5f),
        floatArrayOf(0.5f, -0.5f, 0.5f),
        floatArrayOf(0.5f, 0.5f, 0.5f),
        floatArrayOf(-0.5f, 0.5f, 0.5f)
    )
    fun vertex(index: Int, nx: Float, ny: Float, nz: Float) {
        val q = p[index]
        v.add(q[0])
        v.add(q[1])
        v.add(q[2])
        v.add(nx)
        v.add(ny)
        v.add(nz)
    }
    fun quad(a: Int, b: Int, c: Int, d: Int, nx: Float, ny: Float, nz: Float) {
        vertex(a, nx, ny, nz)
        vertex(b, nx, ny, nz)
        vertex(c, nx, ny, nz)
        vertex(a, nx, ny, nz)
        vertex(c, nx, ny, nz)
        vertex(d, nx, ny, nz)
    }
    quad(5, 6, 7, 4, 0f, 0f, 1f)
    quad(1, 0, 3, 2, 0f, 0f, -1f)
    quad(1, 2, 6, 5, 1f, 0f, 0f)
    quad(4, 7, 3, 0, -1f, 0f, 0f)
    quad(3, 7, 6, 2, 0f, 1f, 0f)
    quad(0, 4, 5, 1, 0f, -1f, 0f)
    return v.toFloatArray()
}

private fun buildSphereData(): FloatArray {
    val stacks = 8
    val slices = 14
    val out = ArrayList<Float>(stacks * slices * 36)
    fun put(phi: Double, theta: Double) {
        val x = (sin(phi) * cos(theta)).toFloat()
        val y = cos(phi).toFloat()
        val z = (sin(phi) * sin(theta)).toFloat()
        out.add(x)
        out.add(y)
        out.add(z)
        out.add(x)
        out.add(y)
        out.add(z)
    }
    for (i in 0 until stacks) {
        val phi0 = PI * i / stacks
        val phi1 = PI * (i + 1) / stacks
        for (j in 0 until slices) {
            val th0 = 2.0 * PI * j / slices
            val th1 = 2.0 * PI * (j + 1) / slices
            put(phi0, th0)
            put(phi1, th0)
            put(phi1, th1)
            put(phi0, th0)
            put(phi1, th1)
            put(phi0, th1)
        }
    }
    return out.toFloatArray()
}

private val CUBE_DATA: FloatArray = buildCubeData()
private val SPHERE_DATA: FloatArray = buildSphereData()

private val VERTEX_SHADER = """
    uniform mat4 uModel;
    uniform mat4 uViewProj;
    attribute vec3 aPos;
    attribute vec3 aNormal;
    varying vec3 vNormal;
    varying vec3 vWorld;
    void main() {
        vec4 world = uModel * vec4(aPos, 1.0);
        vWorld = world.xyz;
        vNormal = uModel[0].xyz * aNormal.x + uModel[1].xyz * aNormal.y + uModel[2].xyz * aNormal.z;
        gl_Position = uViewProj * world;
    }
""".trimIndent()

private val FRAGMENT_SHADER = """
    precision mediump float;
    uniform vec4 uColor;
    uniform vec3 uCamPos;
    uniform vec3 uFogColor;
    uniform float uUnlit;
    varying vec3 vNormal;
    varying vec3 vWorld;
    void main() {
        vec3 col = uColor.rgb;
        if (uUnlit < 0.5) {
            vec3 n = normalize(vNormal);
            vec3 lightDir = normalize(vec3(0.45, 0.85, 0.35));
            float diff = max(dot(n, lightDir), 0.0);
            col = col * (0.52 + 0.58 * diff);
            float dist = distance(vWorld, uCamPos);
            float fog = clamp((dist - 1600.0) / 2600.0, 0.0, 0.85);
            col = mix(col, uFogColor, fog);
        }
        gl_FragColor = vec4(col, uColor.a);
    }
""".trimIndent()
