package com.sasha.neoncity

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

@Composable
fun GameScreen() {
    val state = remember { GameState() }
    LaunchedEffect(Unit) {
        var last = withFrameNanos { it }
        while (true) {
            withFrameNanos { now ->
                val dt = ((now - last) / 1_000_000_000f).coerceIn(0f, 0.05f)
                last = now
                if (state.started && !state.paused) state.update(dt)
                state.tick++
            }
        }
    }
    Box(Modifier.fillMaxSize().background(Color(0xFF10151C))) {
        GameCanvas(state, Modifier.fillMaxSize())
        if (state.started) {
            GameHud(state)
            Controls(state)
            if (state.paused) PauseOverlay(state)
        } else {
            StartOverlay(state)
        }
    }
}

@Composable
private fun GameCanvas(state: GameState, modifier: Modifier = Modifier) {
    val density = LocalDensity.current.density
    Canvas(modifier) {
        state.tick
        val zoom = density * 0.9f
        val shakeAmp = state.shake * 12f
        val camX = state.camX() + if (shakeAmp > 0.01f) sin(state.gameTime * 91f) * shakeAmp else 0f
        val camY = state.camY() + if (shakeAmp > 0.01f) cos(state.gameTime * 77f) * shakeAmp else 0f
        drawRect(Color(0xFF17251F), size = this.size)
        withTransform({
            translate(size.width / 2f, size.height / 2f)
            scale(zoom, zoom, pivot = Offset.Zero)
            translate(-camX, -camY)
        }) {
            drawWorld(state)
        }
    }
}

private fun DrawScope.drawWorld(state: GameState) {
    drawRect(Color(0xFF2C4034), topLeft = Offset.Zero, size = Size(WORLD_W, WORLD_H))

    val sidewalk = Color(0xFF6F7A85)
    val asphalt = Color(0xFF2E3239)
    for (i in 0..GRID_X) {
        val x = i * CELL
        drawRect(sidewalk, Offset(x - ROAD_HALF - 22f, -22f), Size((ROAD_HALF + 22f) * 2f, WORLD_H + 44f))
    }
    for (j in 0..GRID_Y) {
        val y = j * CELL
        drawRect(sidewalk, Offset(-22f, y - ROAD_HALF - 22f), Size(WORLD_W + 44f, (ROAD_HALF + 22f) * 2f))
    }
    for (i in 0..GRID_X) {
        val x = i * CELL
        drawRect(asphalt, Offset(x - ROAD_HALF, -ROAD_HALF), Size(ROAD_HALF * 2f, WORLD_H + ROAD_HALF * 2f))
    }
    for (j in 0..GRID_Y) {
        val y = j * CELL
        drawRect(asphalt, Offset(-ROAD_HALF, y - ROAD_HALF), Size(WORLD_W + ROAD_HALF * 2f, ROAD_HALF * 2f))
    }

    val dash = PathEffect.dashPathEffect(floatArrayOf(28f, 24f), 0f)
    val laneColor = Color(0xFFE6C84F)
    for (i in 0..GRID_X) {
        for (j in 0 until GRID_Y) {
            val x = i * CELL
            drawLine(
                laneColor,
                Offset(x, j * CELL + ROAD_HALF + 26f),
                Offset(x, (j + 1) * CELL - ROAD_HALF - 26f),
                5f,
                pathEffect = dash
            )
        }
    }
    for (j in 0..GRID_Y) {
        for (i in 0 until GRID_X) {
            val y = j * CELL
            drawLine(
                laneColor,
                Offset(i * CELL + ROAD_HALF + 26f, y),
                Offset((i + 1) * CELL - ROAD_HALF - 26f, y),
                5f,
                pathEffect = dash
            )
        }
    }

    for (b in state.buildings) {
        drawRect(Color(0x33000000), Offset(b.x + 12f, b.y + 14f), Size(b.w, b.h))
        drawRect(b.color, Offset(b.x, b.y), Size(b.w, b.h))
        drawRect(Color(0xFF1D2228), Offset(b.x, b.y), Size(b.w, b.h), style = Stroke(5f))
        drawRect(
            Color(0x22FFFFFF),
            Offset(b.x + 12f, b.y + 12f),
            Size(max(0f, b.w - 24f), max(0f, b.h - 24f)),
            style = Stroke(2f)
        )
        val unitW = max(18f, b.w * 0.18f)
        val unitH = max(16f, b.h * 0.16f)
        drawRect(Color(0x44000000), Offset(b.x + b.w * 0.18f, b.y + b.h * 0.2f), Size(unitW, unitH))
        drawRect(Color(0x33FFFFFF), Offset(b.x + b.w * 0.64f, b.y + b.h * 0.65f), Size(unitW * 0.8f, unitH * 1.2f))
    }

    val markerColor = if (state.missionRequiresCar) Color(0xFFFFB300) else Color(0xFF32E676)
    val pulse = 1f + sin(state.gameTime * 3.2f) * 0.12f
    val center = Offset(state.missionX, state.missionY)
    drawCircle(markerColor.copy(alpha = 0.18f), 68f * pulse, center)
    drawCircle(markerColor, 46f * pulse, center, style = Stroke(6f))
    drawCircle(markerColor.copy(alpha = 0.55f), 16f, center)

    for (v in state.vehicles) {
        val isPlayer = state.inCar && state.currentVehicle === v
        rotate(v.angle * 180f / PI.toFloat(), pivot = Offset(v.x, v.y)) {
            drawRoundRect(
                Color(0x44000000),
                Offset(v.x - 34f, v.y - 13f),
                Size(78f, 38f),
                CornerRadius(10f, 10f)
            )
            drawRoundRect(Color(0xFF101216), Offset(v.x - 28f, v.y - 23f), Size(14f, 7f), CornerRadius(3f, 3f))
            drawRoundRect(Color(0xFF101216), Offset(v.x + 14f, v.y - 23f), Size(14f, 7f), CornerRadius(3f, 3f))
            drawRoundRect(Color(0xFF101216), Offset(v.x - 28f, v.y + 16f), Size(14f, 7f), CornerRadius(3f, 3f))
            drawRoundRect(Color(0xFF101216), Offset(v.x + 14f, v.y + 16f), Size(14f, 7f), CornerRadius(3f, 3f))
            drawRoundRect(v.color, Offset(v.x - 39f, v.y - 19f), Size(78f, 38f), CornerRadius(10f, 10f))
            drawRoundRect(Color(0x55000000), Offset(v.x - 20f, v.y - 14f), Size(34f, 28f), CornerRadius(7f, 7f))
            drawRoundRect(Color(0xBB7FD3FF), Offset(v.x + 14f, v.y - 13f), Size(9f, 26f), CornerRadius(3f, 3f))
            drawCircle(Color(0xFFFFF59D), 3.5f, Offset(v.x + 37f, v.y - 11f))
            drawCircle(Color(0xFFFFF59D), 3.5f, Offset(v.x + 37f, v.y + 11f))
            drawCircle(Color(0xFFFF5252), 3f, Offset(v.x - 37f, v.y - 11f))
            drawCircle(Color(0xFFFF5252), 3f, Offset(v.x - 37f, v.y + 11f))
            if (v.police) {
                drawRoundRect(Color(0xFFECEFF1), Offset(v.x - 10f, v.y - 9f), Size(20f, 18f), CornerRadius(4f, 4f))
                val redOn = ((state.gameTime * 7f + v.x * 0.02f).toInt() % 2 == 0)
                drawCircle(if (redOn) Color(0xFFFF1744) else Color(0x55FF1744), 4.5f, Offset(v.x - 4.5f, v.y))
                drawCircle(if (!redOn) Color(0xFF2979FF) else Color(0x552979FF), 4.5f, Offset(v.x + 4.5f, v.y))
            }
            if (v.flash > 0f) {
                drawRoundRect(
                    Color(0x88FFFFFF),
                    Offset(v.x - 39f, v.y - 19f),
                    Size(78f, 38f),
                    CornerRadius(10f, 10f)
                )
            }
            if (isPlayer) {
                drawRoundRect(
                    Color.White,
                    Offset(v.x - 41f, v.y - 21f),
                    Size(82f, 42f),
                    CornerRadius(12f, 12f),
                    style = Stroke(3f)
                )
            }
        }
    }

    for (e in state.explosions) {
        val t = (e.age / e.maxAge).coerceIn(0f, 1f)
        val r = 26f + 150f * t
        val alpha = (1f - t).coerceIn(0f, 1f)
        drawCircle(Color(0xFFFF7043).copy(alpha = 0.35f * alpha), r, Offset(e.x, e.y))
        drawCircle(Color(0xFFFFB300).copy(alpha = 0.55f * alpha), r * 0.66f, Offset(e.x, e.y))
        drawCircle(Color(0xFFFFF59D).copy(alpha = 0.8f * alpha), r * 0.32f, Offset(e.x, e.y))
        drawCircle(
            Color(0xFFB0BEC5).copy(alpha = 0.3f * alpha),
            r * 0.9f,
            Offset(e.x, e.y - 30f * t),
            style = Stroke(8f)
        )
    }
    for (p in state.projectiles) {
        drawCircle(Color(0x55FFB300), 13f, Offset(p.x, p.y))
        drawCircle(Color(0xFFFFF176), 6f, Offset(p.x, p.y))
    }
    for (s in state.sparks) {
        val alpha = (s.life * 2f).coerceIn(0f, 1f)
        drawCircle(s.color.copy(alpha = alpha), s.size, Offset(s.x, s.y))
    }

    for (p in state.peds) {
        drawCircle(Color(0x33000000), 8f, Offset(p.x + 3f, p.y + 4f))
        drawCircle(p.color, 7f, Offset(p.x, p.y))
        drawCircle(Color(0xFFF1C27D), 3.8f, Offset(p.x, p.y - 1f))
    }

    if (!state.inCar) {
        val px = state.playerX
        val py = state.playerY
        drawCircle(Color(0x44000000), 14f, Offset(px + 3f, py + 5f))
        drawCircle(Color(0xFF37C8FF), 13f, Offset(px, py))
        drawCircle(Color.White, 13f, Offset(px, py), style = Stroke(3f))
        drawLine(
            Color.White,
            Offset(px, py),
            Offset(px + cos(state.playerAngle) * 20f, py + sin(state.playerAngle) * 20f),
            5f
        )
    }
}

@Composable
private fun GameHud(state: GameState) {
    val refresh = state.tick
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.align(Alignment.TopStart).padding(start = 18.dp, top = 14.dp)) {
            HudPanel {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("${state.money} ₽", color = Color(0xFFFFD54F), fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.width(14.dp))
                    Text("Заказов: ${state.completed}", color = Color.White, fontSize = 14.sp)
                    Spacer(Modifier.width(12.dp))
                    Box(
                        Modifier.size(32.dp).clip(CircleShape).background(Color(0x33FFFFFF)).clickable { state.pause() },
                        contentAlignment = Alignment.Center
                    ) {
                        Text("II", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
            if (state.wanted > 0) {
                Spacer(Modifier.height(6.dp))
                HudPanel {
                    Text("Розыск: ${"★".repeat(state.wanted)}", color = Color(0xFFFFB74D), fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }
            }
            Spacer(Modifier.height(8.dp))
            HudPanel {
                Column(Modifier.widthIn(max = 300.dp)) {
                    Text("Задание", color = Color(0xFF7CF2B0), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    Text(state.objective, color = Color.White, fontSize = 14.sp)
                    val meters = if (refresh >= 0) (state.distanceToMission() * UNIT_TO_METERS).toInt() else 0
                    Text("До метки: $meters м", color = Color(0xFFB8C4D0), fontSize = 12.sp)
                }
            }
        }
        if (state.notice.isNotEmpty()) {
            Box(Modifier.align(Alignment.TopCenter).padding(top = 54.dp, start = 16.dp, end = 16.dp)) {
                Box(
                    Modifier
                        .background(Color(0xDD0E1A14), RoundedCornerShape(14.dp))
                        .padding(horizontal = 20.dp, vertical = 10.dp)
                ) {
                    Text(
                        state.notice,
                        color = Color(0xFF8CFFB4),
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
        Minimap(state, Modifier.align(Alignment.TopEnd).padding(end = 16.dp, top = 14.dp).size(104.dp))
        if (state.inCar) {
            val car = state.currentVehicle
            val kmh = if (car != null) (abs(car.speed) * UNIT_TO_METERS * 3.6f).toInt() else 0
            Box(
                Modifier.align(Alignment.BottomCenter).padding(bottom = 22.dp)
                    .background(Color(0xB30B1118), RoundedCornerShape(12.dp))
                    .padding(horizontal = 18.dp, vertical = 7.dp)
            ) {
                Text("$kmh км/ч", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun HudPanel(content: @Composable () -> Unit) {
    Box(
        Modifier.background(Color(0xB30B1118), RoundedCornerShape(14.dp))
            .padding(horizontal = 14.dp, vertical = 9.dp)
    ) {
        content()
    }
}

@Composable
private fun Minimap(state: GameState, modifier: Modifier = Modifier) {
    Canvas(modifier.clip(RoundedCornerShape(16.dp)).background(Color(0xD90B1118))) {
        state.tick
        val pad = 8f
        val mapSize = size.minDimension - pad * 2f
        val scale = mapSize / WORLD_W
        val ox = (size.width - mapSize) / 2f + pad
        val oy = (size.height - mapSize) / 2f + pad
        fun toMap(x: Float, y: Float) = Offset(ox + x * scale, oy + y * scale)
        val roadStroke = ROAD_HALF * 2f * scale
        for (i in 0..GRID_X) {
            val x = ox + i * CELL * scale
            drawLine(Color(0xFF3C4652), Offset(x, oy), Offset(x, oy + mapSize), roadStroke)
        }
        for (j in 0..GRID_Y) {
            val y = oy + j * CELL * scale
            drawLine(Color(0xFF3C4652), Offset(ox, y), Offset(ox + mapSize, y), roadStroke)
        }
        val mc = if (state.missionRequiresCar) Color(0xFFFFB300) else Color(0xFF32E676)
        drawCircle(mc, 5.5f, toMap(state.missionX, state.missionY))
        for (v in state.vehicles) {
            if (v.ai) drawCircle(Color(0x994DD0E1), 1.7f, toMap(v.x, v.y))
        }
        drawCircle(Color.White, 5.5f, toMap(state.camX(), state.camY()))
        drawCircle(Color(0xFF37C8FF), 3.6f, toMap(state.camX(), state.camY()))
        drawRoundRect(
            Color(0xFF546170),
            Offset(1.5f, 1.5f),
            Size(size.width - 3f, size.height - 3f),
            CornerRadius(15f, 15f),
            style = Stroke(2f)
        )
    }
}

@Composable
private fun Controls(state: GameState) {
    Box(Modifier.fillMaxSize()) {
        Joystick(state, Modifier.align(Alignment.BottomStart).padding(start = 20.dp, bottom = 18.dp).size(170.dp))
        Column(
            modifier = Modifier.align(Alignment.BottomEnd).padding(end = 22.dp, bottom = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            val label: String
            val active: Boolean
            val bg: Color
            when {
                state.inCar -> {
                    label = "Выйти"
                    active = true
                    bg = Color(0xCCD9534F)
                }
                state.nearCar -> {
                    label = "Сесть"
                    active = true
                    bg = Color(0xCC2E9E5B)
                }
                else -> {
                    label = "Машина"
                    active = false
                    bg = Color(0x661A222C)
                }
            }
            FireButton(state)
            Spacer(Modifier.height(8.dp))
            Box(
                Modifier.size(84.dp).clip(CircleShape).background(bg).clickable(enabled = active) { state.toggleVehicle() },
                contentAlignment = Alignment.Center
            ) {
                Text(label, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.height(4.dp))
            val hint = when {
                state.inCar -> "Джойстик: газ и руль"
                state.nearCar -> "Нажмите, чтобы сесть"
                else -> "Найдите машину рядом"
            }
            Text(hint, color = Color(0xE6FFFFFF), fontSize = 10.sp)
        }
    }
}

@Composable
private fun FireButton(state: GameState, modifier: Modifier = Modifier) {
    Box(
        modifier
            .size(80.dp)
            .clip(CircleShape)
            .background(Color(0xCCE65100))
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = {
                        state.firing = true
                        tryAwaitRelease()
                        state.firing = false
                    }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        Text("Огонь", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun Joystick(state: GameState, modifier: Modifier = Modifier) {
    val density = LocalDensity.current
    val maxR = with(density) { 56.dp.toPx() }
    var knob by remember { mutableStateOf(Offset.Zero) }
    var boxSize by remember { mutableStateOf(IntSize.Zero) }

    fun updateKnob(k: Offset) {
        val len = k.getDistance()
        val clamped = if (len > maxR) k * (maxR / len) else k
        knob = clamped
        state.moveX = clamped.x / maxR
        state.moveY = clamped.y / maxR
    }

    Box(
        modifier
            .onSizeChanged { boxSize = it }
            .pointerInput(maxR) {
                detectDragGestures(
                    onDragStart = { offset ->
                        val center = Offset(boxSize.width / 2f, boxSize.height / 2f)
                        updateKnob(offset - center)
                    },
                    onDrag = { _, dragAmount ->
                        updateKnob(knob + dragAmount)
                    },
                    onDragEnd = {
                        knob = Offset.Zero
                        state.moveX = 0f
                        state.moveY = 0f
                    },
                    onDragCancel = {
                        knob = Offset.Zero
                        state.moveX = 0f
                        state.moveY = 0f
                    }
                )
            }
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val c = Offset(size.width / 2f, size.height / 2f)
            val r = size.minDimension / 2f - 4f
            drawCircle(Color(0x55101820), radius = r, center = c)
            drawCircle(Color(0x80FFFFFF), radius = r, center = c, style = Stroke(width = 3f))
            drawCircle(Color(0x5537C8FF), radius = maxR, center = c, style = Stroke(width = 2f))
            val kp = c + knob
            drawCircle(Color(0xAA000000), radius = r * 0.42f, center = kp + Offset(2f, 3f))
            drawCircle(Color.White, radius = r * 0.42f, center = kp)
            drawCircle(Color(0xFF37C8FF), radius = r * 0.26f, center = kp)
        }
    }
}

@Composable
private fun StartOverlay(state: GameState) {
    Box(
        Modifier.fillMaxSize().background(Color(0xEE0B1118)).padding(20.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier.widthIn(max = 620.dp).verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text("НЕОН-СИТИ", color = Color(0xFF37C8FF), fontSize = 34.sp, fontWeight = FontWeight.Black, letterSpacing = 4.sp)
            Text("Открытый мини-город • Русская версия • 0+", color = Color(0xFFB8C4D0), fontSize = 13.sp)
            Spacer(Modifier.height(12.dp))
            Text(
                "Доставляйте заказы и подвозите пассажиров. Ищите метку, садитесь в машину и следите за картой. Есть бластер: полицейские машины можно обезвредить — без крови, мата и пострадавших.",
                color = Color.White,
                fontSize = 14.sp,
                textAlign = TextAlign.Center,
                lineHeight = 19.sp
            )
            Spacer(Modifier.height(10.dp))
            Text(
                "Левый джойстик — движение и руль. «Огонь» — выстрел (на пешей прогулке есть автонаведение на полицейскую машину). Кнопка справа — сесть в машину или выйти. «II» — пауза.",
                color = Color(0xFFB8C4D0),
                fontSize = 13.sp,
                textAlign = TextAlign.Center,
                lineHeight = 18.sp
            )
            Spacer(Modifier.height(18.dp))
            Button(
                onClick = { state.start() },
                shape = RoundedCornerShape(18.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2E9E5B)),
                contentPadding = PaddingValues(horizontal = 36.dp, vertical = 12.dp)
            ) {
                Text("Начать игру", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun PauseOverlay(state: GameState) {
    Box(
        Modifier.fillMaxSize().background(Color(0xCC0B1118))
            .pointerInput(Unit) { detectTapGestures { } }
            .padding(20.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("Пауза", color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(14.dp))
            Button(
                onClick = { state.resume() },
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2E9E5B))
            ) {
                Text("Продолжить", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.height(10.dp))
            Button(
                onClick = { state.restart() },
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF37474F))
            ) {
                Text("Начать заново", color = Color.White, fontSize = 15.sp)
            }
        }
    }
}
