package com.sasha.neoncity

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

const val CELL = 640f
const val ROAD_HALF = 70f
const val GRID_X = 6
const val GRID_Y = 6
const val WORLD_W = GRID_X * CELL
const val WORLD_H = GRID_Y * CELL
const val UNIT_TO_METERS = 0.058f

data class Building(
    val x: Float,
    val y: Float,
    val w: Float,
    val h: Float,
    val color: Color
)

class Ped(
    var x: Float,
    var y: Float,
    var vx: Float,
    var vy: Float,
    var timer: Float,
    val color: Color
)

class Vehicle(
    var x: Float,
    var y: Float,
    var angle: Float,
    val color: Color,
    var ai: Boolean = false,
    var speed: Float = 0f,
    var prevIx: Int = 0,
    var prevIy: Int = 0,
    var targetIx: Int = 0,
    var targetIy: Int = 0
)

class GameState {
    var tick by mutableIntStateOf(0)
    var started by mutableStateOf(false)
    var paused by mutableStateOf(false)
    var money by mutableStateOf(500)
    var completed by mutableStateOf(0)
    var inCar by mutableStateOf(false)
    var nearCar by mutableStateOf(false)
    var objective by mutableStateOf("Доставка: доберитесь до метки")
    var notice by mutableStateOf("")

    var moveX = 0f
    var moveY = 0f
    var gameTime = 0f
    var playerX = (GRID_X / 2) * CELL
    var playerY = (GRID_Y / 2) * CELL
    var playerAngle = 0f
    var currentVehicle: Vehicle? = null
    var missionX = 0f
    var missionY = 0f
    var missionRadius = 72f
    var missionRequiresCar = false
    var missionReward = 220

    val buildings = ArrayList<Building>()
    val vehicles = ArrayList<Vehicle>()
    val peds = ArrayList<Ped>()

    private val rnd = Random(20261230)
    private var noticeTimer = 0f
    private var hintCooldown = 0f

    private val palette = listOf(
        Color(0xFF6B7A8F), Color(0xFF8D6E63), Color(0xFF7E8C69), Color(0xFF9C7C8C),
        Color(0xFF5F8791), Color(0xFFA1887F), Color(0xFF7986CB), Color(0xFF90A4AE)
    )
    private val carColors = listOf(
        Color(0xFFE53935), Color(0xFF1E88E5), Color(0xFFFFB300), Color(0xFF43A047),
        Color(0xFF8E24AA), Color(0xFF00ACC1), Color(0xFFF4511E), Color(0xFFD81B60),
        Color(0xFF3949AB), Color(0xFF7CB342)
    )
    private val pedColors = listOf(
        Color(0xFFFF8A65), Color(0xFF4DB6AC), Color(0xFFBA68C8), Color(0xFFFFD54F),
        Color(0xFF90CAF9), Color(0xFFA5D6A7), Color(0xFFF48FB1)
    )

    init {
        generateWorld()
        reset()
    }

    private fun generateWorld() {
        val gap = 18f
        for (cx in 0 until GRID_X) {
            for (cy in 0 until GRID_Y) {
                val left = cx * CELL + ROAD_HALF + 24f
                val top = cy * CELL + ROAD_HALF + 24f
                val right = (cx + 1) * CELL - ROAD_HALF - 24f
                val bottom = (cy + 1) * CELL - ROAD_HALF - 24f
                val w = right - left
                val h = bottom - top
                fun add(x: Float, y: Float, ww: Float, hh: Float) {
                    buildings.add(Building(x, y, ww, hh, palette[rnd.nextInt(palette.size)]))
                }
                when (rnd.nextInt(4)) {
                    0 -> {
                        val mid = left + w * (0.4f + rnd.nextFloat() * 0.2f)
                        add(left, top, mid - left - gap / 2f, h)
                        add(mid + gap / 2f, top, right - mid - gap / 2f, h)
                    }
                    1 -> {
                        val mid = top + h * (0.4f + rnd.nextFloat() * 0.2f)
                        add(left, top, w, mid - top - gap / 2f)
                        add(left, mid + gap / 2f, w, bottom - mid - gap / 2f)
                    }
                    2 -> {
                        val mx = left + w * 0.5f
                        val my = top + h * 0.5f
                        add(left, top, mx - left - gap / 2f, my - top - gap / 2f)
                        add(mx + gap / 2f, top, right - mx - gap / 2f, my - top - gap / 2f)
                        add(left, my + gap / 2f, mx - left - gap / 2f, bottom - my - gap / 2f)
                        add(mx + gap / 2f, my + gap / 2f, right - mx - gap / 2f, bottom - my - gap / 2f)
                    }
                    else -> add(left, top, w, h)
                }
            }
        }
    }

    fun reset() {
        money = 500
        completed = 0
        gameTime = 0f
        notice = ""
        noticeTimer = 0f
        hintCooldown = 0f
        moveX = 0f
        moveY = 0f
        paused = false
        inCar = false
        nearCar = false
        currentVehicle = null
        playerX = (GRID_X / 2) * CELL
        playerY = (GRID_Y / 2) * CELL
        playerAngle = 0f
        vehicles.clear()
        peds.clear()

        // Припаркованные машины рядом со стартом и по городу.
        vehicles.add(Vehicle(1950f, 2140f, (-Math.PI / 2).toFloat(), Color(0xFFFFC107)))
        vehicles.add(Vehicle(1600f, 1950f, 0f, Color(0xFFE53935)))
        vehicles.add(Vehicle(2260f, 1950f, 0f, Color(0xFF1E88E5)))
        vehicles.add(Vehicle(2 * CELL + 30f, 2 * CELL + 220f, (-Math.PI / 2).toFloat(), Color(0xFF43A047)))
        vehicles.add(Vehicle(4 * CELL - 30f, 4 * CELL - 230f, (Math.PI / 2).toFloat(), Color(0xFF8E24AA)))

        // Городской транспорт.
        var attempts = 0
        var trafficCount = 0
        while (trafficCount < 10 && attempts < 300) {
            attempts++
            val ix = rnd.nextInt(GRID_X + 1)
            val iy = rnd.nextInt(GRID_Y + 1)
            val options = listOf(-1 to 0, 1 to 0, 0 to -1, 0 to 1)
                .filter { ix + it.first in 0..GRID_X && iy + it.second in 0..GRID_Y }
            if (options.isEmpty()) continue
            val dir = options[rnd.nextInt(options.size)]
            val dx = dir.first.toFloat()
            val dy = dir.second.toFloat()
            val x = ix * CELL - dy * 30f
            val y = iy * CELL + dx * 30f
            if (hypot(x - playerX, y - playerY) < 560f) continue
            val v = Vehicle(
                x = x,
                y = y,
                angle = atan2(dy, dx),
                color = carColors[rnd.nextInt(carColors.size)],
                ai = true,
                speed = 105f,
                prevIx = ix,
                prevIy = iy,
                targetIx = ix + dir.first,
                targetIy = iy + dir.second
            )
            vehicles.add(v)
            trafficCount++
        }

        // Прохожие.
        var pedAttempts = 0
        while (peds.size < 28 && pedAttempts < 500) {
            pedAttempts++
            val x = 90f + rnd.nextFloat() * (WORLD_W - 180f)
            val y = 90f + rnd.nextFloat() * (WORLD_H - 180f)
            if (hitsBuilding(x, y, 12f)) continue
            val a = rnd.nextFloat() * (Math.PI * 2).toFloat()
            val sp = 38f + rnd.nextFloat() * 24f
            peds.add(
                Ped(
                    x = x,
                    y = y,
                    vx = cos(a) * sp,
                    vy = sin(a) * sp,
                    timer = 1f + rnd.nextFloat() * 3f,
                    color = pedColors[rnd.nextInt(pedColors.size)]
                )
            )
        }

        pickMission()
    }

    fun start() {
        if (!started) {
            started = true
            paused = false
        }
    }

    fun pause() {
        if (started) {
            paused = true
            moveX = 0f
            moveY = 0f
        }
    }

    fun resume() {
        paused = false
    }

    fun restart() {
        reset()
        started = true
        paused = false
    }

    fun camX(): Float {
        val v = currentVehicle
        return if (inCar && v != null) v.x else playerX
    }

    fun camY(): Float {
        val v = currentVehicle
        return if (inCar && v != null) v.y else playerY
    }

    fun distanceToMission(): Float = hypot(missionX - camX(), missionY - camY())

    fun toggleVehicle() {
        if (inCar) {
            val v = currentVehicle
            if (v == null) {
                inCar = false
                return
            }
            inCar = false
            currentVehicle = null
            v.speed = 0f
            val ex = v.x - sin(v.angle) * 56f
            val ey = v.y + cos(v.angle) * 56f
            val (rx, ry) = resolveCircle(ex, ey, 14f)
            playerX = rx
            playerY = ry
            playerAngle = v.angle
            nearCar = true
        } else {
            var best: Vehicle? = null
            var bestD = 115f
            for (v in vehicles) {
                val d = hypot(v.x - playerX, v.y - playerY)
                if (d < bestD) {
                    bestD = d
                    best = v
                }
            }
            val v = best ?: return
            v.ai = false
            v.speed = 0f
            currentVehicle = v
            inCar = true
            nearCar = false
        }
    }

    fun update(dt: Float) {
        val step = dt.coerceIn(0f, 0.05f)
        if (noticeTimer > 0f) {
            noticeTimer -= step
            if (noticeTimer <= 0f) notice = ""
        }
        if (hintCooldown > 0f) hintCooldown -= step
        gameTime += step
        if (inCar) {
            val v = currentVehicle
            if (v != null) updateDriving(v, step) else inCar = false
        } else {
            updateOnFoot(step)
        }
        updateTraffic(step)
        updatePeds(step)
        updateMission()
        updateNearCar()
    }

    private fun updateOnFoot(dt: Float) {
        val mag = hypot(moveX, moveY)
        if (mag < 0.06f) return
        val speed = 235f
        playerX += moveX * speed * dt
        playerY += moveY * speed * dt
        val (rx, ry) = resolveCircle(playerX, playerY, 14f)
        playerX = rx
        playerY = ry
        if (mag > 0.12f) playerAngle = atan2(moveY, moveX)
    }

    private fun updateDriving(v: Vehicle, dt: Float) {
        val throttle = (-moveY).coerceIn(-1f, 1f)
        val steer = moveX.coerceIn(-1f, 1f)
        if (throttle > 0.05f) {
            v.speed += 340f * throttle * dt
        } else if (throttle < -0.05f) {
            if (v.speed > 0f) {
                v.speed += 620f * throttle * dt
                if (v.speed < 0f) v.speed = 0f
            } else {
                v.speed += 200f * throttle * dt
            }
        } else {
            v.speed *= exp(-1.6f * dt)
        }
        v.speed = v.speed.coerceIn(-180f, 430f)
        val turnFactor = (abs(v.speed) / 230f).coerceIn(0f, 1f)
        val dirSign = if (v.speed >= 0f) 1f else -1f
        v.angle += steer * 2.8f * turnFactor * dirSign * dt
        v.x += cos(v.angle) * v.speed * dt
        v.y += sin(v.angle) * v.speed * dt
        collideVehicle(v)

        for (o in vehicles) {
            if (o !== v && o.ai) {
                val dx = v.x - o.x
                val dy = v.y - o.y
                val d = hypot(dx, dy)
                if (d < 46f) {
                    if (d > 0.01f) {
                        val nx = dx / d
                        val ny = dy / d
                        val push = 46f - d
                        v.x += nx * push
                        v.y += ny * push
                    }
                    v.speed *= 0.45f
                }
            }
        }
        val (rx, ry) = resolveCircle(v.x, v.y, 20f)
        if (abs(rx - v.x) > 0.01f || abs(ry - v.y) > 0.01f) {
            v.x = rx
            v.y = ry
        }
    }

    private fun collideVehicle(v: Vehicle) {
        val c = cos(v.angle)
        val s = sin(v.angle)
        var hit = false
        val offsets = floatArrayOf(-23f, 23f)
        for (off in offsets) {
            val ox = v.x + c * off
            val oy = v.y + s * off
            val (nx, ny) = resolveCircle(ox, oy, 18f)
            if (abs(nx - ox) > 0.001f || abs(ny - oy) > 0.001f) {
                v.x += nx - ox
                v.y += ny - oy
                hit = true
            }
        }
        if (hit) v.speed *= -0.25f
    }

    private fun updateTraffic(dt: Float) {
        for (v in vehicles) {
            if (!v.ai) continue
            val dirX = (v.targetIx - v.prevIx).toFloat()
            val dirY = (v.targetIy - v.prevIy).toFloat()
            val len = hypot(dirX, dirY)
            if (len < 0.01f) continue
            val tx = v.targetIx * CELL + (-dirY / len) * 30f
            val ty = v.targetIy * CELL + (dirX / len) * 30f
            val dx = tx - v.x
            val dy = ty - v.y
            val dist = hypot(dx, dy)
            if (dist < 28f) {
                val options = ArrayList<Pair<Int, Int>>(4)
                if (v.targetIx > 0) options.add((v.targetIx - 1) to v.targetIy)
                if (v.targetIx < GRID_X) options.add((v.targetIx + 1) to v.targetIy)
                if (v.targetIy > 0) options.add(v.targetIx to (v.targetIy - 1))
                if (v.targetIy < GRID_Y) options.add(v.targetIx to (v.targetIy + 1))
                val filtered = options.filter { !(it.first == v.prevIx && it.second == v.prevIy) }
                val next = if (filtered.isEmpty()) (v.prevIx to v.prevIy) else filtered[rnd.nextInt(filtered.size)]
                v.prevIx = v.targetIx
                v.prevIy = v.targetIy
                v.targetIx = next.first
                v.targetIy = next.second
            } else {
                val step = 105f * dt
                v.x += dx / dist * step
                v.y += dy / dist * step
                v.angle = atan2(dy, dx)
                v.speed = 105f
            }
        }
    }

    private fun updatePeds(dt: Float) {
        for (p in peds) {
            p.timer -= dt
            if (p.timer <= 0f) {
                p.timer = 1.5f + rnd.nextFloat() * 3.5f
                val a = rnd.nextFloat() * (Math.PI * 2).toFloat()
                val sp = 38f + rnd.nextFloat() * 26f
                p.vx = cos(a) * sp
                p.vy = sin(a) * sp
            }
            val nx = p.x + p.vx * dt
            val ny = p.y + p.vy * dt
            if (nx < 40f || nx > WORLD_W - 40f || ny < 40f || ny > WORLD_H - 40f || hitsBuilding(nx, ny, 9f)) {
                p.vx = -p.vx
                p.vy = -p.vy
            } else {
                p.x = nx
                p.y = ny
            }
        }
    }

    private fun updateMission() {
        val d = distanceToMission()
        if (d < missionRadius) {
            if (missionRequiresCar && !inCar) {
                if (hintCooldown <= 0f) {
                    notice = "Для этого заказа нужен автомобиль"
                    noticeTimer = 2.2f
                    hintCooldown = 4f
                }
            } else {
                money += missionReward
                completed += 1
                notice = "Заказ выполнен! +${missionReward} ₽"
                noticeTimer = 3f
                pickMission()
            }
        }
    }

    private fun updateNearCar() {
        if (inCar) {
            if (nearCar) nearCar = false
            return
        }
        var near = false
        for (v in vehicles) {
            if (hypot(v.x - playerX, v.y - playerY) < 115f) {
                near = true
                break
            }
        }
        if (near != nearCar) nearCar = near
    }

    private fun pickMission() {
        val requiresCar = completed % 3 == 2
        missionRequiresCar = requiresCar
        missionRadius = 72f
        val px = camX()
        val py = camY()
        var tries = 0
        while (tries < 120) {
            tries++
            var tx: Float
            var ty: Float
            if (rnd.nextBoolean()) {
                val ix = rnd.nextInt(GRID_X + 1)
                tx = ix * CELL + (rnd.nextFloat() * 72f - 36f)
                ty = 150f + rnd.nextFloat() * (WORLD_H - 300f)
            } else {
                val iy = rnd.nextInt(GRID_Y + 1)
                ty = iy * CELL + (rnd.nextFloat() * 72f - 36f)
                tx = 150f + rnd.nextFloat() * (WORLD_W - 300f)
            }
            val d = hypot(tx - px, ty - py)
            if (d in 620f..1900f) {
                missionX = tx
                missionY = ty
                missionReward = if (requiresCar) 360 + rnd.nextInt(3) * 50 else 220 + rnd.nextInt(4) * 40
                objective = if (requiresCar) "Такси: отвезите пассажира (нужна машина)" else "Доставка: доберитесь до метки"
                return
            }
        }
        missionX = (GRID_X / 2) * CELL
        missionY = (GRID_Y / 2) * CELL
        missionReward = if (requiresCar) 360 else 220
        objective = if (requiresCar) "Такси: отвезите пассажира (нужна машина)" else "Доставка: доберитесь до метки"
    }

    private fun hitsBuilding(x: Float, y: Float, r: Float): Boolean {
        val rr = r * r
        for (b in buildings) {
            val nx = x.coerceIn(b.x, b.x + b.w)
            val ny = y.coerceIn(b.y, b.y + b.h)
            val dx = x - nx
            val dy = y - ny
            if (dx * dx + dy * dy < rr) return true
        }
        return false
    }

    private fun resolveCircle(x0: Float, y0: Float, r: Float): Pair<Float, Float> {
        var x = x0
        var y = y0
        repeat(2) {
            for (b in buildings) {
                val nx = x.coerceIn(b.x, b.x + b.w)
                val ny = y.coerceIn(b.y, b.y + b.h)
                val dx = x - nx
                val dy = y - ny
                val d2 = dx * dx + dy * dy
                if (d2 < r * r) {
                    if (d2 > 0.0001f) {
                        val d = sqrt(d2)
                        val push = r - d
                        x += dx / d * push
                        y += dy / d * push
                    } else {
                        val left = x - b.x
                        val right = b.x + b.w - x
                        val top = y - b.y
                        val bottom = b.y + b.h - y
                        val minPen = minOf(left, right, top, bottom)
                        when (minPen) {
                            left -> x = b.x - r
                            right -> x = b.x + b.w + r
                            top -> y = b.y - r
                            else -> y = b.y + b.h + r
                        }
                    }
                }
            }
        }
        x = x.coerceIn(r + 8f, WORLD_W - r - 8f)
        y = y.coerceIn(r + 8f, WORLD_H - r - 8f)
        return x to y
    }
}
