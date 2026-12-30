package com.sasha.neoncity

import android.content.Context
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import androidx.compose.ui.graphics.Color
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import javax.microedition.khronos.egl.EGL10
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.egl.EGLDisplay
import javax.microedition.khronos.opengles.GL10
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt

class GameSurfaceView(context: Context, state: GameState) : GLSurfaceView(context) {
    init {
        setEGLContextClientVersion(2)
        setEGLConfigChooser(object : GLSurfaceView.EGLConfigChooser {
            override fun chooseConfig(egl: EGL10, display: EGLDisplay): EGLConfig {
                return pickConfig(egl, display, 4)
                    ?: pickConfig(egl, display, 0)
                    ?: throw RuntimeException("No suitable EGL config")
            }
        })
        preserveEGLContextOnPause = true
        setRenderer(GameRenderer(state))
        renderMode = GLSurfaceView.RENDERMODE_CONTINUOUSLY
    }

    private fun pickConfig(egl: EGL10, display: EGLDisplay, samples: Int): EGLConfig? {
        val attrs = ArrayList<Int>()
        attrs.add(EGL10.EGL_RED_SIZE); attrs.add(8)
        attrs.add(EGL10.EGL_GREEN_SIZE); attrs.add(8)
        attrs.add(EGL10.EGL_BLUE_SIZE); attrs.add(8)
        attrs.add(EGL10.EGL_ALPHA_SIZE); attrs.add(8)
        attrs.add(EGL10.EGL_DEPTH_SIZE); attrs.add(16)
        attrs.add(EGL10.EGL_STENCIL_SIZE); attrs.add(0)
        attrs.add(EGL10.EGL_RENDERABLE_TYPE); attrs.add(4)
        if (samples > 0) {
            attrs.add(EGL10.EGL_SAMPLES); attrs.add(samples)
            attrs.add(EGL10.EGL_SAMPLE_BUFFERS); attrs.add(1)
        }
        attrs.add(EGL10.EGL_NONE)
        val configs = arrayOfNulls<EGLConfig>(1)
        val num = IntArray(1)
        val arr = attrs.toIntArray()
        if (!egl.eglChooseConfig(display, arr, configs, 1, num)) return null
        if (num[0] <= 0) return null
        return configs[0]
    }
}

private class Mesh(val buffer: FloatBuffer, val vertexCount: Int)

private class GameRenderer(private val state: GameState) : GLSurfaceView.Renderer {
    private var program = 0
    private var skyProgram = 0
    private var aPos = 0
    private var aNormal = 0
    private var uModel = 0
    private var uViewProj = 0
    private var uColor = 0
    private var uCamPos = 0
    private var uFogColor = 0
    private var uUnlit = 0
    private var uPattern = 0
    private var aSkyPos = 0

    private val cubeMesh = CUBE_MESH
    private val sphereMesh = SPHERE_MESH
    private val cylinderMesh = CYLINDER_MESH
    private val frustumMesh = FRUSTUM_MESH
    private val skyBuffer: FloatBuffer = makeBuffer(SKY_QUAD_DATA)

    private val proj = FloatArray(16)
    private val view = FloatArray(16)
    private val viewProj = FloatArray(16)
    private val model = FloatArray(16)
    private val root = FloatArray(16)
    private val partM = FloatArray(16)

    private var camX = 0f
    private var camZ = 0f
    private var boundMesh: Mesh? = null

    private var camYaw = 0f
    private var camInit = false
    private var smoothFocusX = 0f
    private var smoothFocusZ = 0f
    private var smoothDist = 360f
    private var smoothCamY = 185f
    private var smoothLookY = 46f
    private var lastFrameNanos = 0L

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES20.glClearColor(0.78f, 0.86f, 0.93f, 1f)
        GLES20.glEnable(GLES20.GL_DEPTH_TEST)
        GLES20.glDepthFunc(GLES20.GL_LEQUAL)
        GLES20.glDisable(GLES20.GL_CULL_FACE)

        val vs = compileShader(GLES20.GL_VERTEX_SHADER, VERTEX_SHADER)
        val fs = compileShader(GLES20.GL_FRAGMENT_SHADER, FRAGMENT_SHADER)
        program = linkProgram(vs, fs)
        aPos = GLES20.glGetAttribLocation(program, "aPos")
        aNormal = GLES20.glGetAttribLocation(program, "aNormal")
        uModel = GLES20.glGetUniformLocation(program, "uModel")
        uViewProj = GLES20.glGetUniformLocation(program, "uViewProj")
        uColor = GLES20.glGetUniformLocation(program, "uColor")
        uCamPos = GLES20.glGetUniformLocation(program, "uCamPos")
        uFogColor = GLES20.glGetUniformLocation(program, "uFogColor")
        uUnlit = GLES20.glGetUniformLocation(program, "uUnlit")
        uPattern = GLES20.glGetUniformLocation(program, "uPattern")

        val svs = compileShader(GLES20.GL_VERTEX_SHADER, SKY_VERTEX_SHADER)
        val sfs = compileShader(GLES20.GL_FRAGMENT_SHADER, SKY_FRAGMENT_SHADER)
        skyProgram = linkProgram(svs, sfs)
        aSkyPos = GLES20.glGetAttribLocation(skyProgram, "aPos")

        boundMesh = null
        lastFrameNanos = 0L
    }

    private fun linkProgram(vs: Int, fs: Int): Int {
        val p = GLES20.glCreateProgram()
        GLES20.glAttachShader(p, vs)
        GLES20.glAttachShader(p, fs)
        GLES20.glLinkProgram(p)
        val ok = IntArray(1)
        GLES20.glGetProgramiv(p, GLES20.GL_LINK_STATUS, ok, 0)
        if (ok[0] == 0) {
            val log = GLES20.glGetProgramInfoLog(p)
            throw RuntimeException("GL link error: $log")
        }
        GLES20.glDeleteShader(vs)
        GLES20.glDeleteShader(fs)
        return p
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        GLES20.glViewport(0, 0, width, height)
        val ratio = if (height == 0) 1f else width.toFloat() / height.toFloat()
        Matrix.perspectiveM(proj, 0, 58f, ratio, 4f, 6500f)
    }

    override fun onDrawFrame(gl: GL10?) {
        synchronized(state) {
            drawFrame()
        }
    }

    private fun drawFrame() {
        val now = System.nanoTime()
        val dt = if (lastFrameNanos == 0L) 0.016f else ((now - lastFrameNanos) / 1_000_000_000f).coerceIn(0.001f, 0.05f)
        lastFrameNanos = now

        drawSky()
        GLES20.glClear(GLES20.GL_DEPTH_BUFFER_BIT)

        val inCar = state.inCar && state.currentVehicle != null
        val fx = state.camX()
        val fz = state.camY()
        val targetYaw = if (inCar) state.currentVehicle!!.angle else state.playerAngle
        val baseDist = if (inCar) 440f else 360f

        if (!camInit || hypot(fx - smoothFocusX, fz - smoothFocusZ) > 900f) {
            camInit = true
            camYaw = targetYaw
            smoothFocusX = fx
            smoothFocusZ = fz
            smoothDist = baseDist
            smoothCamY = 175f
            smoothLookY = if (inCar) 38f else 46f
        }

        val focusK = 1f - exp(-14f * dt)
        smoothFocusX += (fx - smoothFocusX) * focusK
        smoothFocusZ += (fz - smoothFocusZ) * focusK

        var yawDiff = targetYaw - camYaw
        val twoPi = (PI * 2.0).toFloat()
        while (yawDiff > PI) yawDiff -= twoPi
        while (yawDiff < -PI) yawDiff += twoPi
        val yawK = 1f - exp(-4.2f * dt)
        camYaw += yawDiff * yawK

        val dirX = cos(camYaw)
        val dirZ = sin(camYaw)
        var freeT = 1f
        for (i in 1..10) {
            val tt = i / 10f
            val cx = smoothFocusX - dirX * baseDist * tt
            val cz = smoothFocusZ - dirZ * baseDist * tt
            if (state.isBlocked(cx, cz, 32f)) {
                freeT = ((i - 1) / 10f).coerceAtLeast(0.22f)
                break
            }
        }
        val targetDist = baseDist * freeT
        val distK = if (targetDist < smoothDist) 1f - exp(-18f * dt) else 1f - exp(-2.4f * dt)
        smoothDist += (targetDist - smoothDist) * distK
        val targetCamY = 145f + 40f * freeT
        smoothCamY += (targetCamY - smoothCamY) * (1f - exp(-3.5f * dt))
        val targetLookY = if (inCar) 40f else 48f
        smoothLookY += (targetLookY - smoothLookY) * (1f - exp(-6f * dt))

        camX = smoothFocusX - dirX * smoothDist
        camZ = smoothFocusZ - dirZ * smoothDist
        val lookX = smoothFocusX + dirX * 130f
        val lookZ = smoothFocusZ + dirZ * 130f
        Matrix.setLookAtM(view, 0, camX, smoothCamY, camZ, lookX, smoothLookY, lookZ, 0f, 1f, 0f)
        Matrix.multiplyMM(viewProj, 0, proj, 0, view, 0)

        GLES20.glUseProgram(program)
        GLES20.glUniformMatrix4fv(uViewProj, 1, false, viewProj, 0)
        GLES20.glUniform3f(uCamPos, camX, smoothCamY, camZ)
        GLES20.glUniform3f(uFogColor, 0.78f, 0.86f, 0.93f)
        GLES20.glEnableVertexAttribArray(aPos)
        GLES20.glEnableVertexAttribArray(aNormal)

        drawGround()
        drawRoads()
        drawBuildings()
        drawStreetlights()
        drawMissionPad()
        drawVehiclesAndPeople()

        GLES20.glEnable(GLES20.GL_BLEND)
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)
        GLES20.glDepthMask(false)
        drawShadows()
        drawTransparentCubes()
        drawTransparentSpheres()
        GLES20.glDepthMask(true)
        GLES20.glDisable(GLES20.GL_BLEND)

        GLES20.glDisableVertexAttribArray(aPos)
        GLES20.glDisableVertexAttribArray(aNormal)
    }

    private fun drawSky() {
        GLES20.glDisable(GLES20.GL_DEPTH_TEST)
        GLES20.glDepthMask(false)
        GLES20.glUseProgram(skyProgram)
        GLES20.glEnableVertexAttribArray(aSkyPos)
        skyBuffer.position(0)
        GLES20.glVertexAttribPointer(aSkyPos, 2, GLES20.GL_FLOAT, false, 8, skyBuffer)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        GLES20.glDisableVertexAttribArray(aSkyPos)
        GLES20.glEnable(GLES20.GL_DEPTH_TEST)
        GLES20.glDepthMask(true)
    }

    private fun bindMesh(mesh: Mesh) {
        if (boundMesh === mesh) return
        boundMesh = mesh
        mesh.buffer.position(0)
        GLES20.glVertexAttribPointer(aPos, 3, GLES20.GL_FLOAT, false, 24, mesh.buffer)
        mesh.buffer.position(3)
        GLES20.glVertexAttribPointer(aNormal, 3, GLES20.GL_FLOAT, false, 24, mesh.buffer)
    }

    private fun drawWorldColor(color: Color, alpha: Float = 1f, unlit: Boolean = false, pattern: Float = 0f) {
        GLES20.glUniform4f(uColor, color.red, color.green, color.blue, color.alpha * alpha)
        GLES20.glUniform1f(uUnlit, if (unlit) 1f else 0f)
        GLES20.glUniform1f(uPattern, pattern)
    }

    private fun drawMesh(
        mesh: Mesh,
        matrix: FloatArray,
        color: Color,
        alpha: Float = 1f,
        unlit: Boolean = false,
        pattern: Float = 0f
    ) {
        bindMesh(mesh)
        GLES20.glUniformMatrix4fv(uModel, 1, false, matrix, 0)
        drawWorldColor(color, alpha, unlit, pattern)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, mesh.vertexCount)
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
        alpha: Float = 1f,
        pattern: Float = 0f
    ) {
        Matrix.setIdentityM(model, 0)
        Matrix.translateM(model, 0, x, baseY + sy * 0.5f, z)
        if (yawDeg != 0f) Matrix.rotateM(model, 0, yawDeg, 0f, 1f, 0f)
        Matrix.scaleM(model, 0, sx, sy, sz)
        drawMesh(cubeMesh, model, color, alpha, unlit, pattern)
    }

    private fun part(
        mesh: Mesh,
        lx: Float,
        ly: Float,
        lz: Float,
        sx: Float,
        sy: Float,
        sz: Float,
        color: Color,
        unlit: Boolean = false,
        alpha: Float = 1f,
        rotX: Float = 0f,
        rotY: Float = 0f,
        rotZ: Float = 0f,
        pattern: Float = 0f
    ) {
        System.arraycopy(root, 0, partM, 0, 16)
        Matrix.translateM(partM, 0, lx, ly, lz)
        if (rotX != 0f) Matrix.rotateM(partM, 0, rotX, 1f, 0f, 0f)
        if (rotY != 0f) Matrix.rotateM(partM, 0, rotY, 0f, 1f, 0f)
        if (rotZ != 0f) Matrix.rotateM(partM, 0, rotZ, 0f, 0f, 1f)
        Matrix.scaleM(partM, 0, sx, sy, sz)
        drawMesh(mesh, partM, color, alpha, unlit, pattern)
    }

    private fun drawGround() {
        boxAt(WORLD_W * 0.5f, -6f, WORLD_H * 0.5f, WORLD_W + 2600f, 6f, WORLD_H + 2600f, Color(0xFF42603F))
    }

    private fun drawRoads() {
        val sidewalk = Color(0xFF8A939C)
        val asphalt = Color(0xFF34383F)
        val lane = Color(0xFFE8C84F)
        val crosswalk = Color(0xFFDDE3E8)
        val roadLenX = WORLD_W + 320f
        val roadLenZ = WORLD_H + 320f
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
        for (i in 0..GRID_X) {
            for (j in 0..GRID_Y) {
                val ix = i * CELL
                val iz = j * CELL
                if (hypot(ix - camX, iz - camZ) > 1500f) continue
                for (k in 0..3) {
                    val off = -48f + k * 32f
                    boxAt(ix + off, 3.4f, iz - ROAD_HALF - 20f, 16f, 0.5f, 26f, crosswalk, unlit = true)
                    boxAt(ix + off, 3.4f, iz + ROAD_HALF + 20f, 16f, 0.5f, 26f, crosswalk, unlit = true)
                    boxAt(ix - ROAD_HALF - 20f, 3.4f, iz + off, 26f, 0.5f, 16f, crosswalk, unlit = true)
                    boxAt(ix + ROAD_HALF + 20f, 3.4f, iz + off, 26f, 0.5f, 16f, crosswalk, unlit = true)
                }
            }
        }
    }

    private fun drawBuildings() {
        val roofColor = Color(0xFF46525C)
        val unitColor = Color(0xFF8D99A6)
        for (b in state.buildings) {
            val cx = b.x + b.w * 0.5f
            val cz = b.y + b.h * 0.5f
            if (hypot(cx - camX, cz - camZ) > 2900f) continue
            boxAt(cx, 0f, cz, b.w, b.height, b.h, b.color, pattern = 1f)
            boxAt(cx, b.height, cz, b.w + 6f, 8f, b.h + 6f, roofColor)
            if (b.height > 140f) {
                boxAt(cx + b.w * 0.2f, b.height + 8f, cz - b.h * 0.12f, 28f, 20f, 24f, unitColor)
                boxAt(cx - b.w * 0.2f, b.height + 8f, cz + b.h * 0.15f, 20f, 14f, 18f, unitColor)
            }
        }
    }

    private fun drawStreetlights() {
        val poleColor = Color(0xFF39424B)
        val lampColor = Color(0xFFFFF3C4)
        for (cx in 0 until GRID_X) {
            for (cy in 0 until GRID_Y) {
                val even = (cx + cy) % 2 == 0
                val x = if (even) cx * CELL + ROAD_HALF + 34f else (cx + 1) * CELL - ROAD_HALF - 34f
                val z = if (even) cy * CELL + ROAD_HALF + 34f else (cy + 1) * CELL - ROAD_HALF - 34f
                if (hypot(x - camX, z - camZ) > 1900f) continue
                Matrix.setIdentityM(model, 0)
                Matrix.translateM(model, 0, x, 70f, z)
                Matrix.scaleM(model, 0, 7f, 140f, 7f)
                drawMesh(cylinderMesh, model, poleColor)
                Matrix.setIdentityM(model, 0)
                Matrix.translateM(model, 0, x, 143f, z)
                Matrix.scaleM(model, 0, 17f, 17f, 17f)
                drawMesh(sphereMesh, model, lampColor, unlit = true)
            }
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
            drawHuman(p.x, p.y, p.color, -ang, false, 0.75f)
        }
        if (!state.inCar) {
            val ang = state.playerAngle * 180f / PI.toFloat()
            drawHuman(
                state.playerX, state.playerY, Color(0xFF37C8FF), -ang, true,
                if (hypot(state.moveX, state.moveY) > 0.12f) 1f else 0f
            )
        }
    }

    private fun drawVehicle(v: Vehicle, isPlayer: Boolean) {
        Matrix.setIdentityM(root, 0)
        Matrix.translateM(root, 0, v.x, 3.4f, v.y)
        Matrix.rotateM(root, 0, -(v.angle * 180f / PI.toFloat()), 0f, 1f, 0f)
        val dark = Color(0xFF14171C)
        val glass = Color(0xFF22384D)
        val chrome = Color(0xFFB0BEC5)
        val body = if (v.flash > 0f) Color(0xFFFFFFFF) else v.color

        part(frustumMesh, 0f, 22f, 0f, 80f, 22f, 40f, body)
        part(frustumMesh, -4f, 40f, 0f, 46f, 20f, 34f, glass)
        part(cubeMesh, -4f, 51f, 0f, 34f, 3.5f, 30f, body)
        part(cubeMesh, 41f, 17f, 0f, 5f, 11f, 38f, dark)
        part(cubeMesh, -41f, 17f, 0f, 5f, 11f, 38f, dark)
        part(cubeMesh, 43f, 23f, 0f, 2f, 4f, 26f, chrome)
        part(cubeMesh, 6f, 38f, 21f, 8f, 5f, 5f, dark)
        part(cubeMesh, 6f, 38f, -21f, 8f, 5f, 5f, dark)
        part(cubeMesh, 43f, 24f, 13f, 2.5f, 6f, 8f, Color(0xFFFFF9C4), unlit = true)
        part(cubeMesh, 43f, 24f, -13f, 2.5f, 6f, 8f, Color(0xFFFFF9C4), unlit = true)
        part(cubeMesh, -43f, 24f, 13f, 2.5f, 6f, 8f, Color(0xFFFF5252), unlit = true)
        part(cubeMesh, -43f, 24f, -13f, 2.5f, 6f, 8f, Color(0xFFFF5252), unlit = true)
        if (v.police) {
            val on = ((state.gameTime * 7f + v.x * 0.02f).toInt() % 2 == 0)
            part(cubeMesh, 0f, 55f, 0f, 16f, 4f, 26f, Color(0xFFECEFF1), unlit = true)
            part(cubeMesh, 0f, 58f, 8f, 12f, 5f, 10f, if (on) Color(0xFFFF1744) else Color(0xFF5A1A22), unlit = true)
            part(cubeMesh, 0f, 58f, -8f, 12f, 5f, 10f, if (!on) Color(0xFF2979FF) else Color(0xFF1A2A5A), unlit = true)
        }
        if (isPlayer) {
            part(cubeMesh, 0f, 68f, 0f, 8f, 10f, 8f, Color(0xFF37C8FF), unlit = true)
        }

        val wheelX = floatArrayOf(-25f, 25f)
        val wheelZ = floatArrayOf(-20f, 20f)
        for (wx in wheelX) {
            for (wz in wheelZ) {
                part(cylinderMesh, wx, 10f, wz, 20f, 9f, 20f, dark, rotX = 90f)
                part(cylinderMesh, wx, 10f, wz + (if (wz > 0f) 2.5f else -2.5f), 9f, 2.5f, 9f, chrome, rotX = 90f)
            }
        }
    }

    private fun drawHuman(x: Float, z: Float, color: Color, yawDeg: Float, isPlayer: Boolean, walkAmount: Float) {
        Matrix.setIdentityM(root, 0)
        Matrix.translateM(root, 0, x, 3.4f, z)
        Matrix.rotateM(root, 0, yawDeg, 0f, 1f, 0f)
        val skin = Color(0xFFF1C27D)
        val pants = Color(0xFF263238)
        val hair = if (isPlayer) Color(0xFF37C8FF) else Color(0xFF2B2118)
        val phase = state.gameTime * 9f
        val swing = sin(phase) * 28f * walkAmount
        val armSwing = -swing * 0.7f
        part(cylinderMesh, 0f, 12f, 5f, 9f, 23f, 9f, pants, rotX = swing)
        part(cylinderMesh, 0f, 12f, -5f, 9f, 23f, 9f, pants, rotX = -swing)
        part(cylinderMesh, 0f, 34f, 0f, 20f, 25f, 12f, color)
        part(cylinderMesh, 0f, 34f, 12.5f, 7f, 22f, 7f, color, rotX = armSwing)
        part(cylinderMesh, 0f, 34f, -12.5f, 7f, 22f, 7f, color, rotX = -armSwing)
        part(sphereMesh, 0f, 51f, 0f, 12.5f, 13f, 12.5f, skin)
        part(sphereMesh, 0f, 56.5f, -0.5f, 13f, 7f, 13f, hair)
        if (isPlayer) {
            part(cylinderMesh, 0f, 58.5f, 0f, 6f, 2f, 14f, Color(0xFFE3F2FD), unlit = true)
        }
    }

    private fun drawShadows() {
        val shadow = Color(0xFF000000)
        for (v in state.vehicles) {
            if (hypot(v.x - camX, v.y - camZ) > 2200f) continue
            boxAt(
                v.x, 3.42f, v.y, 96f, 0.25f, 50f, shadow,
                yawDeg = -(v.angle * 180f / PI.toFloat()), unlit = true, alpha = 0.32f
            )
        }
        for (p in state.peds) {
            if (hypot(p.x - camX, p.y - camZ) > 1500f) continue
            boxAt(p.x, 3.42f, p.y, 32f, 0.25f, 24f, shadow, unlit = true, alpha = 0.25f)
        }
        if (!state.inCar) {
            boxAt(state.playerX, 3.42f, state.playerY, 32f, 0.25f, 24f, shadow, unlit = true, alpha = 0.25f)
        }
    }

    private fun drawTransparentCubes() {
        val marker = missionColor()
        val pulse = 0.7f + 0.3f * sin(state.gameTime * 4f)
        boxAt(
            state.missionX, 8f, state.missionY, 52f, 520f, 52f, marker,
            unlit = true, alpha = 0.16f + 0.08f * pulse
        )
        for (s in state.sparks) {
            val a = (s.life * 2f).coerceIn(0f, 1f)
            boxAt(s.x, 20f, s.y, s.size * 1.6f, s.size * 1.6f, s.size * 1.6f, s.color, unlit = true, alpha = a)
        }
    }

    private fun drawTransparentSpheres() {
        for (p in state.projectiles) {
            Matrix.setIdentityM(model, 0)
            Matrix.translateM(model, 0, p.x, 42f, p.y)
            Matrix.scaleM(model, 0, 22f, 22f, 22f)
            drawMesh(sphereMesh, model, Color(0xFFFFB300), alpha = 0.35f, unlit = true)
            Matrix.setIdentityM(model, 0)
            Matrix.translateM(model, 0, p.x, 42f, p.y)
            Matrix.scaleM(model, 0, 11f, 11f, 11f)
            drawMesh(sphereMesh, model, Color(0xFFFFF59D), alpha = 1f, unlit = true)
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
        drawMesh(sphereMesh, model, color, alpha, unlit = true)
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

private fun makeMesh(data: FloatArray): Mesh = Mesh(makeBuffer(data), data.size / 6)

private fun addQuad(out: ArrayList<Float>, a: FloatArray, b: FloatArray, c: FloatArray, d: FloatArray) {
    var nx = (b[1] - a[1]) * (c[2] - a[2]) - (b[2] - a[2]) * (c[1] - a[1])
    var ny = (b[2] - a[2]) * (c[0] - a[0]) - (b[0] - a[0]) * (c[2] - a[2])
    var nz = (b[0] - a[0]) * (c[1] - a[1]) - (b[1] - a[1]) * (c[0] - a[0])
    val len = sqrt(nx * nx + ny * ny + nz * nz)
    if (len > 0.00001f) {
        nx /= len
        ny /= len
        nz /= len
    } else {
        nx = 0f
        ny = 1f
        nz = 0f
    }
    val cx = (a[0] + b[0] + c[0] + d[0]) * 0.25f
    val cy = (a[1] + b[1] + c[1] + d[1]) * 0.25f
    val cz = (a[2] + b[2] + c[2] + d[2]) * 0.25f
    if (nx * cx + ny * cy + nz * cz < 0f) {
        nx = -nx
        ny = -ny
        nz = -nz
    }
    fun put(p: FloatArray) {
        out.add(p[0]); out.add(p[1]); out.add(p[2])
        out.add(nx); out.add(ny); out.add(nz)
    }
    put(a); put(b); put(c)
    put(a); put(c); put(d)
}

private fun addTri(out: ArrayList<Float>, a: FloatArray, b: FloatArray, c: FloatArray, nx: Float, ny: Float, nz: Float) {
    fun put(p: FloatArray) {
        out.add(p[0]); out.add(p[1]); out.add(p[2])
        out.add(nx); out.add(ny); out.add(nz)
    }
    put(a); put(b); put(c)
}

private fun buildCubeData(): FloatArray {
    val out = ArrayList<Float>(216)
    val c000 = floatArrayOf(-0.5f, -0.5f, -0.5f)
    val c100 = floatArrayOf(0.5f, -0.5f, -0.5f)
    val c010 = floatArrayOf(-0.5f, 0.5f, -0.5f)
    val c110 = floatArrayOf(0.5f, 0.5f, -0.5f)
    val c001 = floatArrayOf(-0.5f, -0.5f, 0.5f)
    val c101 = floatArrayOf(0.5f, -0.5f, 0.5f)
    val c011 = floatArrayOf(-0.5f, 0.5f, 0.5f)
    val c111 = floatArrayOf(0.5f, 0.5f, 0.5f)
    addQuad(out, c000, c100, c110, c010)
    addQuad(out, c001, c011, c111, c101)
    addQuad(out, c000, c010, c011, c001)
    addQuad(out, c100, c101, c111, c110)
    addQuad(out, c000, c001, c101, c100)
    addQuad(out, c010, c110, c111, c011)
    return out.toFloatArray()
}

private fun buildFrustumData(): FloatArray {
    val out = ArrayList<Float>(216)
    val b000 = floatArrayOf(-0.5f, -0.5f, -0.5f)
    val b100 = floatArrayOf(0.5f, -0.5f, -0.5f)
    val b010 = floatArrayOf(-0.5f, -0.5f, 0.5f)
    val b110 = floatArrayOf(0.5f, -0.5f, 0.5f)
    val t000 = floatArrayOf(-0.35f, 0.5f, -0.42f)
    val t100 = floatArrayOf(0.35f, 0.5f, -0.42f)
    val t010 = floatArrayOf(-0.35f, 0.5f, 0.42f)
    val t110 = floatArrayOf(0.35f, 0.5f, 0.42f)
    addQuad(out, b000, b100, b110, b010)
    addQuad(out, t000, t010, t110, t100)
    addQuad(out, b000, b010, t010, t000)
    addQuad(out, b100, t100, t110, b110)
    addQuad(out, b000, t000, t100, b100)
    addQuad(out, b010, b110, t110, t010)
    return out.toFloatArray()
}

private fun buildSphereData(): FloatArray {
    val stacks = 8
    val slices = 14
    val out = ArrayList<Float>(stacks * slices * 36)
    fun put(phi: Double, theta: Double) {
        val x = (sin(phi) * cos(theta)).toFloat()
        val y = cos(phi).toFloat()
        val z = (sin(phi) * sin(theta)).toFloat()
        out.add(x); out.add(y); out.add(z)
        out.add(x); out.add(y); out.add(z)
    }
    for (i in 0 until stacks) {
        val phi0 = PI * i / stacks
        val phi1 = PI * (i + 1) / stacks
        for (j in 0 until slices) {
            val th0 = 2.0 * PI * j / slices
            val th1 = 2.0 * PI * (j + 1) / slices
            put(phi0, th0); put(phi1, th0); put(phi1, th1)
            put(phi0, th0); put(phi1, th1); put(phi0, th1)
        }
    }
    return out.toFloatArray()
}

private fun buildCylinderData(): FloatArray {
    val slices = 16
    val out = ArrayList<Float>(slices * 42)
    val r = 0.5f
    for (i in 0 until slices) {
        val a0 = (2.0 * PI * i / slices).toFloat()
        val a1 = (2.0 * PI * (i + 1) / slices).toFloat()
        val x0 = cos(a0) * r
        val z0 = sin(a0) * r
        val x1 = cos(a1) * r
        val z1 = sin(a1) * r
        val p0 = floatArrayOf(x0, -0.5f, z0)
        val p1 = floatArrayOf(x1, -0.5f, z1)
        val p2 = floatArrayOf(x1, 0.5f, z1)
        val p3 = floatArrayOf(x0, 0.5f, z0)
        addQuad(out, p0, p1, p2, p3)
        val topCenter = floatArrayOf(0f, 0.5f, 0f)
        val botCenter = floatArrayOf(0f, -0.5f, 0f)
        addTri(out, topCenter, p3, p2, 0f, 1f, 0f)
        addTri(out, botCenter, p0, p1, 0f, -1f, 0f)
    }
    return out.toFloatArray()
}

private val CUBE_MESH = makeMesh(buildCubeData())
private val SPHERE_MESH = makeMesh(buildSphereData())
private val CYLINDER_MESH = makeMesh(buildCylinderData())
private val FRUSTUM_MESH = makeMesh(buildFrustumData())
private val SKY_QUAD_DATA = floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f)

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
    uniform float uPattern;
    varying vec3 vNormal;
    varying vec3 vWorld;
    void main() {
        vec3 col = uColor.rgb;
        if (uUnlit < 0.5) {
            vec3 n = normalize(vNormal);
            vec3 lightDir = normalize(vec3(0.42, 0.86, 0.30));
            float diff = max(dot(n, lightDir), 0.0);
            col = col * (0.48 + 0.62 * diff);
            if (uPattern > 0.5 && abs(n.y) < 0.6) {
                float u = abs(n.x) > abs(n.z) ? vWorld.z : vWorld.x;
                vec2 g = vec2(u, vWorld.y) / vec2(54.0, 48.0);
                vec2 cell = floor(g);
                vec2 f = fract(g);
                float win = step(0.24, f.x) * step(f.x, 0.76) * step(0.30, f.y) * step(f.y, 0.80);
                float h = fract(sin(dot(cell, vec2(12.9898, 78.233))) * 43758.5453);
                vec3 glass = mix(vec3(0.10, 0.17, 0.24), vec3(0.24, 0.38, 0.48), h);
                if (h > 0.80) {
                    glass = vec3(0.96, 0.84, 0.55);
                }
                glass = glass * (0.65 + 0.35 * diff);
                col = mix(col, glass, win * 0.92);
                float ledge = 1.0 - step(0.055, f.y);
                col = mix(col, col * 0.72, ledge * 0.6);
            }
            float dist = distance(vWorld, uCamPos);
            float fog = clamp((dist - 1900.0) / 3000.0, 0.0, 0.88);
            col = mix(col, uFogColor, fog);
        }
        gl_FragColor = vec4(col, uColor.a);
    }
""".trimIndent()

private val SKY_VERTEX_SHADER = """
    attribute vec2 aPos;
    varying vec2 vPos;
    void main() {
        vPos = aPos;
        gl_Position = vec4(aPos, 0.999, 1.0);
    }
""".trimIndent()

private val SKY_FRAGMENT_SHADER = """
    precision mediump float;
    varying vec2 vPos;
    void main() {
        float t = clamp(vPos.y * 0.5 + 0.5, 0.0, 1.0);
        vec3 horizon = vec3(0.80, 0.87, 0.93);
        vec3 zenith = vec3(0.30, 0.55, 0.88);
        vec3 col = mix(horizon, zenith, smoothstep(0.30, 0.96, t));
        vec2 sunPos = vec2(0.55, 0.55);
        float d = distance(vPos, sunPos);
        col += vec3(1.0, 0.9, 0.7) * smoothstep(0.45, 0.0, d) * 0.18;
        gl_FragColor = vec4(col, 1.0);
    }
""".trimIndent()
